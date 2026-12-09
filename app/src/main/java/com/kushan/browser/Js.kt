package com.kushan.browser

import android.content.Context
import android.webkit.WebView
import org.json.JSONTokener

object Js {

    private val cache = HashMap<String, String>()

    fun asset(c: Context, name: String): String =
        cache.getOrPut(name) { c.assets.open(name).bufferedReader().use { it.readText() } }

    /** 把一个脚本文件包成可立即执行的表达式 */
    fun wrap(c: Context, file: String, call: String): String =
        "(function(){" + asset(c, file) + "\nreturn " + call + ";})()"

    fun unquote(raw: String?): String? {
        if (raw == null || raw.isEmpty() || raw == "null" || raw == "undefined") return null
        val t = raw.trim()
        return try {
            if (t.startsWith("\"")) JSONTokener(t).nextValue() as? String else t
        } catch (e: Exception) {
            t
        }
    }

    fun eval(w: WebView, code: String, cb: ((String?) -> Unit)? = null) {
        try {
            w.evaluateJavascript(code) { r -> cb?.invoke(unquote(r)) }
        } catch (e: Exception) {
            cb?.invoke(null)
        }
    }
}
