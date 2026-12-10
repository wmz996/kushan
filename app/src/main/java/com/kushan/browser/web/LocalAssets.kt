package com.kushan.browser.web

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader

/**
 * 内置页面（首页、以后接入的 PWA 外壳）通过 https://appassets.androidplatform.net 提供，
 * 而不是 file://。这样 WebView 可以彻底关掉文件访问，网址也仍然是安全来源，
 * Service Worker 之类只认 https 的能力才有机会用上。
 */
object LocalAssets {

    const val HOST = "appassets.androidplatform.net"
    const val ORIGIN = "https://$HOST"

    @Volatile
    private var loader: WebViewAssetLoader? = null

    fun init(context: Context) {
        if (loader != null) return
        loader = WebViewAssetLoader.Builder()
            .addPathHandler(
                "/assets/",
                WebViewAssetLoader.AssetsPathHandler(context.applicationContext)
            )
            .build()
    }

    fun intercept(uri: Uri?): WebResourceResponse? {
        val l = loader ?: return null
        return try {
            l.shouldInterceptRequest(uri ?: return null)
        } catch (e: Exception) {
            null
        }
    }

    /** 是否是我们自己的内置页面（不算网页，不进历史、不显示地址） */
    fun isLocal(url: String?): Boolean {
        val u = url ?: return false
        return u.startsWith(ORIGIN, ignoreCase = true) ||
                u.startsWith("file:///android_asset", ignoreCase = true)
    }
}
