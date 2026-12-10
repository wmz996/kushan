package com.kushan.browser

import com.kushan.browser.tabs.Tab

import android.net.Uri
import android.os.Message
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView

/** Browser actions requested by WebChromeClient, implemented by the UI layer. */
interface BrowserChromeCallbacks {
    fun onCreateWindow(tab: Tab, isUserGesture: Boolean, resultMessage: Message?): Boolean
    fun onCloseWindow(window: WebView?)
    fun onProgressChanged(tab: Tab, progress: Int)
    fun onReceivedTitle(tab: Tab, title: String?)
    fun onShowFileChooser(
        tab: Tab,
        callback: ValueCallback<Array<Uri>>?,
        params: WebChromeClient.FileChooserParams?
    ): Boolean
}

/** Keeps platform WebChromeClient callbacks out of BrowserActivity. */
class BrowserWebChromeClient(
    private val tab: Tab,
    private val callbacks: BrowserChromeCallbacks
) : WebChromeClient() {

    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?
    ): Boolean = callbacks.onCreateWindow(tab, isUserGesture, resultMsg)

    override fun onCloseWindow(window: WebView?) {
        callbacks.onCloseWindow(window)
    }

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        callbacks.onProgressChanged(tab, newProgress)
    }

    override fun onReceivedTitle(view: WebView?, title: String?) {
        callbacks.onReceivedTitle(tab, title)
    }

    override fun onShowFileChooser(
        view: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?
    ): Boolean = callbacks.onShowFileChooser(tab, filePathCallback, fileChooserParams)
}
