package com.kushan.web

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView

/**
 * WebView 的统一配置。所有设置只在这里改，避免各页面各写一套。
 * 安全取舍：不开 JS 桥、不允许混合内容、不允许 file:// 访问。
 */
object WebConfig {

    const val DESKTOP_UA =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/124.0.0.0 Safari/537.36"

    @SuppressLint("SetJavaScriptEnabled")
    fun apply(view: WebView, desktop: Boolean) {
        val settings = view.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadsImagesAutomatically = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.setSupportZoom(true)
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.mediaPlaybackRequiresUserGesture = true
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.userAgentString = if (desktop) DESKTOP_UA else defaultUserAgent(view)
        settings.textZoom = 100
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
        view.isVerticalScrollBarEnabled = true
        view.isHorizontalScrollBarEnabled = false
        view.overScrollMode = WebView.OVER_SCROLL_IF_CONTENT_SCROLLS
        view.setBackgroundColor(0xFF0F1113.toInt())
    }

    private fun defaultUserAgent(view: WebView): String {
        val current = view.settings.userAgentString
        return if (current.isNullOrBlank() || current == DESKTOP_UA) {
            // 取系统默认 UA：临时清空再读回
            view.settings.userAgentString = ""
            view.settings.userAgentString.ifBlank { DEFAULT_MOBILE_UA }
        } else current
    }

    const val DEFAULT_MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/124.0.0.0 Mobile Safari/537.36"

    /**
     * 桌面模式下把视口拉到 1280，很多 AI 站点才会展开侧栏和完整编辑器。
     * 页面是 SPA，路由变化不会重新执行，所以 app 里在页面加载完和 1.2 秒后各注入一次。
     */
    fun desktopViewportScript(): String = """
        (function(){
          try {
            var m = document.querySelector('meta[name="viewport"]');
            if (!m) {
              m = document.createElement('meta');
              m.setAttribute('name','viewport');
              (document.head || document.documentElement).appendChild(m);
            }
            m.setAttribute('content','width=1280, minimum-scale=0.25, maximum-scale=3, user-scalable=yes');
          } catch (e) {}
        })();
    """.trimIndent()
}
