package com.kushan.browser

import com.kushan.browser.tabs.Tab

import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient

/** UI-facing events emitted by the WebView navigation adapter. */
interface BrowserPageCallbacks {
    fun onPageStarted(tab: Tab, url: String?)
    fun onPageFinished(tab: Tab, view: WebView, url: String?)
    fun onPageCommitVisible(tab: Tab, view: WebView)
    fun onMainFrameError(tab: Tab, errorCode: Int, description: CharSequence?)
    fun onMainFrameHttpError(tab: Tab, statusCode: Int)
    fun onSslError(tab: Tab)
    fun shouldOverrideUrl(url: String?): Boolean
}

/** Owns WebViewClient policy and translates platform callbacks into browser events. */
class BrowserWebViewClient(
    private val tab: Tab,
    private val callbacks: BrowserPageCallbacks
) : WebViewClient() {

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        callbacks.onPageStarted(tab, url)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        if (view != null) callbacks.onPageFinished(tab, view, url)
    }

    override fun onPageCommitVisible(view: WebView?, url: String?) {
        if (view != null) callbacks.onPageCommitVisible(tab, view)
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: android.webkit.WebResourceError?
    ) {
        if (request?.isForMainFrame == true) {
            callbacks.onMainFrameError(tab, error?.errorCode ?: -1, error?.description)
        }
    }

    override fun onReceivedHttpError(
        view: WebView?,
        request: WebResourceRequest?,
        errorResponse: WebResourceResponse?
    ) {
        if (request?.isForMainFrame == true) {
            callbacks.onMainFrameHttpError(tab, errorResponse?.statusCode ?: -1)
        }
    }

    override fun onReceivedSslError(
        view: WebView?,
        handler: SslErrorHandler?,
        error: SslError?
    ) {
        // Never allow a certificate error to proceed.
        handler?.cancel()
        callbacks.onSslError(tab)
    }

    override fun shouldOverrideUrlLoading(
        view: WebView?,
        request: WebResourceRequest?
    ): Boolean = callbacks.shouldOverrideUrl(request?.url?.toString())

    @Deprecated("old")
    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
        callbacks.shouldOverrideUrl(url)
}
