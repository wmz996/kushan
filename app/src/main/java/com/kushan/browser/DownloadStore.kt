package com.kushan.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class DownloadRecord(
    val name: String,
    val where: String,
    val uri: String = "",
    val time: Long = 0L,
    val size: Long = -1L
)

/** 下载记录：只是给「下载内容」列表用，文件本身由系统/SAF 管 */
object DownloadStore {

    private const val FILE = "downloads.json"
    private const val LIMIT = 200

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    fun list(ctx: Context): MutableList<DownloadRecord> {
        val out = mutableListOf<DownloadRecord>()
        val f = file(ctx)
        if (!f.exists()) return out
        try {
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    DownloadRecord(
                        o.optString("name"),
                        o.optString("where"),
                        o.optString("uri"),
                        o.optLong("time"),
                        o.optLong("size", -1L)
                    )
                )
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun add(ctx: Context, r: DownloadRecord) {
        val l = list(ctx)
        l.add(0, r)
        while (l.size > LIMIT) l.removeAt(l.size - 1)
        save(ctx, l)
    }

    fun remove(ctx: Context, name: String, time: Long) {
        val l = list(ctx)
        l.removeAll { it.name == name && it.time == time }
        save(ctx, l)
    }

    fun clear(ctx: Context) = save(ctx, emptyList())

    private fun save(ctx: Context, l: List<DownloadRecord>) {
        val arr = JSONArray()
        for (x in l) {
            arr.put(
                JSONObject()
                    .put("name", x.name)
                    .put("where", x.where)
                    .put("uri", x.uri)
                    .put("time", x.time)
                    .put("size", x.size)
            )
        }
        try {
            file(ctx).writeText(arr.toString())
        } catch (e: Exception) {
        }
    }
}
