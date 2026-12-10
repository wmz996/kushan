package com.kushan.browser.workspace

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
        val normalized = name.trim().take(40).ifBlank { "新分组" }
        val group = MutableGroup(nextGroupId++, normalized)
        mutableGroups.add(group)
        return TabGroup(group.id, group.name, emptyList())
    }

    fun renameGroup(groupId: Long, name: String): Boolean {
        val group = mutableGroups.firstOrNull { it.id == groupId } ?: return false
        group.name = name.trim().take(40).ifBlank { group.name }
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
}
