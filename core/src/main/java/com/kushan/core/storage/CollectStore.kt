package com.kushan.core.storage

import android.content.Context
import com.kushan.core.model.CollectedReply
import com.kushan.core.util.Ids
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 收集箱：把各窗格收回来的回复落盘，供导出 / 复制 / 后续接分析工具。
 * 用文件而不是 SharedPreferences，回复长度不可控。
 */
object CollectStore {
    private const val FILE = "collect-box.json"
    private const val MAX_ITEMS = 200
    private lateinit var dir: File
    private val items = mutableListOf<CollectedReply>()
    private var loaded = false

    fun init(context: Context) {
        dir = File(context.applicationContext.filesDir, "collect")
        if (!dir.exists()) dir.mkdirs()
        load()
    }

    @Synchronized
    private fun load() {
        if (loaded) return
        loaded = true
        val file = File(dir, FILE)
        if (!file.exists()) return
        try {
            val array = JSONArray(file.readText())
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                items.add(
                    CollectedReply(
                        id = o.optString("id", Ids.next("reply")),
                        site = o.optString("site"),
                        title = o.optString("title"),
                        url = o.optString("url"),
                        text = o.optString("text"),
                        createdAt = o.optLong("createdAt", 0L),
                        approximate = o.optBoolean("approximate", false)
                    )
                )
            }
        } catch (e: Exception) {
            // 文件损坏就当作空箱子，不阻塞启动
        }
    }

    @Synchronized
    private fun persist() {
        if (!::dir.isInitialized) return
        try {
            val array = JSONArray()
            items.forEach { item ->
                array.put(
                    JSONObject()
                        .put("id", item.id)
                        .put("site", item.site)
                        .put("title", item.title)
                        .put("url", item.url)
                        .put("text", item.text)
                        .put("createdAt", item.createdAt)
                        .put("approximate", item.approximate)
                )
            }
            File(dir, FILE).writeText(array.toString())
        } catch (e: Exception) {
            // 写失败不致命，内存里还有
        }
    }

    @Synchronized
    fun add(site: String, title: String, url: String, text: String, approximate: Boolean = false): CollectedReply {
        val item = CollectedReply(
            id = Ids.next("reply"),
            site = site,
            title = title,
            url = url,
            text = text.trim(),
            createdAt = System.currentTimeMillis(),
            approximate = approximate
        )
        items.add(0, item)
        while (items.size > MAX_ITEMS) items.removeAt(items.size - 1)
        persist()
        return item
    }

    @Synchronized
    fun all(): List<CollectedReply> = items.toList()

    @Synchronized
    fun count(): Int = items.size

    @Synchronized
    fun remove(id: String) {
        items.removeAll { it.id == id }
        persist()
    }

    @Synchronized
    fun clear() {
        items.clear()
        persist()
    }

    /** 导出为 Markdown，最新的在前。 */
    @Synchronized
    fun toMarkdown(): String {
        if (items.isEmpty()) return ""
        return buildString {
            append("# 枯山 · 回传收集箱\n\n")
            items.forEachIndexed { index, item ->
                append(item.toMarkdown(index + 1)).append('\n')
            }
        }
    }
}
