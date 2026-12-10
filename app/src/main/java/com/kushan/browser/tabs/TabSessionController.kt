package com.kushan.browser.tabs

import com.kushan.browser.web.WebViewHost

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView

/**
 * Coordinates tab metadata with live WebView instances.
 * It owns visibility and attachment transitions without knowing workspace UI layout.
 */
class TabSessionController(
    context: Context,
    private val container: ViewGroup,
    private val desktopMode: () -> Boolean,
    private val configureWebView: (Tab, WebView) -> Unit
) {
    private val repository = TabRepository()
    private val webViewHost = WebViewHost(context)
    private var visibleTabIds: Set<Int> = emptySet()

    val tabs: List<Tab>
        get() = repository.tabs

    val current: Tab?
        get() = repository.current

    fun webView(tabId: Int): WebView = webViewHost.require(tabId)

    /** Move one managed WebView into the workspace pane supplied by the UI layer. */
    fun attachTo(tabId: Int, parent: ViewGroup) {
        webViewHost.attach(parent, tabId)
    }

    fun create(url: String, select: Boolean = true): Tab =
        createTab(url, select, restoredId = null, title = "")

    private fun createTab(
        url: String,
        select: Boolean,
        restoredId: Int?,
        title: String
    ): Tab {
        val tab = repository.create(restoredId)
        try {
            tab.title = title
            val webView = webViewHost.create(tab.id, desktopMode())
            webView.visibility = View.GONE
            configureWebView(tab, webView)
            webViewHost.attach(container, tab.id)
            if (select) select(tab)
            webView.loadUrl(url)
            return tab
        } catch (error: Exception) {
            webViewHost.destroy(tab.id)
            repository.remove(tab)
            visibleTabIds = visibleTabIds - tab.id
            throw error
        }
    }

    fun restoreSession(serialized: String, limit: Int = 8): Boolean {
        check(tabs.isEmpty()) { "A session can only be restored into an empty controller" }
        val snapshot = repository.parseSession(serialized, limit)
        if (snapshot.tabs.isEmpty()) return false

        try {
            snapshot.tabs.forEach { entry ->
                createTab(
                    url = entry.url,
                    select = false,
                    restoredId = entry.id,
                    title = entry.title
                )
            }
            val selected = tabs.firstOrNull { it.id == snapshot.currentTabId } ?: tabs.first()
            select(selected)
            return true
        } catch (error: Exception) {
            webViewHost.destroyAll()
            repository.clear()
            visibleTabIds = emptySet()
            throw error
        }
    }

    /**
     * Select a tab. By default selection collapses to one visible page.
     * A workspace pane can preserve the current multi-page visibility set.
     */
    fun select(tab: Tab, preserveVisible: Boolean = false): Boolean {
        if (!repository.select(tab)) return false
        val selected = current ?: return false
        if (!preserveVisible || selected.id !in visibleTabIds) {
            visibleTabIds = setOf(selected.id)
        }
        applyVisibility()
        return true
    }

    /** Displays the requested managed pages and hides all other WebViews. */
    fun setVisibleTabs(tabIds: Set<Int>) {
        val validIds = tabs.asSequence().map { it.id }.filter { it in tabIds }.toSet()
        visibleTabIds = validIds.ifEmpty { current?.let { setOf(it.id) }.orEmpty() }
        applyVisibility()
    }

    private fun applyVisibility() {
        tabs.forEach { tab ->
            webViewHost.require(tab.id).visibility =
                if (tab.id in visibleTabIds) View.VISIBLE else View.GONE
        }
    }

    fun close(tab: Tab, homeUrl: String): Tab? {
        val existing = tabs.firstOrNull { it.id == tab.id } ?: return current
        if (tabs.size <= 1) {
            webViewHost.require(existing.id).loadUrl(homeUrl)
            return current
        }

        val wasCurrent = current?.id == existing.id
        val oldIndex = repository.remove(existing)
        if (oldIndex < 0) return current

        webViewHost.destroy(existing.id)
        visibleTabIds = visibleTabIds - existing.id
        if (wasCurrent) {
            val remaining = tabs
            val fallback = remaining[(oldIndex - 1).coerceAtLeast(0)]
            select(fallback)
        } else {
            applyVisibility()
        }
        return current
    }

    fun serializeSession(): String = repository.serializeSession()

    fun pauseAll() = webViewHost.pauseAll()

    fun resumeAll() = webViewHost.resumeAll()

    fun destroy() {
        webViewHost.destroyAll()
        repository.clear()
        visibleTabIds = emptySet()
    }
}
