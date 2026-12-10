package com.kushan.browser.ui.workspace

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.kushan.browser.tabs.Tab
import com.kushan.browser.tabs.TabSessionController
import com.kushan.browser.workspace.FloatingWindow
import com.kushan.browser.workspace.FloatingWindowController
import com.kushan.browser.workspace.WindowViewport

/**
 * Android view layer for browser-owned floating pages.
 *
 * It only reparents already-managed WebViews. Closing a window returns its tab to
 * the normal browser container; it never closes the tab or destroys its WebView.
 */
class FloatingWorkspaceView(
    private val context: Context,
    private val container: FrameLayout,
    private val sessions: TabSessionController,
    private val state: FloatingWindowController,
    private val onFocused: (Tab) -> Unit,
    private val onEmpty: () -> Unit,
    private val onChanged: () -> Unit = {}
) {
    private data class WindowViews(
        val root: FrameLayout,
        val body: FrameLayout,
        val title: TextView,
        val minimize: TextView,
        val resize: TextView
    )

    private val views = linkedMapOf<Long, WindowViews>()

    fun open(tab: Tab) {
        if (container.width <= 0 || container.height <= 0) {
            container.post { open(tab) }
            return
        }
        val viewport = viewport()
        val window = state.findByTab(tab.id) ?: state.create(tab.id, viewport) ?: return
        if (window.minimized) state.restore(window.id)
        val entry = views.getOrPut(window.id) { createWindow(window, tab) }
        sessions.attachTo(tab.id, entry.body)
        sessions.webView(tab.id).setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) focus(window.id)
            false
        }
        sessions.select(tab, preserveVisible = true)
        state.bringToFront(window.id)
        onFocused(tab)
        renderAll()
        updateVisibleTabs()
        onChanged()
    }

    /** Rebuilds the floating views from persisted state after tabs are restored. */
    fun restore(tabs: List<Tab>) {
        if (container.width <= 0 || container.height <= 0) {
            container.post { restore(tabs) }
            return
        }
        val byId = tabs.associateBy { it.id }
        state.all.toList().forEach { window ->
            val tab = byId[window.tabId] ?: run {
                state.removeTab(window.tabId)
                return@forEach
            }
            val entry = views.getOrPut(window.id) { createWindow(window, tab) }
            sessions.attachTo(tab.id, entry.body)
            sessions.webView(tab.id).setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) focus(window.id)
                false
            }
        }
        onViewportChanged()
        updateVisibleTabs()
        onChanged()
    }

    fun refreshTitle(tab: Tab) {
        state.findByTab(tab.id)?.let { window ->
            views[window.id]?.title?.text = tab.title.ifBlank { tab.url }
        }
    }

    fun removeTab(tabId: Int) {
        val window = state.findByTab(tabId) ?: return
        sessions.webView(tabId).setOnTouchListener(null)
        // Reattach before the session controller decides whether to destroy the tab.
        // The last remaining tab is kept alive and navigated home instead of being removed.
        sessions.attachTo(tabId, container)
        views.remove(window.id)?.let { container.removeView(it.root) }
        state.removeTab(tabId)
        updateVisibleTabs()
        if (state.all.isEmpty()) onEmpty()
        onChanged()
    }

    /** Leaves all tabs alive and returns their WebViews to the normal page container. */
    fun exit() {
        state.all.toList().forEach { window ->
            sessions.webView(window.tabId).setOnTouchListener(null)
            if (sessions.tabs.any { it.id == window.tabId }) {
                sessions.attachTo(window.tabId, container)
            }
            views.remove(window.id)?.let { container.removeView(it.root) }
        }
        views.clear()
        state.clear()
        sessions.setVisibleTabs(sessions.current?.let { setOf(it.id) }.orEmpty())
        onChanged()
    }

    fun onViewportChanged() {
        if (container.width <= 0 || container.height <= 0) return
        val viewport = viewport()
        state.all.toList().forEach { window ->
            state.resize(window.id, window.width, window.height, viewport)
            val resized = state.all.firstOrNull { it.id == window.id } ?: return@forEach
            state.move(window.id, resized.x, resized.y, viewport)
        }
        renderAll()
        onChanged()
    }

    /** Called before TabSessionController destroys its WebViews. */
    fun destroy() {
        state.all.forEach { window ->
            sessions.webView(window.tabId).setOnTouchListener(null)
        }
        views.values.forEach { container.removeView(it.root) }
        views.clear()
    }

    private fun createWindow(window: FloatingWindow, tab: Tab): WindowViews {
        val root = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                setColor(Color.rgb(31, 39, 43))
                setStroke(dp(1), Color.rgb(91, 111, 117))
                cornerRadius = dp(9).toFloat()
            }
            elevation = dp(10).toFloat()
            clipToOutline = true
        }
        val shell = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(
            shell,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.rgb(38, 50, 56))
        }
        val title = TextView(context).apply {
            text = tab.title.ifBlank { tab.url }
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(6), 0)
            contentDescription = "拖动窗口"
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(44), 1f))

        val minimize = actionButton(if (window.minimized) "□" else "−", "最小化或恢复窗口")
        val close = actionButton("×", "关闭浮窗，不关闭标签")
        header.addView(minimize, LinearLayout.LayoutParams(dp(40), dp(44)))
        header.addView(close, LinearLayout.LayoutParams(dp(40), dp(44)))
        shell.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
        ))

        val body = FrameLayout(context).apply {
            setBackgroundColor(Color.WHITE)
        }
        shell.addView(body, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val resize = TextView(context).apply {
            text = "◢"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(55, 71, 79))
            contentDescription = "调整窗口大小"
        }
        root.addView(
            resize,
            FrameLayout.LayoutParams(dp(30), dp(30), Gravity.BOTTOM or Gravity.END)
        )

        val entry = WindowViews(root, body, title, minimize, resize)
        title.setOnTouchListener(dragListener(window.id))
        resize.setOnTouchListener(resizeListener(window.id))
        minimize.setOnClickListener { toggleMinimized(window.id) }
        close.setOnClickListener { closeWindow(window.id) }
        container.addView(root)
        return entry
    }

    private fun actionButton(label: String, description: String) = TextView(context).apply {
        text = label
        textSize = 21f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(Color.rgb(55, 71, 79))
        }
        contentDescription = description
    }

    private fun dragListener(windowId: Long) = View.OnTouchListener { view, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val window = state.all.firstOrNull { it.id == windowId } ?: return@OnTouchListener false
                focus(windowId)
                view.tag = DragOrigin(event.rawX, event.rawY, window.x, window.y)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                val origin = view.tag as? DragOrigin ?: return@OnTouchListener false
                val viewport = viewport()
                state.move(
                    windowId,
                    origin.x + (event.rawX - origin.rawX).toInt(),
                    origin.y + (event.rawY - origin.rawY).toInt(),
                    viewport
                )
                render(windowId)
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                view.tag = null
                state.snapToEdges(windowId, viewport(), dp(24))
                render(windowId)
                onChanged()
                true
            }
            else -> false
        }
    }

    private fun resizeListener(windowId: Long) = View.OnTouchListener { view, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val window = state.all.firstOrNull { it.id == windowId } ?: return@OnTouchListener false
                view.tag = ResizeOrigin(event.rawX, event.rawY, window.width, window.height)
                focus(windowId)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                val origin = view.tag as? ResizeOrigin ?: return@OnTouchListener false
                state.resize(
                    windowId,
                    origin.width + (event.rawX - origin.rawX).toInt(),
                    origin.height + (event.rawY - origin.rawY).toInt(),
                    viewport()
                )
                render(windowId)
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                view.tag = null
                onChanged()
                true
            }
            else -> false
        }
    }

    private data class DragOrigin(val rawX: Float, val rawY: Float, val x: Int, val y: Int)
    private data class ResizeOrigin(val rawX: Float, val rawY: Float, val width: Int, val height: Int)

    private fun focus(windowId: Long) {
        state.bringToFront(windowId)
        val window = state.all.firstOrNull { it.id == windowId } ?: return
        val tab = sessions.tabs.firstOrNull { it.id == window.tabId } ?: return
        sessions.select(tab, preserveVisible = true)
        updateVisibleTabs()
        onFocused(tab)
        views[windowId]?.root?.bringToFront()
        renderAll()
        onChanged()
    }

    private fun toggleMinimized(windowId: Long) {
        val window = state.all.firstOrNull { it.id == windowId } ?: return
        // A restored/minimized window becomes the current browser tab, but all
        // other non-minimized floating pages remain visible at the same time.
        focus(windowId)
        if (window.minimized) {
            state.restore(windowId)
        } else {
            state.minimize(windowId)
        }
        renderAll()
        updateVisibleTabs()
        onChanged()
    }

    private fun closeWindow(windowId: Long) {
        val window = state.all.firstOrNull { it.id == windowId } ?: return
        val wasCurrent = sessions.current?.id == window.tabId
        sessions.webView(window.tabId).setOnTouchListener(null)
        views.remove(windowId)?.let { container.removeView(it.root) }
        state.close(windowId)
        if (sessions.tabs.any { it.id == window.tabId }) {
            sessions.attachTo(window.tabId, container)
        }

        if (state.all.isEmpty()) {
            updateVisibleTabs()
            onEmpty()
        } else if (wasCurrent) {
            // Keep the address bar and current-tab state aligned with a remaining window.
            state.all.maxByOrNull { it.zOrder }?.let { focus(it.id) }
        } else {
            updateVisibleTabs()
        }
        onChanged()
    }

    private fun renderAll() {
        state.all.forEach { window -> render(window.id) }
        state.all.forEach { window -> views[window.id]?.root?.bringToFront() }
    }

    private fun render(windowId: Long) {
        val window = state.all.firstOrNull { it.id == windowId } ?: return
        val entry = views[windowId] ?: return
        entry.minimize.text = if (window.minimized) "□" else "−"
        entry.body.visibility = if (window.minimized) View.GONE else View.VISIBLE
        entry.resize.visibility = if (window.minimized) View.GONE else View.VISIBLE
        val params = (entry.root.layoutParams as? FrameLayout.LayoutParams)
            ?: FrameLayout.LayoutParams(window.width, window.height)
        params.width = window.width
        params.height = if (window.minimized) dp(44) else window.height
        params.leftMargin = window.x
        params.topMargin = window.y
        params.gravity = Gravity.TOP or Gravity.START
        entry.root.layoutParams = params
    }

    private fun updateVisibleTabs() {
        val visible = state.all.filterNot { it.minimized }.map { it.tabId }.toMutableSet()
        if (visible.isEmpty()) sessions.current?.let { visible.add(it.id) }
        sessions.setVisibleTabs(visible)
    }

    private fun viewport() = WindowViewport(
        container.width,
        container.height,
        context.resources.displayMetrics.density
    )

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
