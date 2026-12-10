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
    fun selectionAndRemovalKeepRepositoryStateConsistent() {
        val repository = TabRepository()
        val first = repository.create()
        val second = repository.create()
        val third = repository.create()

        assertEquals(true, repository.select(second))
        assertEquals(1, repository.remove(second))
        assertNull(repository.current)
        assertEquals(listOf(first, third), repository.tabs)
        assertEquals(-1, repository.remove(second))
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
