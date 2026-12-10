package com.kushan.browser.tabs

import com.kushan.browser.Util
import org.json.JSONArray

/** Owns tab metadata, ordering, selection and URL-only session persistence. */
data class Tab(
    val id: Int,
    var title: String = "",
    var url: String = ""
)

class TabRepository {
    private val mutableTabs = mutableListOf<Tab>()
    private var nextId = 0

    val tabs: List<Tab>
        get() = mutableTabs

    var current: Tab? = null
        private set

    fun create(): Tab {
        val tab = Tab(nextId++)
        mutableTabs.add(tab)
        return tab
    }

    fun select(tab: Tab): Boolean {
        if (!mutableTabs.contains(tab)) return false
        current = tab
        return true
    }

    /** Removes a tab and returns its former index, or -1 if it was not present. */
    fun remove(tab: Tab): Int {
        val index = mutableTabs.indexOf(tab)
        if (index < 0) return -1
        mutableTabs.removeAt(index)
        if (current === tab) current = null
        return index
    }

    fun serializeUrls(): String {
        val result = JSONArray()
        mutableTabs.forEach { tab ->
            if (Util.isHttp(tab.url)) result.put(tab.url)
        }
        return result.toString()
    }

    fun restoreUrls(serialized: String, limit: Int = 8): List<String> {
        val result = mutableListOf<String>()
        try {
            val array = JSONArray(serialized)
            for (index in 0 until array.length()) {
                val url = array.optString(index)
                if (Util.isHttp(url)) result.add(url)
                if (result.size >= limit) break
            }
        } catch (_: Exception) {
            // A malformed old session is treated as an empty session.
        }
        return result
    }

    fun clear() {
        mutableTabs.clear()
        current = null
    }
}
