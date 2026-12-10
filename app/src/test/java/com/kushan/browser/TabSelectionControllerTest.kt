package com.kushan.browser

import com.kushan.browser.tabs.Tab
import com.kushan.browser.tabs.TabSelectionController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabSelectionControllerTest {

    @Test
    fun selectionCannotStartUntilSelectionModeIsActive() {
        val selection = TabSelectionController()

        assertFalse(selection.toggle(1, setOf(1, 2)))
        assertTrue(selection.selectedTabIds.isEmpty())
    }

    @Test
    fun togglingKnownTabsAddsAndRemovesTheirIds() {
        val selection = TabSelectionController()
        selection.activate()

        assertTrue(selection.toggle(2, setOf(1, 2, 3)))
        assertEquals(setOf(2), selection.selectedTabIds)
        assertTrue(selection.toggle(2, setOf(1, 2, 3)))
        assertTrue(selection.selectedTabIds.isEmpty())
    }

    @Test
    fun unknownTabsCannotBeSelected() {
        val selection = TabSelectionController()
        selection.activate()

        assertFalse(selection.toggle(99, setOf(1, 2, 3)))
        assertTrue(selection.selectedTabIds.isEmpty())
    }

    @Test
    fun closedTabsAreRemovedAndSelectedTabsFollowRepositoryOrder() {
        val selection = TabSelectionController()
        selection.activate()
        selection.toggle(3, setOf(1, 2, 3))
        selection.toggle(1, setOf(1, 2, 3))
        val tabs = listOf(
            Tab(1, url = "https://one.example"),
            Tab(2, url = "https://two.example"),
            Tab(3, url = "https://three.example")
        )

        assertEquals(listOf(1, 3), selection.selectedTabs(tabs).map { it.id })
        selection.removeTab(1)
        assertEquals(listOf(3), selection.selectedTabs(tabs).map { it.id })
    }

    @Test
    fun deactivatingClearsSelectionAndPreventsFurtherChanges() {
        val selection = TabSelectionController()
        selection.activate()
        selection.toggle(1, setOf(1))
        selection.deactivate()

        assertFalse(selection.isActive)
        assertTrue(selection.selectedTabIds.isEmpty())
        assertFalse(selection.toggle(1, setOf(1)))
    }
}
