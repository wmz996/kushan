package com.kushan.browser

import android.content.Context
import android.net.Uri
import android.webkit.WebView

/** Full-document zoom, stored per host with a global fallback. */
object PageZoom {
    private const val PREFS = "page_zoom"
    private const val DEFAULT_KEY = "default"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun default(context: Context): Int = prefs(context).getInt(DEFAULT_KEY, 100).coerceIn(50, 200)

    fun get(context: Context, url: String): Int {
        val host = host(url) ?: return default(context)
        return prefs(context).getInt(host, default(context)).coerceIn(50, 200)
    }

    fun setDefault(context: Context, value: Int) {
        prefs(context).edit().putInt(DEFAULT_KEY, value.coerceIn(50, 200)).apply()
    }

    fun setForUrl(context: Context, url: String, value: Int) {
        val host = host(url) ?: return
        prefs(context).edit().putInt(host, value.coerceIn(50, 200)).apply()
    }

    fun apply(webView: WebView, url: String) {
        val percent = get(webView.context, url)
        val js = """
            (function(){
              var id='__kushan_page_zoom';
              var style=document.getElementById(id);
              if(!style){style=document.createElement('style');style.id=id;
                (document.head||document.documentElement).appendChild(style);}
              style.textContent='html{zoom:\u0024{percent / 100.0} !important}';
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun host(url: String): String? = try {
        Uri.parse(url).host?.lowercase()?.takeIf { it.isNotBlank() }
    } catch (_: Exception) { null }
}
