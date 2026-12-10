package com.kushan.browser.workspace

import org.json.JSONArray
import org.json.JSONObject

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

data class WindowViewport(
    val width: Int,
    val height: Int,
    val density: Float = 1f
)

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
        val requiredWidth = minWidthFor(viewport)
        val requiredHeight = minHeightFor(viewport)
        if (tabId < 0 || viewport.width < requiredWidth || viewport.height < requiredHeight) return null
        if (windows.any { it.tabId == tabId }) return null

        val width = (viewport.width * 0.82f).toInt().coerceIn(requiredWidth, viewport.width)
        val height = (viewport.height * 0.62f).toInt().coerceIn(requiredHeight, viewport.height)
        val offset = (windows.size * 24).coerceAtMost(120)
        val margin = edgeMarginFor(viewport)
        val bounds = clampBounds(margin + offset, margin + offset, width, height, viewport)
        return FloatingWindow(
            id = nextId++,
            tabId = tabId,
            x = bounds.x,
            y = bounds.y,
            width = bounds.width,
            height = bounds.height,
            minimized = false,
            zOrder = nextZOrder++
        ).also(windows::add)
    }

    fun findByTab(tabId: Int): FloatingWindow? = windows.firstOrNull { it.tabId == tabId }

    fun bringToFront(windowId: Long): Boolean = updateWithoutViewport(windowId) {
        it.copy(zOrder = nextZOrder++)
    }

    fun move(windowId: Long, x: Int, y: Int, viewport: WindowViewport): Boolean =
        update(windowId, viewport) { current ->
            val bounds = clampBounds(x, y, current.width, current.height, viewport)
            current.copy(x = bounds.x, y = bounds.y)
        }

    fun resize(windowId: Long, width: Int, height: Int, viewport: WindowViewport): Boolean =
        update(windowId, viewport) { current ->
            val bounds = clampBounds(current.x, current.y, width, height, viewport)
            current.copy(x = bounds.x, y = bounds.y, width = bounds.width, height = bounds.height)
        }

    /** Snap to any nearby content edge; corners can snap on both axes. */
    fun snapToEdges(windowId: Long, viewport: WindowViewport, thresholdPx: Int): Boolean =
        update(windowId, viewport) { current ->
            val maxX = (viewport.width - current.width).coerceAtLeast(0)
            val maxY = (viewport.height - current.height).coerceAtLeast(0)
            val x = when {
                current.x <= thresholdPx -> 0
                maxX - current.x <= thresholdPx -> maxX
                else -> current.x
            }
            val y = when {
                current.y <= thresholdPx -> 0
                maxY - current.y <= thresholdPx -> maxY
                else -> current.y
            }
            current.copy(x = x, y = y)
        }

    fun minimize(windowId: Long): Boolean =
        updateWithoutViewport(windowId) { it.copy(minimized = true) }

    fun restore(windowId: Long): Boolean =
        updateWithoutViewport(windowId) { it.copy(minimized = false, zOrder = nextZOrder++) }

    fun close(windowId: Long): Boolean = windows.removeAll { it.id == windowId }

    fun removeTab(tabId: Int) {
        windows.removeAll { it.tabId == tabId }
    }

    fun serialize(): String {
        val array = JSONArray()
        windows.forEach { window ->
            array.put(
                JSONObject()
                    .put("id", window.id)
                    .put("tabId", window.tabId)
                    .put("x", window.x)
                    .put("y", window.y)
                    .put("width", window.width)
                    .put("height", window.height)
                    .put("minimized", window.minimized)
                    .put("zOrder", window.zOrder)
            )
        }
        return JSONObject().put("version", 1).put("windows", array).toString()
    }

    /** Restores only windows with unique IDs and tabs that still exist. */
    fun restore(serialized: String, validTabIds: Set<Int>) {
        clear()
        if (serialized.isBlank()) return
        try {
            val root = JSONObject(serialized)
            if (root.optInt("version", 0) != 1) return
            val array = root.optJSONArray("windows") ?: return
            val usedWindowIds = mutableSetOf<Long>()
            val usedTabIds = mutableSetOf<Int>()
            var maxId = 0L
            var maxZ = 0L
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optLong("id", -1L)
                val tabId = item.optInt("tabId", -1)
                if (id <= 0L || tabId !in validTabIds) continue
                if (!usedWindowIds.add(id) || !usedTabIds.add(tabId)) continue
                val zOrder = item.optLong("zOrder", id).coerceAtLeast(1L)
                windows.add(
                    FloatingWindow(
                        id = id,
                        tabId = tabId,
                        x = item.optInt("x", edgeMargin).coerceAtLeast(0).coerceAtMost(10000),
                        y = item.optInt("y", edgeMargin).coerceAtLeast(0).coerceAtMost(10000),
                        width = item.optInt("width", 720).coerceIn(minWidth, 10000),
                        height = item.optInt("height", 900).coerceIn(minHeight, 10000),
                        minimized = item.optBoolean("minimized", false),
                        zOrder = zOrder
                    )
                )
                maxId = maxOf(maxId, id)
                maxZ = maxOf(maxZ, zOrder)
            }
            nextId = maxId + 1L
            nextZOrder = maxZ + 1L
        } catch (_: Exception) {
            clear()
        }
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
        if (viewport.width < minWidthFor(viewport) || viewport.height < minHeightFor(viewport)) return false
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
    ): Bounds {
        val safeWidth = width.coerceIn(minWidthFor(viewport), viewport.width)
        val safeHeight = height.coerceIn(minHeightFor(viewport), viewport.height)
        val maxX = (viewport.width - safeWidth).coerceAtLeast(0)
        val maxY = (viewport.height - safeHeight).coerceAtLeast(0)
        return Bounds(x.coerceIn(0, maxX), y.coerceIn(0, maxY), safeWidth, safeHeight)
    }

    private fun minWidthFor(viewport: WindowViewport): Int =
        maxOf(minWidth, (240f * viewport.density.coerceAtLeast(0.5f)).toInt())

    private fun minHeightFor(viewport: WindowViewport): Int =
        maxOf(minHeight, (180f * viewport.density.coerceAtLeast(0.5f)).toInt())

    private fun edgeMarginFor(viewport: WindowViewport): Int =
        maxOf(edgeMargin, (8f * viewport.density.coerceAtLeast(0.5f)).toInt())

    private data class Bounds(val x: Int, val y: Int, val width: Int, val height: Int)
}
