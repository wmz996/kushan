package com.kushan.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceStateTest {

    private var seq = 0
    private fun state() = WorkspaceState { "t${++seq}" }

    @Test
    fun startsWithTwoPanes() {
        val s = state()
        assertEquals(2, s.size())
        assertEquals(LayoutMode.TWO, s.layout)
        assertNotEquals(s.pane(0)!!.tabId, s.pane(1)!!.tabId)
    }

    @Test
    fun growsToFourPanes() {
        val s = state()
        val dropped = s.setLayout(LayoutMode.FOUR)
        assertTrue(dropped.isEmpty())
        assertEquals(4, s.size())
        assertEquals(4, s.tabIds().toSet().size)
    }

    @Test
    fun shrinkingReturnsDroppedTabs() {
        val s = state()
        s.setLayout(LayoutMode.FOUR)
        val dropped = s.setLayout(LayoutMode.ONE)
        assertEquals(3, dropped.size)
        assertEquals(1, s.size())
    }

    @Test
    fun assignSwapsExistingBinding() {
        val s = state()
        val first = s.pane(0)!!.tabId
        val second = s.pane(1)!!.tabId
        s.assign(0, second)
        assertEquals(second, s.pane(0)!!.tabId)
        assertEquals(first, s.pane(1)!!.tabId)
    }

    @Test
    fun focusIsClamped() {
        val s = state()
        s.focus(5)
        assertEquals(0, s.focusedIndex)
        s.focus(1)
        assertEquals(1, s.focusedIndex)
        s.setLayout(LayoutMode.ONE)
        assertEquals(0, s.focusedIndex)
    }

    @Test
    fun growsToSixPanes() {
        val s = state()
        val dropped = s.setLayout(LayoutMode.SIX)
        assertTrue(dropped.isEmpty())
        assertEquals(6, s.size())
        assertEquals(6, s.tabIds().toSet().size)
    }

    @Test
    fun showFocusesVisibleTabInsteadOfMoving() {
        val s = state()
        val first = s.pane(0)!!.tabId
        s.focus(1)
        val moved = s.show(first)
        assertEquals(false, moved)
        assertEquals(0, s.focusedIndex)
        assertEquals(first, s.pane(0)!!.tabId)
    }

    @Test
    fun showBringsHiddenTabIntoFocusedPane() {
        val s = state()
        s.focus(1)
        val moved = s.show("late-tab")
        assertEquals(true, moved)
        assertEquals("late-tab", s.pane(1)!!.tabId)
        assertEquals(1, s.focusedIndex)
    }

    @Test
    fun unloadSwapsReplacementIntoPane() {
        val s = state()
        val old = s.pane(0)!!.tabId
        val returned = s.unload(old, "other-tab")
        assertEquals(old, returned)
        assertEquals("other-tab", s.pane(0)!!.tabId)
    }

    @Test
    fun statusFollowsTab() {
        val s = state()
        val tab = s.pane(0)!!.tabId
        s.setStatus(tab, com.kushan.core.model.PaneStatus.WAITING)
        assertEquals(com.kushan.core.model.PaneStatus.WAITING, s.pane(0)!!.status)
    }
}
