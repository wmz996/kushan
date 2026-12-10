package com.kushan.browser.ui.workspace

import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.kushan.browser.tabs.Tab
import com.kushan.browser.tabs.TabSessionController

/**
 * Owns the Android view tree for the two-page split workspace.
 *
 * WorkspaceController owns which tabs are paired; TabSessionController owns
 * WebView instances. This class only builds panes and reparents those instances.
 */
class SplitWorkspaceView(
    private val context: Context,
    private val container: FrameLayout,
    private val sessions: TabSessionController,
    private val onFocused: (Int) -> Unit
) {
    private var root: LinearLayout? = null
    private var renderedTabIds: List<Int> = emptyList()

    val isShowing: Boolean
        get() = root != null

    fun show(tabIds: List<Int>, currentTabId: Int?): Tab? {
        if (tabIds.size != 2 ||
            tabIds[0] == tabIds[1] ||
            tabIds.any { id -> sessions.tabs.none { it.id == id } }
        ) {
            return null
        }

        clear(currentTabId)
        val tabs = sessions.tabs
        val active = tabs.firstOrNull { it.id == currentTabId && it.id in tabIds }
            ?: tabs.firstOrNull { it.id == tabIds[0] }
            ?: return null
        if (!sessions.select(active)) return null

        val split = LinearLayout(context).apply {
            orientation = if (
                context.resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE
            ) {
                LinearLayout.HORIZONTAL
            } else {
                LinearLayout.VERTICAL
            }
        }
        val primaryPane = FrameLayout(context)
        val secondaryPane = FrameLayout(context)
        val primaryParams: LinearLayout.LayoutParams
        val secondaryParams: LinearLayout.LayoutParams
        if (split.orientation == LinearLayout.HORIZONTAL) {
            primaryParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            secondaryParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            primaryParams.marginEnd = dp(1)
            secondaryParams.marginStart = dp(1)
        } else {
            primaryParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            secondaryParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            primaryParams.bottomMargin = dp(1)
            secondaryParams.topMargin = dp(1)
        }
        split.addView(primaryPane, primaryParams)
        split.addView(secondaryPane, secondaryParams)
        split.setBackgroundColor(Color.parseColor("#2A3034"))
        container.addView(
            split,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val primaryId = tabIds[0]
        val secondaryId = tabIds[1]
        try {
            sessions.attachTo(primaryId, primaryPane)
            sessions.attachTo(secondaryId, secondaryPane)
            sessions.webView(primaryId).setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) onFocused(primaryId)
                false
            }
            sessions.webView(secondaryId).setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) onFocused(secondaryId)
                false
            }
            sessions.setVisibleTabs(tabIds.toSet())
            root = split
            renderedTabIds = tabIds.toList()
            return active
        } catch (error: Exception) {
            listOf(primaryId, secondaryId).forEach { tabId ->
                sessions.peekWebView(tabId)?.let { webView ->
                    webView.setOnTouchListener(null)
                    sessions.attachTo(tabId, container)
                }
            }
            container.removeView(split)
            sessions.setVisibleTabs(currentTabId?.let { setOf(it) }.orEmpty())
            throw error
        }
    }

    /** Returns existing page views to the normal browser container without creating new ones. */
    fun clear(currentTabId: Int?) {
        renderedTabIds.forEach { tabId ->
            if (sessions.tabs.any { it.id == tabId }) {
                sessions.peekWebView(tabId)?.let { webView ->
                    webView.setOnTouchListener(null)
                    sessions.attachTo(tabId, container)
                }
            }
        }
        root?.let(container::removeView)
        root = null
        renderedTabIds = emptyList()
        sessions.setVisibleTabs(currentTabId?.let { setOf(it) }.orEmpty())
    }

    fun destroy(currentTabId: Int?) {
        clear(currentTabId)
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
