package com.kushan.browser.tabs

import com.kushan.browser.Util
import org.json.JSONArray

/** Owns tab metadata, ordering, selection and URL-only session persistence. */
data class Tab(
    val id: Int,
    var title: String = "",
    var url: String = ""
)

class TabRepository {
    private val mutableTabs = mutableListOf<Tab>()
    private var nextId = 0

    /** Return a snapshot so callers cannot mutate repository ordering. */
    val tabs: List<Tab>
        get() = mutableTabs.toList()

    var current: Tab? = null
        private set

    fun create(): Tab {
        val tab = Tab(nextId++)
        mutableTabs.add(tab)
        return tab
    }

    /** Selects the repository-owned instance matching this tab ID. */
    fun select(tab: Tab): Boolean {
        val canonical = mutableTabs.firstOrNull { it.id == tab.id } ?: return false
        current = canonical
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

    fun serializeUrls(): String {
        val result = JSONArray()
        mutableTabs.forEach { tab ->
            if (Util.isHttp(tab.url)) result.put(tab.url)
        }
        return result.toString()
    }

    fun restoreUrls(serialized: String, limit: Int = 8): List<String> {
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
