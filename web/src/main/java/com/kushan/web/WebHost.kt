package com.kushan.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import java.lang.ref.WeakReference

/**
 * 标签 id → WebView 的唯一托管处。
 *
 * 设计要点：
 * 1. WebView 归属 tab，不归属窗格。窗格切换标签只是把同一个 WebView 挪到另一个容器，
 *    这样登录态、对话历史、滚动位置都不会丢。
 * 2. 不在视野里的标签放进 stash（1x1、不可见但在窗口内），避免 GONE 导致页面被节流。
 * 3. Activity 只发指令，不碰 WebSettings / WebViewClient。
 */
class WebHost(
    private val activity: Activity,
    private val callbacks: Callbacks
) {

    interface Callbacks {
        fun onPageStarted(tabId: String, url: String)
        fun onPageFinished(tabId: String, url: String, title: String)
        fun onProgress(tabId: String, progress: Int)
        fun onNewWindowRequest(tabId: String, transport: WebView.WebViewTransport, message: Message): Boolean
        fun onDownloadRequest(url: String, userAgent: String, contentDisposition: String, mime: String)
        fun onFileChooser(callback: ValueCallback<Array<Uri>>): Boolean
        fun onRenderProcessGone(tabId: String)
        fun onPermissionRequest(origin: String)
        fun onBlockedInsecure(url: String)
        fun onLongPress(tabId: String, url: String, imageUrl: String, text: String)
        fun onBridgeDownload(tabId: String, name: String, mime: String, dataUrl: String)
    }

    private val views = HashMap<String, WebView>()
    private val stash: FrameLayout = FrameLayout(activity).apply {
        visibility = View.VISIBLE
        alpha = 0f
        isClickable = false
        isFocusable = false
    }

    var desktopMode: Boolean = false
        private set

    /** stash 需要挂到 Activity 的根布局里，attachStash 由 app 调用一次。 */
    fun stashView(): View = stash

    fun view(tabId: String): WebView? = views[tabId]

    fun has(tabId: String): Boolean = views.containsKey(tabId)

    fun activeCount(): Int = views.size

    @SuppressLint("SetJavaScriptEnabled")
    fun create(tabId: String): WebView {
        views[tabId]?.let { return it }
        val web = WebView(activity)
        WebConfig.apply(web, desktopMode)
        web.webViewClient = Client(tabId)
        web.webChromeClient = Chrome(tabId)
        web.setDownloadListener { url, userAgent, contentDisposition, mime, _ ->
            callbacks.onDownloadRequest(url, userAgent, contentDisposition, mime)
        }
        web.addJavascriptInterface(
            PageBridge(
                tabId,
                object : PageBridge.Callbacks {
                    override fun onLongPress(tabId: String, url: String, imageUrl: String, text: String) {
                        callbacks.onLongPress(tabId, url, imageUrl, text)
                    }

                    override fun onBridgeDownload(tabId: String, name: String, mime: String, dataUrl: String) {
                        callbacks.onBridgeDownload(tabId, name, mime, dataUrl)
                    }
                }
            ),
            BRIDGE_NAME
        )
        views[tabId] = web
        return web
    }

    fun attach(tabId: String, container: ViewGroup) {
        val web = create(tabId)
        (web.parent as? ViewGroup)?.removeView(web)
        container.removeAllViews()
        container.addView(
            web,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
    }

    /** 把 WebView 从窗格摘下但保持存活。 */
    fun detach(tabId: String) {
        val web = views[tabId] ?: return
        (web.parent as? ViewGroup)?.removeView(web)
        if (web.parent == null) {
            stash.addView(
                web,
                FrameLayout.LayoutParams(1, 1)
            )
        }
    }

    fun destroy(tabId: String) {
        val web = views.remove(tabId) ?: return
        (web.parent as? ViewGroup)?.removeView(web)
        try {
            web.stopLoading()
            web.loadUrl("about:blank")
            web.clearHistory()
            web.removeAllViews()
            web.destroy()
        } catch (e: Exception) {
            // 某些机型 destroy 后仍会回调，忽略
        }
    }

    fun destroyAll() {
        views.keys.toList().forEach { destroy(it) }
    }

    fun load(tabId: String, url: String) {
        if (url.isBlank()) return
        val web = create(tabId)
        web.loadUrl(url)
    }

    /** 后台标签：先挂进 stash 再加载，避免没父页的 WebView 被节流。 */
    fun loadHidden(tabId: String, url: String) {
        val web = create(tabId)
        if (web.parent == null) {
            stash.addView(web, FrameLayout.LayoutParams(1, 1))
        }
        if (url.isNotBlank()) web.loadUrl(url)
    }

    /**
     * blob: 地址交给页面自己读成 data URL，再通过桥落盘。
     * WebView 的 DownloadListener 拿不到 blob 的内容，只能这样绕。
     */
    fun captureBlob(tabId: String, url: String, name: String, mime: String) {
        val script = """
            (function(){
              try {
                fetch(${jsString(url)}).then(function(r){ return r.blob(); }).then(function(b){
                  var fr = new FileReader();
                  fr.onload = function(){
                    var d = String(fr.result || '');
                    try { kushan.download(${jsString(name)}, ${jsString(mime)}, d); } catch (e) {}
                  };
                  fr.readAsDataURL(b);
                }).catch(function(){});
              } catch (e) {}
            })();
        """.trimIndent()
        eval(tabId, script) { }
    }

    fun reload(tabId: String) {
        views[tabId]?.reload()
    }

    fun stop(tabId: String) {
        views[tabId]?.stopLoading()
    }

    fun canGoBack(tabId: String): Boolean = views[tabId]?.canGoBack() == true

    fun canGoForward(tabId: String): Boolean = views[tabId]?.canGoForward() == true

    fun goBack(tabId: String) {
        val web = views[tabId] ?: return
        if (web.canGoBack()) web.goBack() else callbacks.onPageStarted(tabId, web.url ?: "")
    }

    fun goForward(tabId: String) {
        val web = views[tabId] ?: return
        if (web.canGoForward()) web.goForward()
    }

    fun currentUrl(tabId: String): String = views[tabId]?.url ?: ""

    fun currentTitle(tabId: String): String = views[tabId]?.title ?: ""

    fun eval(tabId: String, script: String, result: (String?) -> Unit) {
        val web = views[tabId] ?: run {
            result(null)
            return
        }
        try {
            web.evaluateJavascript(script) { value -> result(value) }
        } catch (e: Exception) {
            result(null)
        }
    }

    fun setDesktopMode(enabled: Boolean) {
        desktopMode = enabled
        views.forEach { (_, web) ->
            WebConfig.apply(web, enabled)
            if (enabled) {
                web.evaluateJavascript(WebConfig.desktopViewportScript(), null)
            }
        }
    }

    fun applyViewport(tabId: String) {
        if (!desktopMode) return
        views[tabId]?.evaluateJavascript(WebConfig.desktopViewportScript(), null)
    }

    fun clearCookies() {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }

    private inner class Client(private val tabId: String) : WebViewClient() {

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url.toString()
            if (url.startsWith("http://") || url.startsWith("https://")) return false
            if (url.startsWith("about:") || url.startsWith("javascript:")) return false
            // 外部 scheme 交给系统，失败则忽略
            return try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                activity.startActivity(intent)
                true
            } catch (e: ActivityNotFoundException) {
                true
            } catch (e: Exception) {
                true
            }
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            callbacks.onPageStarted(tabId, url)
            view.evaluateJavascript(LONG_PRESS_JS, null)
        }

        override fun onPageFinished(view: WebView, url: String) {
            callbacks.onPageFinished(tabId, url, view.title ?: "")
            view.evaluateJavascript(LONG_PRESS_JS, null)
            if (desktopMode) {
                view.evaluateJavascript(WebConfig.desktopViewportScript(), null)
                view.postDelayed({
                    if (desktopMode) view.evaluateJavascript(WebConfig.desktopViewportScript(), null)
                }, 1200L)
            }
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: android.net.http.SslError) {
            // 证书有问题一律不继续，也不弹「继续访问」
            handler.cancel()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            views.remove(tabId)
            (view.parent as? ViewGroup)?.removeView(view)
            try {
                view.destroy()
            } catch (e: Exception) {
            }
            callbacks.onRenderProcessGone(tabId)
            return true
        }
    }

    private inner class Chrome(private val tabId: String) : WebChromeClient() {

        override fun onProgressChanged(view: WebView, newProgress: Int) {
            callbacks.onProgress(tabId, newProgress)
        }

        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message
        ): Boolean {
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
            return callbacks.onNewWindowRequest(tabId, transport, resultMsg)
        }

        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams
        ): Boolean = callbacks.onFileChooser(filePathCallback)

        override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
            // 麦克风/摄像头一律拒绝，避免网页静默申请
            request.deny()
            callbacks.onPermissionRequest(request.origin.toString())
        }
    }

    companion object {
        const val BRIDGE_NAME = "kushan"

        private fun jsString(value: String): String {
            val escaped = value
                .replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\n", " ")
                .replace("\r", " ")
            return "'" + escaped + "'"
        }

        /**
         * 长按检测：链接给菜单用，图片给「保存图片 / 分享图片」用。
         * 页面自己的 contextmenu 一般没实现，这里统一接管并禁掉默认行为。
         */
        val LONG_PRESS_JS: String = """
            (function(){
              if (window.__kushanLongPress) return;
              window.__kushanLongPress = 1;
              var timer = null, sx = 0, sy = 0, node = null;
              function pick(el){
                var hops = 0;
                while (el && el !== document.body && hops < 6) {
                  var tag = el.tagName || '';
                  if (tag === 'A' || tag === 'IMG') return el;
                  el = el.parentElement; hops++;
                }
                return null;
              }
              function fire(t){
                if (!t) return;
                var url = t.tagName === 'A' ? (t.href || '') : '';
                var img = '';
                if (t.tagName === 'IMG') img = t.currentSrc || t.src || '';
                else { var inner = t.querySelector && t.querySelector('img'); if (inner) img = inner.currentSrc || inner.src || ''; }
                var text = (t.innerText || t.alt || '').slice(0, 160);
                try { kushan.longPress(url, img, text); } catch (e) {}
              }
              document.addEventListener('touchstart', function(e){
                if (e.touches.length !== 1) return;
                node = pick(e.target);
                if (!node) return;
                sx = e.touches[0].clientX; sy = e.touches[0].clientY;
                clearTimeout(timer);
                timer = setTimeout(function(){ timer = null; fire(node); }, 500);
              }, true);
              document.addEventListener('touchmove', function(e){
                if (!timer) return;
                var x = e.touches[0].clientX, y = e.touches[0].clientY;
                if (Math.abs(x - sx) > 12 || Math.abs(y - sy) > 12) { clearTimeout(timer); timer = null; }
              }, true);
              document.addEventListener('touchend', function(){ if (timer) { clearTimeout(timer); timer = null; } }, true);
              document.addEventListener('contextmenu', function(e){
                var t = pick(e.target);
                if (!t) return;
                e.preventDefault();
                fire(t);
              }, true);
            })();
        """.trimIndent()
    }

    /** 用于在 app 里判断某个 WebView 是否仍然可用。 */
    fun weakView(tabId: String): WeakReference<WebView>? = views[tabId]?.let { WeakReference(it) }
}
