package com.kushan.browser.workspace

/**
 * Pure state for browser-owned floating WebView windows.
 * Coordinates are pixels relative to the browser content area, never screen coordinates.
 * This class does not create, attach, or destroy WebViews.
 */
data class FloatingWindow(
    val id: Long,
    val tabId: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val minimized: Boolean,
    val zOrder: Long
)

data class WindowViewport(val width: Int, val height: Int)

class FloatingWindowController(
    private val minWidth: Int = 240,
    private val minHeight: Int = 180,
    private val edgeMargin: Int = 8
) {
    private val windows = mutableListOf<FloatingWindow>()
    private var nextId = 1L
    private var nextZOrder = 1L

    val all: List<FloatingWindow>
        get() = windows.sortedBy { it.zOrder }

    fun create(tabId: Int, viewport: WindowViewport): FloatingWindow? {
        if (tabId < 0 || viewport.width < minWidth || viewport.height < minHeight) return null
        if (windows.any { it.tabId == tabId }) return null

        val width = (viewport.width * 0.82f).toInt().coerceIn(minWidth, viewport.width)
        val height = (viewport.height * 0.62f).toInt().coerceIn(minHeight, viewport.height)
        val offset = (windows.size * 24).coerceAtMost(120)
        val bounds = clampBounds(
            x = edgeMargin + offset,
            y = edgeMargin + offset,
            width = width,
            height = height,
            viewport = viewport
        )
        return FloatingWindow(
            id = nextId++,
            tabId = tabId,
            x = bounds.first,
            y = bounds.second,
            width = bounds.third,
            height = bounds.fourth,
            minimized = false,
            zOrder = nextZOrder++
        ).also(windows::add)
    }

    fun bringToFront(windowId: Long): Boolean {
        val index = windows.indexOfFirst { it.id == windowId }
        if (index < 0) return false
        windows[index] = windows[index].copy(zOrder = nextZOrder++)
        return true
    }

    fun move(windowId: Long, x: Int, y: Int, viewport: WindowViewport): Boolean =
        update(windowId, viewport) { current ->
            val bounds = clampBounds(x, y, current.width, current.height, viewport)
            current.copy(x = bounds.first, y = bounds.second)
        }

    fun resize(
        windowId: Long,
        width: Int,
        height: Int,
        viewport: WindowViewport
    ): Boolean = update(windowId, viewport) { current ->
        val bounds = clampBounds(current.x, current.y, width, height, viewport)
        current.copy(
            x = bounds.first,
            y = bounds.second,
            width = bounds.third,
            height = bounds.fourth
        )
    }

    fun minimize(windowId: Long): Boolean =
        updateWithoutViewport(windowId) { it.copy(minimized = true) }

    fun restore(windowId: Long): Boolean =
        updateWithoutViewport(windowId) { it.copy(minimized = false, zOrder = nextZOrder++) }

    fun close(windowId: Long): Boolean = windows.removeAll { it.id == windowId }

    fun removeTab(tabId: Int) {
        windows.removeAll { it.tabId == tabId }
    }

    fun clear() {
        windows.clear()
        nextId = 1L
        nextZOrder = 1L
    }

    private fun update(
        windowId: Long,
        viewport: WindowViewport,
        transform: (FloatingWindow) -> FloatingWindow
    ): Boolean {
        if (viewport.width < minWidth || viewport.height < minHeight) return false
        val index = windows.indexOfFirst { it.id == windowId }
        if (index < 0) return false
        windows[index] = transform(windows[index])
        return true
    }

    private fun updateWithoutViewport(
        windowId: Long,
        transform: (FloatingWindow) -> FloatingWindow
    ): Boolean {
        val index = windows.indexOfFirst { it.id == windowId }
        if (index < 0) return false
        windows[index] = transform(windows[index])
        return true
    }

    private fun clampBounds(
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        viewport: WindowViewport
    ): Quad {
        val safeWidth = width.coerceIn(minWidth, viewport.width)
        val safeHeight = height.coerceIn(minHeight, viewport.height)
        val maxX = (viewport.width - safeWidth).coerceAtLeast(0)
        val maxY = (viewport.height - safeHeight).coerceAtLeast(0)
        return Quad(
            x.coerceIn(0, maxX),
            y.coerceIn(0, maxY),
            safeWidth,
            safeHeight
        )
    }

    private data class Quad(val first: Int, val second: Int, val third: Int, val fourth: Int)
}
