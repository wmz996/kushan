package com.kushan.browser.tabs

import com.kushan.browser.web.WebViewHost

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView

/**
 * Coordinates tab metadata with live WebView instances.
 * It owns visibility and attachment transitions without knowing workspace UI layout.
 *
 * Releasing is always an explicit user action. This controller never automatically
 * destroys hidden pages because it cannot know whether an AI response is streaming.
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

    /** Returns a live WebView, recreating a deliberately released page if necessary. */
    fun webView(tabId: Int): WebView {
        val tab = tabs.firstOrNull { it.id == tabId }
            ?: error("No tab metadata for tab $tabId")
        return ensureLive(tab)
    }

    /** Read-only lookup used by callbacks that must not recreate released pages. */
    fun peekWebView(tabId: Int): WebView? = webViewHost.get(tabId)

    /** Move one managed WebView into the workspace pane supplied by the UI layer. */
    fun attachTo(tabId: Int, parent: ViewGroup) {
        val tab = tabs.firstOrNull { it.id == tabId }
            ?: error("No tab metadata for tab $tabId")
        ensureLive(tab, parent)
    }

    fun create(url: String, select: Boolean = true): Tab =
        createTab(
            url = url,
            select = select,
            restoredId = null,
            title = "",
            discarded = false,
            pinned = false
        )

    private fun createTab(
        url: String,
        select: Boolean,
        restoredId: Int?,
        title: String,
        discarded: Boolean,
        pinned: Boolean
    ): Tab {
        val tab = repository.create(restoredId)
        tab.title = title
        tab.url = url
        tab.isDiscarded = discarded
        tab.isPinned = pinned

        try {
            if (!discarded) ensureLive(tab, container)
            if (select) select(tab)
            return tab
        } catch (error: Exception) {
            webViewHost.destroy(tab.id)
            repository.remove(tab)
            visibleTabIds = visibleTabIds - tab.id
            throw error
        }
    }

    private fun ensureLive(tab: Tab, parent: ViewGroup? = null): WebView {
        val existing = webViewHost.get(tab.id)
        if (existing != null) {
            if (parent != null) webViewHost.attach(parent, tab.id)
            tab.isDiscarded = false
            return existing
        }

        val webView = webViewHost.create(tab.id, desktopMode())
        try {
            webView.visibility = View.GONE
            configureWebView(tab, webView)
            webViewHost.attach(parent ?: container, tab.id)
            tab.isDiscarded = false
            if (tab.url.isNotBlank()) webView.loadUrl(tab.url)
            return webView
        } catch (error: Exception) {
            webViewHost.destroy(tab.id)
            tab.isDiscarded = true
            throw error
        }
    }

    fun restoreSession(serialized: String, limit: Int = TabRepository.DEFAULT_RESTORE_LIMIT): Boolean {
        check(tabs.isEmpty()) { "A session can only be restored into an empty controller" }
        val snapshot = repository.parseSession(serialized, limit)
        if (snapshot.tabs.isEmpty()) return false

        try {
            val activeTabId = snapshot.currentTabId ?: snapshot.tabs.first().id
            snapshot.tabs.forEach { entry ->
                createTab(
                    url = entry.url,
                    select = false,
                    restoredId = entry.id,
                    title = entry.title,
                    // The process no longer owns any previous WebView instances. Restore
                    // metadata for all tabs, but defer background WebView creation until use.
                    discarded = entry.isDiscarded || entry.id != activeTabId,
                    pinned = entry.isPinned
                )
            }
            val selected = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
            // The current tab must be live, even if a malformed/older session marked it discarded.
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
     * Selecting a released tab recreates its WebView and loads its last saved URL.
     */
    fun select(tab: Tab, preserveVisible: Boolean = false): Boolean {
        if (!repository.select(tab)) return false
        val selected = current ?: return false
        ensureLive(selected)
        if (!preserveVisible || selected.id !in visibleTabIds) {
            visibleTabIds = setOf(selected.id)
        }
        applyVisibility()
        return true
    }

    /** Displays the requested managed pages and hides all other WebViews. */
    fun setVisibleTabs(tabIds: Set<Int>) {
        val validIds = tabs.asSequence().map { it.id }.filter { it in tabIds }.toSet()
        validIds.forEach { id ->
            tabs.firstOrNull { it.id == id }?.let { ensureLive(it) }
        }
        visibleTabIds = validIds.ifEmpty { current?.let { setOf(it.id) }.orEmpty() }
        applyVisibility()
    }

    /** Pin/unpin a tab through the tab repository's ordering rules. */
    fun setPinned(tabId: Int, pinned: Boolean): Boolean =
        repository.setPinned(tabId, pinned)

    /** Reorder two tabs while preserving the pinned section boundary. */
    fun swapTabs(firstTabId: Int, secondTabId: Int): Boolean =
        repository.swapTabs(firstTabId, secondTabId)

    /**
     * Destroy a background WebView but keep its tab metadata and URL.
     * Current/visible pages are protected so split and floating workspaces are not broken.
     * Reloading later restores the URL, but not in-page form state or active generation.
     */
    fun releaseBackground(tabId: Int): TabReleaseResult {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return TabReleaseResult.NOT_FOUND
        val result = TabReleasePolicy.evaluate(
            tabId = tabId,
            currentTabId = current?.id,
            visibleTabIds = visibleTabIds,
            isDiscarded = tab.isDiscarded,
            hasLiveWebView = webViewHost.get(tabId) != null
        )
        when (result) {
            TabReleaseResult.RELEASED -> {
                webViewHost.destroy(tabId)
                tab.isDiscarded = true
            }
            TabReleaseResult.ALREADY_RELEASED -> {
                // Repair stale metadata when the runtime instance is already absent.
                tab.isDiscarded = true
            }
            TabReleaseResult.CURRENT_OR_VISIBLE,
            TabReleaseResult.NOT_FOUND -> Unit
        }
        return result
    }

    private fun applyVisibility() {
        tabs.forEach { tab ->
            webViewHost.get(tab.id)?.visibility =
                if (tab.id in visibleTabIds) View.VISIBLE else View.GONE
        }
    }

    fun close(tab: Tab, homeUrl: String): Tab? {
        val existing = tabs.firstOrNull { it.id == tab.id } ?: return current
        if (tabs.size <= 1) {
            val webView = ensureLive(existing, container)
            existing.url = homeUrl
            webView.loadUrl(homeUrl)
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

    fun liveWebViewCount(): Int = webViewHost.size()

    fun pauseAll() = webViewHost.pauseAll()

    fun resumeAll() = webViewHost.resumeAll()

    fun destroy() {
        webViewHost.destroyAll()
        repository.clear()
        visibleTabIds = emptySet()
    }
}
