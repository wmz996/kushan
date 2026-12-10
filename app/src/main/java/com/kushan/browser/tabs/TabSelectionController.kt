package com.kushan.browser.tabs

/**
 * Owns temporary tab multi-selection state.
 *
 * This state is intentionally not persisted: selection is an in-progress UI operation,
 * not part of the browser session. It stores IDs only and never owns or closes WebViews.
 */
class TabSelectionController {
    private val selectedIds = linkedSetOf<Int>()

    var isActive: Boolean = false
        private set

    val selectedTabIds: Set<Int>
        get() = selectedIds.toSet()

    fun activate() {
        selectedIds.clear()
        isActive = true
    }

    fun deactivate() {
        selectedIds.clear()
        isActive = false
    }

    fun toggle(tabId: Int, availableTabIds: Set<Int>): Boolean {
        if (!isActive || tabId !in availableTabIds) return false
        if (!selectedIds.add(tabId)) selectedIds.remove(tabId)
        return true
    }

    fun removeTab(tabId: Int) {
        selectedIds.remove(tabId)
    }

    fun selectedTabs(tabs: List<Tab>): List<Tab> =
        tabs.filter { it.id in selectedIds }
}
