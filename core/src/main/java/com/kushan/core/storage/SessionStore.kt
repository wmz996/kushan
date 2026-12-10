package com.kushan.core.storage

import com.kushan.core.model.Tab
import org.json.JSONArray
import org.json.JSONObject

/**
 * 冷启动恢复：标签、窗格布局、每个窗格绑定的标签。
 * 只存必要字段，大小可控，放 SharedPreferences 足够。
 */
object SessionStore {
    private const val KEY = "session_snapshot_v1"

    data class Snapshot(
        val tabs: List<Tab>,
        val layoutPanes: Int,
        val paneTabIds: List<String>,
        val focusedPane: Int
    )

    fun save(snapshot: Snapshot) {
        val tabs = JSONArray()
        snapshot.tabs.forEach { tab ->
            tabs.put(
                JSONObject()
                    .put("id", tab.id)
                    .put("url", tab.url)
                    .put("title", tab.title)
                    .put("createdAt", tab.createdAt)
            )
        }
        val root = JSONObject()
            .put("tabs", tabs)
            .put("layout", snapshot.layoutPanes)
            .put("panes", JSONArray(snapshot.paneTabIds))
            .put("focused", snapshot.focusedPane)
        Prefs.putRaw(KEY, root.toString())
    }

    fun load(): Snapshot? {
        val raw = Prefs.getRaw(KEY) ?: return null
        return try {
            val root = JSONObject(raw)
            val tabsJson = root.optJSONArray("tabs") ?: JSONArray()
            val tabs = ArrayList<Tab>(tabsJson.length())
            for (i in 0 until tabsJson.length()) {
                val o = tabsJson.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                tabs.add(
                    Tab(
                        id = id,
                        url = o.optString("url"),
                        title = o.optString("title"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
            if (tabs.isEmpty()) return null
            val panesJson = root.optJSONArray("panes") ?: JSONArray()
            val panes = ArrayList<String>(panesJson.length())
            for (i in 0 until panesJson.length()) {
                val id = panesJson.optString(i)
                if (tabs.any { it.id == id }) panes.add(id)
            }
            Snapshot(
                tabs = tabs,
                layoutPanes = root.optInt("layout", 2).coerceIn(1, 4),
                paneTabIds = panes,
                focusedPane = root.optInt("focused", 0)
            )
        } catch (e: Exception) {
            null
        }
    }

    fun clear() {
        Prefs.putRaw(KEY, null)
    }
}
