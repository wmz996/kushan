package com.kushan.browser

import com.kushan.browser.tabs.Tab

import android.webkit.WebView

/** Minimal UI surface needed by page-state coordination. */
interface BrowserPageUi {
    fun setLoading(progress: Int, visible: Boolean)
    fun isAddressFocused(): Boolean
    fun setAddress(value: String)
    fun updateNavigation()
    fun refreshTabs()
    fun showMessage(message: String)
}

/**
 * Owns page state transitions and browser page policies.
 * Android views and Activity lifecycle remain behind BrowserPageUi callbacks.
 */
class BrowserPageCoordinator(
    private val ui: BrowserPageUi,
    private val isCurrent: (Tab) -> Boolean,
    private val desktopMode: () -> Boolean,
    private val nightMode: () -> Boolean,
    private val displayUrl: (String) -> String,
    private val isAsset: (String) -> Boolean,
    private val afterLoad: (WebView, String) -> Unit,
    private val saveHistory: (title: String, url: String) -> Unit,
    private val shouldOverrideUrl: (String?) -> Boolean
) : BrowserPageCallbacks {

    override fun onPageStarted(tab: Tab, url: String?) {
        tab.url = url ?: tab.url
        if (isCurrent(tab)) {
            ui.setLoading(0, true)
            if (!ui.isAddressFocused()) ui.setAddress(displayUrl(tab.url))
        }
    }

    override fun onPageFinished(tab: Tab, view: WebView, url: String?) {
        tab.url = url ?: tab.url
        tab.title = view.title ?: ""
        if (isCurrent(tab)) {
            ui.setLoading(100, false)
            if (!ui.isAddressFocused()) ui.setAddress(displayUrl(tab.url))
            if (desktopMode() && !isAsset(tab.url)) Web.applyDesktop(view)
            Web.applyNight(view, nightMode())
            afterLoad(view, tab.url)
            ui.updateNavigation()
        }
        saveHistory(tab.title, tab.url)
        ui.refreshTabs()
    }

    override fun onPageCommitVisible(tab: Tab, view: WebView) {
        if (desktopMode() && !isAsset(tab.url)) Web.applyDesktop(view)
    }

    override fun onMainFrameError(tab: Tab, errorCode: Int, description: CharSequence?) {
        if (isCurrent(tab)) {
            ui.showMessage("网页加载失败：$errorCode ${description ?: ""}")
        }
    }

    override fun onMainFrameHttpError(tab: Tab, statusCode: Int) {
        if (isCurrent(tab)) ui.showMessage("网页返回 HTTP $statusCode")
    }

    override fun onSslError(tab: Tab) {
        if (isCurrent(tab)) ui.showMessage("网站证书验证失败，已阻止连接")
    }

    override fun shouldOverrideUrl(url: String?): Boolean = shouldOverrideUrl.invoke(url)
}
