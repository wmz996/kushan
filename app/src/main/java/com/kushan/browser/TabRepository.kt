package com.kushan.browser

import android.webkit.WebView
import org.json.JSONArray

/**
 * Owns tab ordering, selection and URL-only session persistence.
 *
 * Transitional note: Tab still holds its WebView in this first extraction.
 * The next lifecycle step moves WebView instances behind WebViewHost so this
 * repository becomes metadata-only without changing the UI contract again.
 */
class Tab(val id: Int, val web: WebView) {
    var title: String = ""
    var url: String = ""
}

class TabRepository {
    private val mutableTabs = mutableListOf<Tab>()
    private var nextId = 0

    val tabs: List<Tab>
        get() = mutableTabs

    var current: Tab? = null
        private set

    fun create(webView: WebView): Tab {
        val tab = Tab(nextId++, webView)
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
