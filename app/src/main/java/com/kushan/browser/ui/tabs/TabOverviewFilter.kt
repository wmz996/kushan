package com.kushan.browser.ui.tabs

import com.kushan.browser.tabs.Tab
import java.util.Locale

/** Stateless tab filtering; it never changes repository order or workspace state. */
object TabOverviewFilter {
    fun apply(
        tabs: List<Tab>,
        groupNamesByTabId: Map<Int, String>,
        query: String
    ): List<Tab> {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) return tabs

        return tabs.filter { tab ->
            tab.title.contains(needle, ignoreCase = true) ||
                tab.url.contains(needle, ignoreCase = true) ||
                groupNamesByTabId[tab.id].orEmpty().contains(needle, ignoreCase = true)
        }
    }
}
