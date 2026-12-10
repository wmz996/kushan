package com.kushan.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import java.util.Locale

object Web {

    const val UA_DESKTOP =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    const val UA_IPHONE =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Mobile/15E148 Safari/604.1"

    /**
     * 手机版用真实 Chrome for Android 的 UA。
     * 关键点：不要带 WebView 的 "; wv"，否则 Google 登录、reCAPTCHA 会直接判定为不安全浏览器。
     */
    const val UA_ANDROID =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    /** 桌面版布局宽度（CSS px）。1280 差不多是笔记本的一半，手机上能看到排版骨架 */
    const val DESKTOP_WIDTH = 1280

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(w: WebView, desktop: Boolean) {
        val s = w.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.useWideViewPort = true
        s.loadWithOverviewMode = false
        s.textZoom = Prefs.textZoom
        s.mediaPlaybackRequiresUserGesture = false
        // 安全基线：不持久化表单内容（登录框里的账号密码不会被我们自己写盘），
        // 不允许网页读本地文件，不允许 HTTPS 页面偷偷加载 HTTP 资源。
        s.saveFormData = false
        s.mixedContentMode = if (Prefs.allowMixed) {
            WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        } else {
            WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.setGeolocationEnabled(false)
        try {
            s.setAllowFileAccessFromFileURLs(false)
            s.setAllowUniversalAccessFromFileURLs(false)
        } catch (e: Throwable) {
        }
        try {
            @Suppress("DEPRECATION")
            s.savePassword = false
        } catch (e: Throwable) {
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) s.safeBrowsingEnabled = true
        } catch (e: Throwable) {
        }
        s.cacheMode = WebSettings.LOAD_DEFAULT
        s.blockNetworkImage = false
        s.javaScriptCanOpenWindowsAutomatically = false
        s.setSupportMultipleWindows(true)
        val ua = uaFor(desktop)
        if (ua.isNotBlank()) s.userAgentString = ua
        try {
            s.forceDark = WebSettings.FORCE_DARK_OFF
        } catch (e: Throwable) {
        }
        w.setBackgroundColor(Color.parseColor("#121517"))
        w.isHorizontalScrollBarEnabled = false
        w.overScrollMode = View.OVER_SCROLL_NEVER
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
    }

    fun uaFor(desktop: Boolean): String {
        if (Prefs.ua.isNotBlank()) return Prefs.ua
        if (!Prefs.compatUa) return ""
        return if (desktop) UA_DESKTOP else UA_ANDROID
    }

    /**
     * 页面缩放：用 CSS zoom 整体放大/缩小，配合 textZoom 让纯文字页面也有反应。
     * 100% 时把注入的样式整段删掉，避免影响本来就有缩放脚本的站点。
     */
    fun applyZoom(w: WebView, pct: Int) {
        val p = pct.coerceIn(50, 250)
        try {
            w.settings.textZoom = (Prefs.textZoom * p / 100).coerceIn(40, 400)
        } catch (e: Throwable) {
        }
        val js = if (p == 100) """
            (function(){
              var e=document.getElementById('__ksn_zoom');
              if(e&&e.parentNode) e.parentNode.removeChild(e);
              var d=document.documentElement;
              if(d){d.style.zoom='';}
            })();
        """.trimIndent() else """
            (function(){
              var r=${String.format(Locale.US, "%.3f", p / 100f)};
              var d=document.documentElement;
              if(d) d.style.zoom=String(r);
              var id='__ksn_zoom';
              var e=document.getElementById(id);
              if(!e){e=document.createElement('style');e.id=id;(document.head||d).appendChild(e);}
              e.textContent='img,video,canvas,iframe{max-width:100%!important;}';
            })();
        """.trimIndent()
        w.evaluateJavascript(js, null)
    }

    /**
     * 桌面版的关键：把 viewport 改成 1280 宽，initial-scale 压到能塞进屏幕。
     * 手机站点通常自己写 viewport，所以要在 DOMContentLoaded 和延迟后再补一次；
     * 单页应用路由切换后也可能改回来，所以还有 onPageCommitVisible 兜底。
     */
    fun applyDesktop(w: WebView) {
        val d = w.context.resources.displayMetrics
        val cssWidth = d.widthPixels / d.density
        val scale = (cssWidth / DESKTOP_WIDTH.toFloat()).coerceIn(0.18f, 1f)
        val sc = String.format(Locale.US, "%.3f", scale)
        val js = """
            (function(){
              try{
                var W=$DESKTOP_WIDTH, S=$sc;
                function fix(){
                  var m=document.querySelector('meta[name=viewport]');
                  if(!m){m=document.createElement('meta');m.setAttribute('name','viewport');
                    (document.head||document.documentElement).appendChild(m);}
                  var c='width='+W+', initial-scale='+S+', minimum-scale=0.15, maximum-scale=6, user-scalable=yes';
                  if(m.getAttribute('content')!==c) m.setAttribute('content',c);
                  var de=document.documentElement;
                  de.style.webkitTextSizeAdjust='100%';
                  de.style.textSizeAdjust='100%';
                }
                fix();
                if(document.readyState!=='complete'){
                  document.addEventListener('DOMContentLoaded',fix,{once:true});
                  window.addEventListener('load',fix,{once:true});
                }
                setTimeout(fix,120); setTimeout(fix,600); setTimeout(fix,1600);
              }catch(e){}
            })();
        """.trimIndent()
        w.evaluateJavascript(js, null)
    }

    /** 夜间模式：整体反色 + 图片再反回来 */
    fun applyNight(w: WebView, on: Boolean) {
        val js = if (on) """
            (function(){
              var id='__ksn_night';
              if(document.getElementById(id)) return;
              var s=document.createElement('style');s.id=id;
              s.textContent='html{background:#111!important}body{background:#111!important;'+
                'filter:invert(1) hue-rotate(180deg)}'+
                'img,video,canvas,svg,iframe,picture,[style*="background-image"]{filter:invert(1) hue-rotate(180deg)!important}';
              (document.head||document.documentElement).appendChild(s);
            })();
        """ else """
            (function(){var e=document.getElementById('__ksn_night');if(e)e.remove();})();
        """
        w.evaluateJavascript(js, null)
    }

    fun pageMetaJs(): String = """
        (function(){
          try{
            var t=document.title||'';
            var d=document.querySelector('meta[name=description]');
            return JSON.stringify({title:t,desc:d?d.content:'',url:location.href});
          }catch(e){return JSON.stringify({title:'',desc:'',url:''});}
        })();
    """.trimIndent()

    fun injectCss(w: WebView, css: String) {
        val js = "(function(){var s=document.createElement('style');s.textContent=" +
                org.json.JSONObject.quote(css) + ";(document.head||document.documentElement).appendChild(s);})();"
        w.evaluateJavascript(js, null)
    }

    fun keepScreenOnNoop(c: Context) {}
}
