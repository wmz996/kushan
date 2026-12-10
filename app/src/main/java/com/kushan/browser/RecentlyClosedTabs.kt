package com.kushan.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ClosedTab(val title: String, val url: String, val closedAt: Long)

object RecentlyClosedTabs {
    private const val KEY = "recently_closed_tabs"

    private fun read(context: Context): MutableList<ClosedTab> {
        return try {
            val arr = JSONArray(context.getSharedPreferences("kushan", Context.MODE_PRIVATE).getString(KEY, "[]"))
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val url = o.optString("url")
                if (!Util.isHttp(url)) null else ClosedTab(
                    o.optString("title", url), url, o.optLong("closedAt")
                )
            }.toMutableList()
        } catch (_: Exception) { mutableListOf() }
    }

    fun list(context: Context): List<ClosedTab> = read(context)

    fun add(context: Context, title: String, url: String) {
        if (!Util.isHttp(url)) return
        val list = read(context)
        list.removeAll { it.url == url }
        list.add(0, ClosedTab(title.ifBlank { url }, url, System.currentTimeMillis()))
        val arr = JSONArray()
        list.take(20).forEach { item ->
            arr.put(JSONObject().put("title", item.title).put("url", item.url).put("closedAt", item.closedAt))
        }
        context.getSharedPreferences("kushan", Context.MODE_PRIVATE).edit()
            .putString(KEY, arr.toString()).apply()
    }

    fun remove(context: Context, url: String) {
        val arr = JSONArray()
        read(context).filterNot { it.url == url }.forEach { item ->
            arr.put(JSONObject().put("title", item.title).put("url", item.url).put("closedAt", item.closedAt))
        }
        context.getSharedPreferences("kushan", Context.MODE_PRIVATE).edit()
            .putString(KEY, arr.toString()).apply()
    }
}
