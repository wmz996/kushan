package com.kushan.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class DownloadRecord(
    val id: String,
    val name: String,
    val url: String,
    val location: String,
    val time: Long,
    val success: Boolean
)

object DownloadsStore {
    private const val FILE = "downloads.json"

    private fun file(context: Context) = File(context.filesDir, FILE)

    @Synchronized
    fun list(context: Context): List<DownloadRecord> {
        val f = file(context)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull { index ->
                val o = arr.optJSONObject(index) ?: return@mapNotNull null
                DownloadRecord(
                    o.optString("id"), o.optString("name"), o.optString("url"),
                    o.optString("location"), o.optLong("time"), o.optBoolean("success")
                )
            }.sortedByDescending { it.time }
        } catch (_: Exception) { emptyList() }
    }

    @Synchronized
    fun add(context: Context, name: String, url: String, saved: Downloader.Saved?) {
        val records = list(context).toMutableList()
        records.add(0, DownloadRecord(
            UUID.randomUUID().toString(), name, url, saved?.where ?: "下载失败",
            System.currentTimeMillis(), saved != null
        ))
        val arr = JSONArray()
        records.take(300).forEach { r ->
            arr.put(JSONObject().put("id", r.id).put("name", r.name).put("url", r.url)
                .put("location", r.location).put("time", r.time).put("success", r.success))
        }
        file(context).writeText(arr.toString())
    }

    @Synchronized
    fun remove(context: Context, id: String) {
        val arr = JSONArray()
        list(context).filterNot { it.id == id }.forEach { r ->
            arr.put(JSONObject().put("id", r.id).put("name", r.name).put("url", r.url)
                .put("location", r.location).put("time", r.time).put("success", r.success))
        }
        file(context).writeText(arr.toString())
    }

    @Synchronized
    fun clear(context: Context) {
        file(context).delete()
    }
}
