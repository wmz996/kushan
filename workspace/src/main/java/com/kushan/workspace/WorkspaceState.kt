package com.kushan.workspace

import com.kushan.core.model.PaneStatus
import com.kushan.core.util.Ids

/**
 * 窗格布局与绑定的唯一状态源。
 * 所有增删窗格的操作都返回「被腾空的 tabId」，让上层决定是销毁还是留后台。
 */
class WorkspaceState(private val idFactory: () -> String = { Ids.next("tab") }) {

    var layout: LayoutMode = LayoutMode.TWO
        private set

    var focusedIndex: Int = 0
        private set

    private val panes = mutableListOf<Pane>()

    init {
        ensurePanes(LayoutMode.TWO.panes)
    }

    fun panes(): List<Pane> = panes.toList()

    fun pane(index: Int): Pane? = panes.getOrNull(index)

    fun focusedPane(): Pane? = panes.getOrNull(focusedIndex)

    fun size(): Int = panes.size

    fun tabIds(): List<String> = panes.map { it.tabId }

    fun indexOfTab(tabId: String): Int = panes.indexOfFirst { it.tabId == tabId }

    fun isShown(tabId: String): Boolean = panes.any { it.tabId == tabId }

    /**
     * 把一个标签摆到某个窗格里。已经在别的窗格显示时只切焦点，不搬动，
     * 这样「点标签」既能把后台标签换进来，也能定位到已有的窗格。
     */
    fun show(tabId: String, paneIndex: Int = focusedIndex): Boolean {
        val existing = indexOfTab(tabId)
        if (existing >= 0) {
            focus(existing)
            return false
        }
        val target = if (paneIndex in panes.indices) paneIndex else focusedIndex
        assign(target, tabId)
        focus(target)
        return true
    }

    /** 淡出到后台：把窗格让给另一个标签，返回被换下的 tabId。 */
    fun unload(tabId: String, replacement: String): String? {
        val pane = panes.firstOrNull { it.tabId == tabId } ?: return null
        val old = pane.tabId
        pane.tabId = replacement
        pane.reset()
        return old
    }

    /** 切换到指定布局，返回不再显示但仍有标签的 tabId。 */
    fun setLayout(mode: LayoutMode): List<String> {
        val dropped = mutableListOf<String>()
        if (mode.panes < panes.size) {
            while (panes.size > mode.panes) {
                dropped.add(panes.removeAt(panes.size - 1).tabId)
            }
        } else {
            ensurePanes(mode.panes)
        }
        layout = mode
        panes.forEachIndexed { index, pane -> pane.index = index }
        if (focusedIndex >= panes.size) focusedIndex = panes.size - 1
        if (focusedIndex < 0) focusedIndex = 0
        return dropped
    }

    fun ensurePanes(count: Int) {
        while (panes.size < count) {
            panes.add(Pane(panes.size, idFactory()))
        }
    }

    fun focus(index: Int) {
        if (index in panes.indices) focusedIndex = index
    }

    fun assign(paneIndex: Int, tabId: String) {
        val pane = panes.getOrNull(paneIndex) ?: return
        if (pane.tabId == tabId) return
        val existing = panes.indexOfFirst { it.tabId == tabId }
        if (existing >= 0 && existing != paneIndex) {
            panes[existing].tabId = pane.tabId
            panes[existing].reset()
        }
        pane.tabId = tabId
        pane.reset()
    }

    /** 该标签被关闭时调用：换成一个新空白标签，返回旧的 tabId。 */
    fun replaceTab(tabId: String): String? {
        val pane = panes.firstOrNull { it.tabId == tabId } ?: return null
        pane.tabId = idFactory()
        pane.reset()
        return pane.tabId
    }

    fun setStatus(tabId: String, status: PaneStatus, detail: String = "") {
        panes.firstOrNull { it.tabId == tabId }?.let {
            it.status = status
            it.detail = detail
        }
    }

    fun resetAllStatus() {
        panes.forEach { it.reset() }
    }

    /** 当前实际可用的标签集合（用于清理后台标签）。 */
    fun tabIdsInUse(): Set<String> = panes.map { it.tabId }.toSet()
}
