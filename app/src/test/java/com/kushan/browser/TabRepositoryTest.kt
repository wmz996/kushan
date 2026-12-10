package com.kushan.browser

import com.kushan.browser.tabs.Tab
import com.kushan.browser.tabs.TabRepository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TabRepositoryTest {

    @Test
    fun createsTabsInOrderAndSelectsOnlyKnownTabs() {
        val repository = TabRepository()
        val first = repository.create()
        val second = repository.create()

        assertEquals(listOf(first, second), repository.tabs)
        assertFalse(repository.select(Tab(999)))
        assertNull(repository.current)
        assertSame(second, repository.tabs[1])
    }

    @Test
    fun selectingEquivalentTabIdKeepsRepositoryOwnedInstance() {
        val repository = TabRepository()
        val tab = repository.create()
        val externalCopy = Tab(tab.id, "external", "https://example.com")

        assertEquals(true, repository.select(externalCopy))
        assertSame(tab, repository.current)
    }

    @Test
    fun returnedTabListCannotChangeRepositoryOrdering() {
        val repository = TabRepository()
        val first = repository.create()
        val second = repository.create()
        val snapshot = repository.tabs.toMutableList()

        snapshot.removeAt(0)

        assertEquals(listOf(first, second), repository.tabs)
    }

    @Test
    fun selectionAndRemovalKeepRepositoryStateConsistent() {
        val repository = TabRepository()
        val first = repository.create()
        val second = repository.create()
        val third = repository.create()

        assertEquals(true, repository.select(second))
        assertEquals(1, repository.remove(Tab(second.id)))
        assertNull(repository.current)
        assertEquals(listOf(first, third), repository.tabs)
        assertEquals(-1, repository.remove(second))
    }

    @Test
    fun restoreUrlsFiltersInvalidEntriesAndHonorsLimit() {
        val repository = TabRepository()
        val serialized = """["https://one.example","javascript:alert(1)","http://two.example","file:///etc/passwd"]"""

        assertEquals(
            listOf("https://one.example", "http://two.example"),
            repository.restoreUrls(serialized)
        )
        assertEquals(listOf("https://one.example"), repository.restoreUrls(serialized, 1))
        assertEquals(emptyList<String>(), repository.restoreUrls(serialized, 0))
    }

    @Test
    fun malformedSessionRestoresAsEmpty() {
        val repository = TabRepository()
        assertEquals(emptyList<String>(), repository.restoreUrls("not-json"))
    }

    @Test
    fun versionFourSessionPreservesStableIdsTitlesAndCurrentTab() {
        val repository = TabRepository()
        repository.create(4).apply {
            title = "ChatGPT"
            url = "https://chatgpt.com"
            isPinned = true
        }
        val second = repository.create(9).apply {
            title = "Gemini"
            url = "https://gemini.google.com"
        }
        repository.select(second)

        val restored = TabRepository().parseSession(repository.serializeSession())

        assertEquals(listOf(4, 9), restored.tabs.map { it.id })
        assertEquals(listOf("ChatGPT", "Gemini"), restored.tabs.map { it.title })
        assertEquals(listOf(true, false), restored.tabs.map { it.isPinned })
        assertEquals(9, restored.currentTabId)
        assertEquals(
            listOf("https://chatgpt.com", "https://gemini.google.com"),
            restored.tabs.map { it.url }
        )
    }

    @Test
    fun sessionRestoreKeepsUpToThirtyTwoTabMetadataEntriesByDefault() {
        val entries = (0 until 40).joinToString(",") { index ->
            """{"id":$index,"title":"Tab $index","url":"https://example.com/$index"}"""
        }
        val session = """{"version":4,"currentTabId":39,"tabs":[$entries]}"""

        val restored = TabRepository().parseSession(session)

        assertEquals(TabRepository.DEFAULT_RESTORE_LIMIT, restored.tabs.size)
        assertEquals(32, restored.tabs.last().id)
        // The saved current tab is outside the restored cap, so the first restored tab is selected.
        assertEquals(0, restored.currentTabId)
    }

    @Test
    fun sessionRestoreHonorsAnExplicitSmallerLimit() {
        val entries = (0 until 5).joinToString(",") { index ->
            """{"id":$index,"title":"Tab $index","url":"https://example.com/$index"}"""
        }
        val session = """{"version":4,"currentTabId":4,"tabs":[$entries]}"""

        val restored = TabRepository().parseSession(session, limit = 2)

        assertEquals(listOf(0, 1), restored.tabs.map { it.id })
        assertEquals(0, restored.currentTabId)
    }

    @Test
    fun legacyUrlArrayMigratesToVersionTwoEntries() {
        val snapshot = TabRepository().parseSession(
            """["https://one.example","javascript:alert(1)","https://two.example"]"""
        )

        assertEquals(listOf(0, 1), snapshot.tabs.map { it.id })
        assertEquals(
            listOf("https://one.example", "https://two.example"),
            snapshot.tabs.map { it.url }
        )
        assertEquals(0, snapshot.currentTabId)
    }


    @Test
    fun versionFourSessionPersistsReleasedWebViewFlag() {
        val repository = TabRepository()
        val released = repository.create(3).apply {
            title = "Gemini"
            url = "https://gemini.google.com"
            isDiscarded = true
        }
        val live = repository.create(8).apply {
            title = "ChatGPT"
            url = "https://chatgpt.com"
        }
        repository.select(live)

        val restored = TabRepository().parseSession(repository.serializeSession())

        assertEquals(listOf(3, 8), restored.tabs.map { it.id })
        assertEquals(listOf(true, false), restored.tabs.map { it.isDiscarded })
        assertEquals(8, restored.currentTabId)
        assertEquals("Gemini", restored.tabs.first().title)
    }

    @Test
    fun versionTwoSessionDefaultsReleasedFlagToFalse() {
        val session = """{"version":2,"currentTabId":4,"tabs":[
            {"id":4,"title":"old","url":"https://old.example"}
        ]}"""

        val restored = TabRepository().parseSession(session)

        assertEquals(listOf(4), restored.tabs.map { it.id })
        assertEquals(false, restored.tabs.single().isDiscarded)
    }

    @Test
    fun versionTwoSessionRejectsDuplicateIdsAndUnsafeUrls() {
        val session = """{
            "version":2,
            "currentTabId":7,
            "tabs":[
                {"id":7,"title":"valid","url":"https://valid.example"},
                {"id":7,"title":"duplicate","url":"https://duplicate.example"},
                {"id":8,"title":"unsafe","url":"file:///etc/passwd"}
            ]
        }"""

        val snapshot = TabRepository().parseSession(session)

        assertEquals(listOf(7), snapshot.tabs.map { it.id })
        assertEquals(7, snapshot.currentTabId)
    }

    @Test
    fun versionThreeSessionDefaultsPinnedFlagToFalseAndKeepsReleasedFlag() {
        val session = """{"version":3,"currentTabId":4,"tabs":[
            {"id":4,"title":"released","url":"https://old.example","discarded":true}
        ]}"""

        val restored = TabRepository().parseSession(session)

        assertEquals(true, restored.tabs.single().isDiscarded)
        assertEquals(false, restored.tabs.single().isPinned)
    }

    @Test
    fun pinningMovesTabsToTheFrontAndUnpinningPreservesSectionOrder() {
        val repository = TabRepository()
        val first = repository.create().apply { url = "https://one.example" }
        val second = repository.create().apply { url = "https://two.example" }
        val third = repository.create().apply { url = "https://three.example" }
        val fourth = repository.create().apply { url = "https://four.example" }

        assertTrue(repository.setPinned(second.id, true))
        assertTrue(repository.setPinned(fourth.id, true))
        assertEquals(listOf(second, fourth, first, third), repository.tabs)

        assertTrue(repository.setPinned(second.id, false))
        assertEquals(listOf(fourth, second, first, third), repository.tabs)
        assertEquals(false, second.isPinned)
        assertEquals(true, fourth.isPinned)
    }

    @Test
    fun pinningUnknownTabReturnsFalse() {
        assertFalse(TabRepository().setPinned(404, true))
    }

    @Test
    fun swappingTabsChangesOrderButCannotCrossPinnedBoundary() {
        val repository = TabRepository()
        val first = repository.create()
        val second = repository.create()
        val third = repository.create()

        assertTrue(repository.setPinned(second.id, true))
        assertEquals(listOf(second, first, third), repository.tabs)
        assertTrue(repository.swapTabs(first.id, third.id))
        assertEquals(listOf(second, third, first), repository.tabs)
        assertFalse(repository.swapTabs(second.id, third.id))
        assertEquals(listOf(second, third, first), repository.tabs)
    }

    @Test
    fun swappingUnknownOrIdenticalTabsIsRejected() {
        val repository = TabRepository()
        val first = repository.create()
        val second = repository.create()

        assertFalse(repository.swapTabs(first.id, 404))
        assertFalse(repository.swapTabs(first.id, first.id))
        assertEquals(listOf(first, second), repository.tabs)
    }

    @Test
    fun clearRemovesAllTabMetadataAndSelection() {
        val repository = TabRepository()
        val tab = repository.create()
        repository.select(tab)

        repository.clear()

        assertEquals(0, repository.tabs.size)
        assertNull(repository.current)
    }
}
