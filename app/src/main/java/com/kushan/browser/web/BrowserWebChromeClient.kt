package com.kushan.browser.web

import com.kushan.browser.tabs.Tab

import android.net.Uri
import android.graphics.Bitmap
import android.os.Message
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.PermissionRequest
import android.webkit.GeolocationPermissions

interface BrowserChromeCallbacks {
    fun onCreateWindow(tab: Tab, isUserGesture: Boolean, resultMessage: Message?): Boolean
    fun onCloseWindow(window: WebView?)
    fun onProgressChanged(tab: Tab, progress: Int)
    fun onReceivedTitle(tab: Tab, title: String?)
    fun onReceivedIcon(tab: Tab, icon: Bitmap?)
    fun onPermissionRequest(tab: Tab, request: PermissionRequest)
    fun onPermissionRequestCanceled(tab: Tab, request: PermissionRequest)
    fun onGeolocationPermissionsShowPrompt(tab: Tab, origin: String?, callback: GeolocationPermissions.Callback?)
    fun onGeolocationPermissionsHidePrompt(tab: Tab, origin: String?)
    fun onShowFileChooser(tab: Tab, callback: ValueCallback<Array<Uri>>?, params: WebChromeClient.FileChooserParams?): Boolean
}

class BrowserWebChromeClient(
    private val tab: Tab,
    private val callbacks: BrowserChromeCallbacks
) : WebChromeClient() {
    override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean =
        callbacks.onCreateWindow(tab, isUserGesture, resultMsg)
    override fun onCloseWindow(window: WebView?) = callbacks.onCloseWindow(window)
    override fun onProgressChanged(view: WebView?, newProgress: Int) = callbacks.onProgressChanged(tab, newProgress)
    override fun onReceivedTitle(view: WebView?, title: String?) = callbacks.onReceivedTitle(tab, title)
    override fun onReceivedIcon(view: WebView?, icon: Bitmap?) = callbacks.onReceivedIcon(tab, icon)
    override fun onPermissionRequest(request: PermissionRequest) =
        callbacks.onPermissionRequest(tab, request)
    override fun onPermissionRequestCanceled(request: PermissionRequest) =
        callbacks.onPermissionRequestCanceled(tab, request)
    override fun onGeolocationPermissionsShowPrompt(
        origin: String?,
        callback: GeolocationPermissions.Callback?
    ) = callbacks.onGeolocationPermissionsShowPrompt(tab, origin, callback)
    override fun onGeolocationPermissionsHidePrompt(origin: String?) =
        callbacks.onGeolocationPermissionsHidePrompt(tab, origin)
    override fun onShowFileChooser(view: WebView?, filePathCallback: ValueCallback<Array<Uri>>?, fileChooserParams: FileChooserParams?): Boolean =
        callbacks.onShowFileChooser(tab, filePathCallback, fileChooserParams)
}
