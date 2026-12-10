package com.kushan.browser.tabs

import com.kushan.browser.Util
import org.json.JSONArray
import org.json.JSONObject

data class Tab(
    val id: Int,
    var title: String = "",
    var url: String = "",
    /** True when no live WebView is retained; may be an explicit release or deferred restore. */
    var isDiscarded: Boolean = false,
    /** Pinned tabs are kept before unpinned tabs in the user's tab order. */
    var isPinned: Boolean = false
)

data class TabSessionEntry(
    val id: Int,
    val title: String,
    val url: String,
    val isDiscarded: Boolean = false,
    val isPinned: Boolean = false
)

data class TabSessionSnapshot(
    val tabs: List<TabSessionEntry>,
    val currentTabId: Int?
)

/** Owns tab metadata, ordering, selection and URL/title session persistence. */
class TabRepository {
    companion object {
        const val DEFAULT_RESTORE_LIMIT = 32
    }

    private val mutableTabs = mutableListOf<Tab>()
    private var nextId = 0

    /** Return a snapshot so callers cannot mutate repository ordering. */
    val tabs: List<Tab>
        get() = mutableTabs.toList()

    var current: Tab? = null
        private set

    fun create(restoredId: Int? = null): Tab {
        val id = restoredId ?: nextId
        require(id >= 0) { "Tab ID must be non-negative" }
        require(mutableTabs.none { it.id == id }) { "Duplicate tab ID: $id" }
        nextId = maxOf(nextId, id + 1)
        return Tab(id).also(mutableTabs::add)
    }

    /** Selects the repository-owned instance matching this tab ID. */
    fun select(tab: Tab): Boolean {
        val canonical = mutableTabs.firstOrNull { it.id == tab.id } ?: return false
        current = canonical
        return true
    }

    /**
     * Pin/unpin a tab and keep all pinned tabs in one leading section.
     * Existing relative order within the pinned and unpinned sections is preserved.
     */
    fun setPinned(tabId: Int, pinned: Boolean): Boolean {
        val index = mutableTabs.indexOfFirst { it.id == tabId }
        if (index < 0) return false

        val tab = mutableTabs.removeAt(index)
        tab.isPinned = pinned
        val insertAt = if (pinned) {
            mutableTabs.indexOfLast { it.isPinned } + 1
        } else {
            mutableTabs.indexOfFirst { !it.isPinned }
                .takeIf { it >= 0 } ?: mutableTabs.size
        }
        mutableTabs.add(insertAt.coerceIn(0, mutableTabs.size), tab)
        return true
    }

    /** Swap two tabs without crossing the pinned/unpinned boundary. */
    fun swapTabs(firstTabId: Int, secondTabId: Int): Boolean {
        if (firstTabId == secondTabId) return false
        val firstIndex = mutableTabs.indexOfFirst { it.id == firstTabId }
        val secondIndex = mutableTabs.indexOfFirst { it.id == secondTabId }
        if (firstIndex < 0 || secondIndex < 0) return false
        if (mutableTabs[firstIndex].isPinned != mutableTabs[secondIndex].isPinned) return false

        val first = mutableTabs[firstIndex]
        mutableTabs[firstIndex] = mutableTabs[secondIndex]
        mutableTabs[secondIndex] = first
        return true
    }

    /** Removes a tab and returns its former index, or -1 if it was not present. */
    fun remove(tab: Tab): Int {
        val index = mutableTabs.indexOfFirst { it.id == tab.id }
        if (index < 0) return -1
        val removed = mutableTabs.removeAt(index)
        if (current?.id == removed.id) current = null
        return index
    }

    /** Version 4 persists both deliberate WebView release and pinned-tab state. */
    fun serializeSession(): String {
        val entries = JSONArray()
        mutableTabs.forEach { tab ->
            if (Util.isHttp(tab.url)) {
                entries.put(
                    JSONObject()
                        .put("id", tab.id)
                        .put("title", tab.title)
                        .put("url", tab.url)
                        .put("discarded", tab.isDiscarded)
                        .put("pinned", tab.isPinned)
                )
            }
        }
        return JSONObject()
            .put("version", 4)
            .put("currentTabId", current?.id ?: -1)
            .put("tabs", entries)
            .toString()
    }

    /** Reads version 2–4 sessions and migrates the legacy JSON array of URLs. */
    fun parseSession(serialized: String, limit: Int = DEFAULT_RESTORE_LIMIT): TabSessionSnapshot {
        if (limit <= 0 || serialized.isBlank()) return TabSessionSnapshot(emptyList(), null)
        return try {
            if (serialized.trimStart().startsWith("[")) {
                val urls = restoreUrls(serialized, limit)
                val entries = urls.mapIndexed { index, url -> TabSessionEntry(index, "", url) }
                TabSessionSnapshot(entries, entries.firstOrNull()?.id)
            } else {
                val root = JSONObject(serialized)
                val version = root.optInt("version", 0)
                if (version !in 2..4) {
                    return TabSessionSnapshot(emptyList(), null)
                }
                val array = root.optJSONArray("tabs") ?: return TabSessionSnapshot(emptyList(), null)
                val requestedCurrent = root.optInt("currentTabId", -1)
                val entries = mutableListOf<TabSessionEntry>()
                val usedIds = mutableSetOf<Int>()
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optInt("id", -1)
                    val url = item.optString("url", "")
                    if (id < 0 || !Util.isHttp(url) || !usedIds.add(id)) continue
                    val entry = TabSessionEntry(
                        id = id,
                        title = item.optString("title", ""),
                        url = url,
                        isDiscarded = version >= 3 && item.optBoolean("discarded", false),
                        isPinned = version >= 4 && item.optBoolean("pinned", false)
                    )
                    if (entries.size < limit) {
                        entries.add(entry)
                    } else if (id == requestedCurrent) {
                        // Keep the active page even when it sits beyond the metadata cap.
                        entries[entries.lastIndex] = entry
                    }
                    val currentIncluded = entries.any { it.id == requestedCurrent }
                    if (entries.size >= limit && (currentIncluded || requestedCurrent < 0)) break
                }
                val currentId = requestedCurrent.takeIf { id -> entries.any { it.id == id } }
                    ?: entries.firstOrNull()?.id
                TabSessionSnapshot(entries, currentId)
            }
        } catch (_: Exception) {
            TabSessionSnapshot(emptyList(), null)
        }
    }

    /** Legacy helper retained for old session arrays and focused tests. */
    fun restoreUrls(serialized: String, limit: Int = DEFAULT_RESTORE_LIMIT): List<String> {
        if (limit <= 0) return emptyList()
        val result = mutableListOf<String>()
        try {
            val array = JSONArray(serialized)
            for (index in 0 until array.length()) {
                val url = array.optString(index)
                if (Util.isHttp(url)) result.add(url)
                if (result.size >= limit) break
            }
        } catch (_: Exception) {
            // A malformed old session is treated as an empty session.
        }
        return result
    }

    fun clear() {
        mutableTabs.clear()
        current = null
    }
}
