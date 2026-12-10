package com.kushan.browser.workspace

import org.json.JSONArray
import org.json.JSONObject

/** Presentation modes that the workspace UI can render. */
enum class WorkspaceMode {
    TABS,
    SPLIT,
    FLOATING
}

/** A named group of tab IDs. Tab objects and WebView instances remain owned elsewhere. */
data class TabGroup(
    val id: Long,
    val name: String,
    val tabIds: List<Int>
)

/**
 * Owns workspace-only state: group membership and presentation mode.
 * It deliberately does not create, select, reorder, or destroy tabs/WebViews.
 */
class WorkspaceController {
    private data class MutableGroup(
        val id: Long,
        var name: String,
        val tabIds: MutableList<Int> = mutableListOf()
    )

    private val mutableGroups = mutableListOf<MutableGroup>()
    private var nextGroupId = 1L

    val groups: List<TabGroup>
        get() = mutableGroups.map { group ->
            TabGroup(group.id, group.name, group.tabIds.toList())
        }

    var mode: WorkspaceMode = WorkspaceMode.TABS
        private set

    fun createGroup(name: String): TabGroup {
        val normalized = normalizeName(name)
        val group = MutableGroup(nextGroupId++, normalized)
        mutableGroups.add(group)
        return TabGroup(group.id, group.name, emptyList())
    }

    fun renameGroup(groupId: Long, name: String): Boolean {
        val group = mutableGroups.firstOrNull { it.id == groupId } ?: return false
        val renamed = name.trim().take(40)
        if (renamed.isNotBlank()) group.name = renamed
        return true
    }

    /** Moves a tab into one group, removing any previous group membership. */
    fun assignTab(tabId: Int, groupId: Long): Boolean {
        if (tabId < 0) return false
        val target = mutableGroups.firstOrNull { it.id == groupId } ?: return false
        mutableGroups.forEach { it.tabIds.remove(tabId) }
        target.tabIds.add(tabId)
        return true
    }

    fun ungroupTab(tabId: Int): Boolean {
        var changed = false
        mutableGroups.forEach { changed = it.tabIds.remove(tabId) || changed }
        return changed
    }

    fun removeTab(tabId: Int) {
        mutableGroups.forEach { it.tabIds.remove(tabId) }
    }

    fun groupForTab(tabId: Int): Long? =
        mutableGroups.firstOrNull { tabId in it.tabIds }?.id

    fun tabsInGroup(groupId: Long): List<Int> =
        mutableGroups.firstOrNull { it.id == groupId }?.tabIds?.toList().orEmpty()

    fun setMode(mode: WorkspaceMode) {
        this.mode = mode
    }

    fun removeGroup(groupId: Long): Boolean =
        mutableGroups.removeAll { it.id == groupId }

    /** JSON is small workspace metadata only; WebView contents are never serialized here. */
    fun serialize(): String {
        val groupArray = JSONArray()
        mutableGroups.forEach { group ->
            val tabArray = JSONArray()
            group.tabIds.forEach(tabArray::put)
            groupArray.put(
                JSONObject()
                    .put("id", group.id)
                    .put("name", group.name)
                    .put("tabIds", tabArray)
            )
        }
        return JSONObject()
            .put("version", 1)
            .put("mode", mode.name)
            .put("groups", groupArray)
            .toString()
    }

    /**
     * Restores only groups referencing currently restored tabs.
     * Duplicate tab memberships are resolved by keeping the first valid group entry.
     */
    fun restore(serialized: String, validTabIds: Set<Int>) {
        clear()
        if (serialized.isBlank() || validTabIds.isEmpty()) return

        try {
            val root = JSONObject(serialized)
            if (root.optInt("version", 0) != 1) return

            mode = runCatching {
                WorkspaceMode.valueOf(root.optString("mode", WorkspaceMode.TABS.name))
            }.getOrDefault(WorkspaceMode.TABS)

            val groupArray = root.optJSONArray("groups") ?: return
            val usedGroupIds = mutableSetOf<Long>()
            val assignedTabs = mutableSetOf<Int>()
            var maxGroupId = 0L

            for (index in 0 until groupArray.length()) {
                val item = groupArray.optJSONObject(index) ?: continue
                val groupId = item.optLong("id", 0L)
                if (groupId <= 0L || !usedGroupIds.add(groupId)) continue

                val group = MutableGroup(
                    id = groupId,
                    name = normalizeName(item.optString("name", "新分组"))
                )
                val tabArray = item.optJSONArray("tabIds")
                if (tabArray != null) {
                    for (tabIndex in 0 until tabArray.length()) {
                        val tabId = tabArray.optInt(tabIndex, -1)
                        if (tabId in validTabIds && assignedTabs.add(tabId)) {
                            group.tabIds.add(tabId)
                        }
                    }
                }
                mutableGroups.add(group)
                if (groupId > maxGroupId) maxGroupId = groupId
            }
            nextGroupId = maxGroupId + 1L
        } catch (_: Exception) {
            clear()
        }
    }

    fun clear() {
        mutableGroups.clear()
        nextGroupId = 1L
        mode = WorkspaceMode.TABS
    }

    private fun normalizeName(value: String): String =
        value.trim().take(40).ifBlank { "新分组" }
}
