package com.kushan.browser

import android.content.Context
import android.view.ViewGroup
import android.webkit.WebView

/**
 * Owns live WebView instances independently from tab metadata.
 * All attach/detach/destroy operations go through this class.
 */
class WebViewHost {
    private val instances = linkedMapOf<Int, WebView>()

    fun create(context: Context, tabId: Int, desktop: Boolean): WebView {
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

    fun destroy(parent: ViewGroup, tabId: Int) {
        val webView = instances.remove(tabId) ?: return
        webView.stopLoading()
        (webView.parent as? ViewGroup)?.removeView(webView)
        parent.removeView(webView)
        webView.destroy()
    }

    fun destroyAll(parent: ViewGroup) {
        instances.keys.toList().forEach { destroy(parent, it) }
    }

    fun size(): Int = instances.size
}
