package com.kushan.browser

import android.webkit.WebView

/** Converts WebView download callbacks into validated browser download requests. */
class BrowserDownloadHandler(
    private val onDownloadRequested: (url: String, fileName: String) -> Unit
) {
    fun attach(webView: WebView) {
        webView.setDownloadListener { url, _, _, mimeType, _ ->
            if (url.isNullOrBlank()) return@setDownloadListener
            val fileName = Util.fileName(url, Util.extOf(url, mimeType))
            onDownloadRequested(url, fileName)
        }
    }
}
