package com.kushan.browser

import com.kushan.browser.tabs.Tab
import com.kushan.browser.ui.tabs.TabOverviewFilter
import org.junit.Assert.assertEquals
import org.junit.Test

class TabOverviewFilterTest {

    @Test
    fun emptyQueryPreservesRepositoryOrder() {
        val tabs = listOf(
            Tab(1, "Gemini", "https://gemini.google.com"),
            Tab(2, "ChatGPT", "https://chatgpt.com"),
            Tab(3, "Kimi", "https://kimi.com")
        )

        val result = TabOverviewFilter.apply(tabs, emptyMap(), "")

        assertEquals(listOf(1, 2, 3), result.map { it.id })
    }

    @Test
    fun queryMatchesTitleUrlAndGroupCaseInsensitively() {
        val tabs = listOf(
            Tab(1, "Gemini Advanced", "https://gemini.google.com"),
            Tab(2, "OpenAI", "https://chatgpt.com"),
            Tab(3, "Kimi", "https://kimi.com")
        )
        val groups = mapOf(2 to "AI work", 3 to "Reading")

        assertEquals(listOf(1), TabOverviewFilter.apply(tabs, groups, "GEMINI").map { it.id })
        assertEquals(listOf(2), TabOverviewFilter.apply(tabs, groups, "CHATGPT").map { it.id })
        assertEquals(listOf(2), TabOverviewFilter.apply(tabs, groups, "ai work").map { it.id })
        assertEquals(listOf(3), TabOverviewFilter.apply(tabs, groups, "reading").map { it.id })
    }

    @Test
    fun unmatchedQueryReturnsNoTabs() {
        val tabs = listOf(Tab(1, "Gemini", "https://gemini.google.com"))

        assertEquals(emptyList<Int>(), TabOverviewFilter.apply(tabs, emptyMap(), "missing").map { it.id })
    }
}
