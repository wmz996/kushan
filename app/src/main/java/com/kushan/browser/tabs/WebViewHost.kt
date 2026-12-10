package com.kushan.browser.tabs

import android.content.Context
import android.view.ViewGroup
import android.webkit.WebView

/**
 * Owns live WebView instances independently from tab metadata.
 * All attach/detach/destroy operations go through this class.
 */
class WebViewHost(private val context: Context) {
    private val instances = linkedMapOf<Int, WebView>()

    fun create(tabId: Int, desktop: Boolean): WebView {
        check(!instances.containsKey(tabId)) { "WebView already exists for tab $tabId" }
        return WebViewFactory.create(context, desktop).also { instances[tabId] = it }
    }

    fun get(tabId: Int): WebView? = instances[tabId]

    fun require(tabId: Int): WebView =
        instances[tabId] ?: error("No live WebView for tab $tabId")

    fun attach(parent: ViewGroup, tabId: Int) {
        val webView = require(tabId)
        (webView.parent as? ViewGroup)?.removeView(webView)
        parent.addView(webView)
    }

    fun destroy(tabId: Int) {
        val webView = instances.remove(tabId) ?: return
        webView.stopLoading()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
    }

    fun pauseAll() {
        instances.values.forEach { it.onPause() }
    }

    fun resumeAll() {
        instances.values.forEach { it.onResume() }
    }

    fun destroyAll() {
        instances.keys.toList().forEach { destroy(it) }
    }

    fun size(): Int = instances.size
}
