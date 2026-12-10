package com.kushan.browser.tabs

import com.kushan.browser.web.WebViewFactory
import com.kushan.browser.web.WebViewHost

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView

/**
 * Owns tab-session transitions and coordinates metadata with live WebView instances.
 * It has no Activity or UI widget dependency; the host supplies WebView setup.
 */
class TabSessionController(
    context: Context,
    private val container: ViewGroup,
    private val desktopMode: () -> Boolean,
    private val configureWebView: (Tab, WebView) -> Unit
) {
    private val repository = TabRepository()
    private val webViewHost = WebViewHost(context)

    val tabs: List<Tab>
        get() = repository.tabs

    val current: Tab?
        get() = repository.current

    fun webView(tabId: Int): WebView = webViewHost.require(tabId)

    fun create(url: String, select: Boolean = true): Tab {
        val tab = repository.create()
        try {
            val webView = webViewHost.create(tab.id, desktopMode())
            configureWebView(tab, webView)
            webViewHost.attach(container, tab.id)
            if (select) select(tab)
            webView.loadUrl(url)
            return tab
        } catch (error: Exception) {
            webViewHost.destroy(tab.id)
            repository.remove(tab)
            throw error
        }
    }

    fun select(tab: Tab): Boolean {
        if (!repository.select(tab)) return false
        val selected = current ?: return false
        tabs.forEach { candidate ->
            webViewHost.require(candidate.id).visibility =
                if (candidate === selected) View.VISIBLE else View.GONE
        }
        return true
    }

    /**
     * Closes a tab. If it is the only tab, it navigates to the supplied home URL.
     * Returns the selected tab after the operation.
     */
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
        if (wasCurrent) {
            val remaining = tabs
            val fallback = remaining[(oldIndex - 1).coerceAtLeast(0)]
            select(fallback)
        }
        return current
    }

    fun serializeUrls(): String = repository.serializeUrls()

    fun restoreUrls(serialized: String, limit: Int = 8): List<String> =
        repository.restoreUrls(serialized, limit)

    fun pauseAll() = webViewHost.pauseAll()

    fun resumeAll() = webViewHost.resumeAll()

    fun destroy() {
        webViewHost.destroyAll()
        repository.clear()
    }
}
