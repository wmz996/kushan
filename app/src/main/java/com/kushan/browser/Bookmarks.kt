package com.kushan.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Bm(val title: String, val url: String, val time: Long = 0L)

/** 书签 + 历史，纯 JSON 文件，方便导入导出 */
object Bookmarks {

    private const val BM = "bookmarks.json"
    private const val HIS = "history.json"

    private fun file(ctx: Context, name: String) = File(ctx.filesDir, name)

    private fun read(ctx: Context, name: String): MutableList<Bm> {
        val out = mutableListOf<Bm>()
        val f = file(ctx, name)
        if (!f.exists()) return out
        try {
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(Bm(o.optString("title"), o.optString("url"), o.optLong("time")))
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun write(ctx: Context, name: String, list: List<Bm>) {
        val arr = JSONArray()
        for (b in list) {
            arr.put(JSONObject().put("title", b.title).put("url", b.url).put("time", b.time))
        }
        try {
            file(ctx, name).writeText(arr.toString())
        } catch (e: Exception) {
        }
    }

    fun list(ctx: Context): MutableList<Bm> = read(ctx, BM)

    fun history(ctx: Context): MutableList<Bm> = read(ctx, HIS)

    fun has(ctx: Context, url: String): Boolean =
        list(ctx).any { it.url == url }

    fun add(ctx: Context, title: String, url: String): Boolean {
        if (!Util.isHttp(url)) return false
        val l = list(ctx)
        if (l.any { it.url == url }) return false
        l.add(0, Bm(title.ifBlank { url }, url, System.currentTimeMillis()))
        write(ctx, BM, l)
        return true
    }

    fun remove(ctx: Context, url: String) {
        val l = list(ctx)
        l.removeAll { it.url == url }
        write(ctx, BM, l)
        BookmarkFolders.assign(ctx, url, "")
    }

    fun pushHistory(ctx: Context, title: String, url: String) {
        if (!Util.isHttp(url)) return
        if (com.kushan.browser.web.LocalAssets.isLocal(url)) return
        val l = history(ctx)
        l.removeAll { it.url == url }
        l.add(0, Bm(title.ifBlank { url }, url, System.currentTimeMillis()))
        while (l.size > 300) l.removeAt(l.size - 1)
        write(ctx, HIS, l)
    }

    fun exportJson(ctx: Context): String {
        val o = JSONObject()
        o.put("app", "kushan")
        o.put("version", 1)
        val b = JSONArray()
        for (x in list(ctx)) b.put(JSONObject().put("title", x.title).put("url", x.url))
        val h = JSONArray()
        for (x in history(ctx).take(100)) h.put(JSONObject().put("title", x.title).put("url", x.url))
        o.put("bookmarks", b)
        o.put("history", h)
        return o.toString(2)
    }

    /** 支持本项目导出的 JSON，也支持 Chrome/Edge 那种 Bookmarks 文件 */
    fun importJson(ctx: Context, text: String): Int {
        var added = 0
        val current = list(ctx)
        fun put(t: String, u: String) {
            if (u.isBlank() || !Util.isHttp(u)) return
            if (current.any { it.url == u }) return
            current.add(Bm(t.ifBlank { u }, u, System.currentTimeMillis()))
            added++
        }
        try {
            val o = JSONObject(text)
            val arr = o.optJSONArray("bookmarks")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val x = arr.optJSONObject(i) ?: continue
                    put(x.optString("title"), x.optString("url"))
                }
            } else {
                walkChrome(o.optJSONObject("roots"), ::put)
            }
        } catch (e: Exception) {
            // 也可能是纯链接列表，一行一个
            text.lineSequence().forEach { line ->
                val u = line.trim()
                if (Util.isHttp(u)) put(u, u)
            }
        }
        if (added > 0) write(ctx, BM, current)
        return added
    }

    private fun walkChrome(node: JSONObject?, put: (String, String) -> Unit) {
        if (node == null) return
        val keys = node.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            when (val v = node.opt(k)) {
                is JSONObject -> {
                    if (v.optString("type") == "url") put(v.optString("name"), v.optString("url"))
                    else walkChrome(v, put)
                }
                is JSONArray -> for (i in 0 until v.length()) walkChrome(v.optJSONObject(i), put)
            }
        }
    }

    fun clearHistory(ctx: Context) = write(ctx, HIS, emptyList())
}
