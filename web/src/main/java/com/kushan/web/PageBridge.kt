package com.kushan.web

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

/**
 * 注入到页面里的唯一 JS 桥。
 *
 * 只暴露两个能力，都要落在主线程处理：
 * - longPress：页面里长按链接 / 图片时上报目标，交给原生弹菜单（WebView 自己不带这个菜单）
 * - download：blob: / data: 这类浏览器自己下不了的地址，页面里转成 base64 交给原生落盘
 *
 * 不做任意 JS → 原生的通道，参数一律当作不可信数据，落盘前要过滤。
 */
class PageBridge(
    private val tabId: String,
    private val callbacks: Callbacks
) {

    interface Callbacks {
        fun onLongPress(tabId: String, url: String, imageUrl: String, text: String)
        fun onBridgeDownload(tabId: String, name: String, mime: String, dataUrl: String)
    }

    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun longPress(url: String?, image: String?, text: String?) {
        val u = url?.take(2048).orEmpty()
        val i = image?.take(2048).orEmpty()
        val t = text?.take(200).orEmpty()
        if (u.isEmpty() && i.isEmpty()) return
        main.post { callbacks.onLongPress(tabId, u, i, t) }
    }

    @JavascriptInterface
    fun download(name: String?, mime: String?, dataUrl: String?) {
        val n = name?.take(120).orEmpty()
        val m = mime?.take(80).orEmpty()
        val d = dataUrl.orEmpty()
        if (d.length < 24 || !d.startsWith("data:")) return
        main.post { callbacks.onBridgeDownload(tabId, n, m, d) }
    }
}
