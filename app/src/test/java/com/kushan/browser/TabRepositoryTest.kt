package com.kushan.browser

import com.kushan.browser.tabs.Tab
import com.kushan.browser.tabs.TabRepository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
    fun clearRemovesAllTabMetadataAndSelection() {
        val repository = TabRepository()
        val tab = repository.create()
        repository.select(tab)

        repository.clear()

        assertEquals(0, repository.tabs.size)
        assertNull(repository.current)
    }
}
