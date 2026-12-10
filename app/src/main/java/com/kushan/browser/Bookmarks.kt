package com.kushan.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Bm(
    val title: String,
    val url: String,
    val time: Long = 0L,
    /** 空字符串表示「未分类」，也就是根目录下的书签 */
    val folder: String = ""
)

/** 书签 + 历史，纯 JSON 文件，方便导入导出 */
object Bookmarks {

    private const val BM = "bookmarks.json"
    private const val HIS = "history.json"
    private const val FLD = "folders.json"
    const val ROOT = ""

    private fun file(ctx: Context, name: String) = File(ctx.filesDir, name)

    private fun read(ctx: Context, name: String): MutableList<Bm> {
        val out = mutableListOf<Bm>()
        val f = file(ctx, name)
        if (!f.exists()) return out
        try {
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    Bm(
                        o.optString("title"),
                        o.optString("url"),
                        o.optLong("time"),
                        o.optString("folder")
                    )
                )
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun write(ctx: Context, name: String, list: List<Bm>) {
        val arr = JSONArray()
        for (b in list) {
            arr.put(
                JSONObject()
                    .put("title", b.title)
                    .put("url", b.url)
                    .put("time", b.time)
                    .put("folder", b.folder)
            )
        }
        try {
            file(ctx, name).writeText(arr.toString())
        } catch (e: Exception) {
        }
    }

    fun list(ctx: Context): MutableList<Bm> = read(ctx, BM)

    fun history(ctx: Context): MutableList<Bm> = read(ctx, HIS)

    private fun readFolders(ctx: Context): MutableList<String> {
        val out = mutableListOf<String>()
        val f = file(ctx, FLD)
        if (!f.exists()) return out
        try {
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val n = arr.optString(i)
                if (n.isNotBlank()) out.add(n)
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun writeFolders(ctx: Context, list: List<String>) {
        val arr = JSONArray()
        list.distinct().filter { it.isNotBlank() }.forEach { arr.put(it) }
        try {
            file(ctx, FLD).writeText(arr.toString())
        } catch (e: Exception) {
        }
    }

    /** 所有用到的文件夹名：显式创建的空文件夹 + 书签里出现的文件夹 */
    fun folders(ctx: Context): List<String> {
        val all = LinkedHashSet<String>()
        all.addAll(readFolders(ctx))
        list(ctx).forEach { if (it.folder.isNotBlank()) all.add(it.folder) }
        return all.sorted()
    }

    /** 新建一个空文件夹，path 形如 "工作/前端" */
    fun createFolder(ctx: Context, path: String): Boolean {
        val p = path.trim().trim('/')
        if (p.isBlank()) return false
        val folders = readFolders(ctx)
        var changed = false
        // 同时补上父级，便于在列表里逐层进入
        val parts = p.split('/')
        var acc = ""
        for (part in parts) {
            acc = if (acc.isBlank()) part else "$acc/$part"
            if (!folders.contains(acc)) {
                folders.add(acc)
                changed = true
            }
        }
        if (changed) writeFolders(ctx, folders)
        return changed
    }

    fun inFolder(ctx: Context, folder: String): MutableList<Bm> =
        list(ctx).filter { it.folder == folder }.toMutableList()

    fun countIn(ctx: Context, folder: String): Int =
        list(ctx).count { it.folder == folder }

    fun has(ctx: Context, url: String): Boolean =
        list(ctx).any { it.url == url }

    fun find(ctx: Context, url: String): Bm? = list(ctx).firstOrNull { it.url == url }

    fun add(ctx: Context, title: String, url: String, folder: String = ROOT): Boolean {
        if (!Util.isHttp(url)) return false
        val l = list(ctx)
        if (l.any { it.url == url }) return false
        l.add(0, Bm(title.ifBlank { url }, url, System.currentTimeMillis(), folder))
        write(ctx, BM, l)
        return true
    }

    fun remove(ctx: Context, url: String) {
        val l = list(ctx)
        l.removeAll { it.url == url }
        write(ctx, BM, l)
    }

    /** 移动书签到别的文件夹；folder 为空表示移回根目录 */
    fun moveTo(ctx: Context, url: String, folder: String) {
        val l = list(ctx)
        val i = l.indexOfFirst { it.url == url }
        if (i < 0) return
        l[i] = l[i].copy(folder = folder)
        write(ctx, BM, l)
    }

    /** 重命名文件夹：把所有属于 old 的书签改挂到 new，子文件夹一起改名 */
    fun renameFolder(ctx: Context, old: String, new: String) {
        if (old.isBlank() || new.isBlank() || old == new) return
        val l = list(ctx)
        l.replaceAll {
            when {
                it.folder == old -> it.copy(folder = new)
                it.folder.startsWith("$old/") -> it.copy(folder = new + it.folder.removePrefix(old))
                else -> it
            }
        }
        write(ctx, BM, l)
        val f = readFolders(ctx)
        val updated = f.map {
            when {
                it == old -> new
                it.startsWith("$old/") -> new + it.removePrefix(old)
                else -> it
            }
        }
        writeFolders(ctx, updated)
    }

    /** 删除文件夹本身但保留书签：书签退回根目录 */
    fun dissolveFolder(ctx: Context, folder: String) {
        if (folder.isBlank()) return
        val l = list(ctx)
        l.replaceAll { if (it.folder == folder) it.copy(folder = ROOT) else it }
        write(ctx, BM, l)
        writeFolders(ctx, readFolders(ctx).filter { it != folder && !it.startsWith("$folder/") })
    }

    fun deleteFolderWithItems(ctx: Context, folder: String) {
        if (folder.isBlank()) return
        val l = list(ctx)
        l.removeAll { it.folder == folder || it.folder.startsWith("$folder/") }
        write(ctx, BM, l)
        writeFolders(ctx, readFolders(ctx).filter { it != folder && !it.startsWith("$folder/") })
    }

    fun pushHistory(ctx: Context, title: String, url: String) {
        if (!Util.isHttp(url)) return
        if (com.kushan.browser.web.LocalAssets.isLocal(url)) return
        val l = history(ctx)
        l.removeAll { it.url == url }
        l.add(0, Bm(title.ifBlank { url }, url, System.currentTimeMillis(), ""))
        while (l.size > 300) l.removeAt(l.size - 1)
        write(ctx, HIS, l)
    }

    fun removeHistory(ctx: Context, url: String) {
        val l = history(ctx)
        l.removeAll { it.url == url }
        write(ctx, HIS, l)
    }

    fun exportJson(ctx: Context): String {
        val o = JSONObject()
        o.put("app", "kushan")
        o.put("version", 2)
        val b = JSONArray()
        for (x in list(ctx)) {
            b.put(JSONObject().put("title", x.title).put("url", x.url).put("folder", x.folder))
        }
        val h = JSONArray()
        for (x in history(ctx).take(100)) h.put(JSONObject().put("title", x.title).put("url", x.url))
        o.put("bookmarks", b)
        o.put("history", h)
        return o.toString(2)
    }

    /** 支持本项目导出的 JSON，也支持 Chrome/Edge 那种 Bookmarks 文件（保留文件夹层级） */
    fun importJson(ctx: Context, text: String): Int {
        var added = 0
        val current = list(ctx)
        fun put(t: String, u: String, folder: String) {
            if (u.isBlank() || !Util.isHttp(u)) return
            if (current.any { it.url == u }) return
            current.add(Bm(t.ifBlank { u }, u, System.currentTimeMillis(), folder))
            added++
        }
        try {
            val o = JSONObject(text)
            val arr = o.optJSONArray("bookmarks")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val x = arr.optJSONObject(i) ?: continue
                    put(x.optString("title"), x.optString("url"), x.optString("folder"))
                }
            } else {
                walkChrome(o.optJSONObject("roots"), "", ::put)
            }
        } catch (e: Exception) {
            // 也可能是纯链接列表，一行一个
            text.lineSequence().forEach { line ->
                val u = line.trim()
                if (Util.isHttp(u)) put(u, u, ROOT)
            }
        }
        if (added > 0) write(ctx, BM, current)
        return added
    }

    private fun walkChrome(node: JSONObject?, path: String, put: (String, String, String) -> Unit) {
        if (node == null) return
        val keys = node.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            when (val v = node.opt(k)) {
                is JSONObject -> {
                    if (v.optString("type") == "url") {
                        put(v.optString("name"), v.optString("url"), path)
                    } else {
                        val name = v.optString("name")
                        val childPath = when {
                            name.isBlank() -> path
                            path.isBlank() -> name
                            else -> "$path/$name"
                        }
                        walkChrome(v, childPath, put)
                    }
                }
                is JSONArray -> for (i in 0 until v.length()) walkChrome(v.optJSONObject(i), path, put)
            }
        }
    }

    fun clearHistory(ctx: Context) = write(ctx, HIS, emptyList())
}
