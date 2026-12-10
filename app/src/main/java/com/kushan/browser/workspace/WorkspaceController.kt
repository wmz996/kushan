package com.kushan.browser.workspace

import org.json.JSONArray
import org.json.JSONObject

enum class WorkspaceMode {
    TABS,
    SPLIT,
    FLOATING
}

data class TabGroup(
    val id: Long,
    val name: String,
    val tabIds: List<Int>
)

/** Owns workspace-only state and never creates or destroys WebView instances. */
class WorkspaceController {
    private data class MutableGroup(
        val id: Long,
        var name: String,
        val tabIds: MutableList<Int> = mutableListOf()
    )

    private val mutableGroups = mutableListOf<MutableGroup>()
    private var nextGroupId = 1L
    private var splitPrimaryTabId: Int? = null
    private var splitSecondaryTabId: Int? = null

    val floatingWindows = FloatingWindowController()

    val groups: List<TabGroup>
        get() = mutableGroups.map { group ->
            TabGroup(group.id, group.name, group.tabIds.toList())
        }

    var mode: WorkspaceMode = WorkspaceMode.TABS
        private set

    fun createGroup(name: String): TabGroup {
        val group = MutableGroup(nextGroupId++, normalizeName(name))
        mutableGroups.add(group)
        return TabGroup(group.id, group.name, emptyList())
    }

    fun renameGroup(groupId: Long, name: String): Boolean {
        val group = mutableGroups.firstOrNull { it.id == groupId } ?: return false
        val renamed = name.trim().take(40)
        if (renamed.isNotBlank()) group.name = renamed
        return true
    }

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
        floatingWindows.removeTab(tabId)
        if (tabId == splitPrimaryTabId || tabId == splitSecondaryTabId) {
            setMode(WorkspaceMode.TABS)
        } else if (mode == WorkspaceMode.FLOATING && floatingWindows.all.isEmpty()) {
            mode = WorkspaceMode.TABS
        }
    }

    fun groupForTab(tabId: Int): Long? =
        mutableGroups.firstOrNull { tabId in it.tabIds }?.id

    fun tabsInGroup(groupId: Long): List<Int> =
        mutableGroups.firstOrNull { it.id == groupId }?.tabIds?.toList().orEmpty()

    fun setMode(mode: WorkspaceMode) {
        this.mode = mode
        if (mode != WorkspaceMode.SPLIT) {
            splitPrimaryTabId = null
            splitSecondaryTabId = null
        }
        if (mode != WorkspaceMode.FLOATING) {
            floatingWindows.clear()
        }
    }

    fun activateSplit(primaryTabId: Int, secondaryTabId: Int): Boolean {
        if (primaryTabId < 0 || secondaryTabId < 0 || primaryTabId == secondaryTabId) {
            return false
        }
        splitPrimaryTabId = primaryTabId
        splitSecondaryTabId = secondaryTabId
        mode = WorkspaceMode.SPLIT
        floatingWindows.clear()
        return true
    }

    fun splitTabIds(): List<Int> =
        listOfNotNull(splitPrimaryTabId, splitSecondaryTabId)

    fun removeGroup(groupId: Long): Boolean =
        mutableGroups.removeAll { it.id == groupId }

    /** Small workspace metadata only; WebView contents are never serialized here. */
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
            .put("version", 3)
            .put("mode", mode.name)
            .put("splitPrimaryTabId", splitPrimaryTabId ?: -1)
            .put("splitSecondaryTabId", splitSecondaryTabId ?: -1)
            .put("groups", groupArray)
            .put("floatingWindows", JSONObject(floatingWindows.serialize()))
            .toString()
    }

    /**
     * Restores only groups and split panes referencing currently restored tabs.
     * Version 1 is accepted, but a legacy SPLIT mode without pane IDs safely returns to TABS.
     */
    fun restore(serialized: String, validTabIds: Set<Int>) {
        clear()
        if (serialized.isBlank()) return

        try {
            val root = JSONObject(serialized)
            val version = root.optInt("version", 0)
            if (version !in 1..3) return

            val requestedMode = runCatching {
                WorkspaceMode.valueOf(root.optString("mode", WorkspaceMode.TABS.name))
            }.getOrDefault(WorkspaceMode.TABS)

            val groupArray = root.optJSONArray("groups") ?: JSONArray()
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
                maxGroupId = maxOf(maxGroupId, groupId)
            }
            nextGroupId = maxGroupId + 1L

            when (requestedMode) {
                WorkspaceMode.SPLIT -> {
                    if (version >= 2) {
                        val primary = root.optInt("splitPrimaryTabId", -1)
                        val secondary = root.optInt("splitSecondaryTabId", -1)
                        if (primary in validTabIds && secondary in validTabIds && primary != secondary) {
                            activateSplit(primary, secondary)
                        } else {
                            setMode(WorkspaceMode.TABS)
                        }
                    } else {
                        setMode(WorkspaceMode.TABS)
                    }
                }
                WorkspaceMode.FLOATING -> {
                    if (version >= 3) {
                        floatingWindows.restore(
                            root.optJSONObject("floatingWindows")?.toString().orEmpty(),
                            validTabIds
                        )
                    }
                    mode = if (version < 3 || floatingWindows.all.isNotEmpty()) {
                        // Versions 1–2 stored the workspace mode but had no window geometry.
                        // Preserve that legacy state; the Activity safely falls back to TABS
                        // when there are no concrete floating windows to reattach.
                        WorkspaceMode.FLOATING
                    } else {
                        WorkspaceMode.TABS
                    }
                }
                WorkspaceMode.TABS -> setMode(WorkspaceMode.TABS)
            }
        } catch (_: Exception) {
            clear()
        }
    }

    fun clear() {
        mutableGroups.clear()
        nextGroupId = 1L
        mode = WorkspaceMode.TABS
        splitPrimaryTabId = null
        splitSecondaryTabId = null
        floatingWindows.clear()
    }

    private fun normalizeName(value: String): String =
        value.trim().take(40).ifBlank { "新分组" }
}
