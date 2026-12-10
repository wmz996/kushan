package com.kushan.browser.downloads

import android.webkit.WebView
import com.kushan.browser.Util

/** Converts WebView download callbacks into browser download requests. */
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
