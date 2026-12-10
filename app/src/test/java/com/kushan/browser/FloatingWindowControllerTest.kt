package com.kushan.browser

import com.kushan.browser.workspace.FloatingWindowController
import com.kushan.browser.workspace.WindowViewport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingWindowControllerTest {
    private val viewport = WindowViewport(1080, 1920)

    @Test
    fun createsIndependentWindowsForDifferentTabs() {
        val controller = FloatingWindowController()
        val first = controller.create(1, viewport)
        val second = controller.create(2, viewport)

        assertTrue(first != null)
        assertTrue(second != null)
        assertEquals(2, controller.all.size)
        assertNull(controller.create(1, viewport))
    }

    @Test
    fun rejectsInvalidTabAndTooSmallViewport() {
        val controller = FloatingWindowController()
        assertNull(controller.create(-1, viewport))
        assertNull(controller.create(1, WindowViewport(100, 100)))
        assertTrue(controller.all.isEmpty())
    }

    @Test
    fun moveAndResizeStayInsideContentViewport() {
        val controller = FloatingWindowController()
        val window = controller.create(1, viewport)!!

        assertTrue(controller.move(window.id, 5000, -500, viewport))
        val moved = controller.all.single()
        assertEquals(viewport.width - moved.width, moved.x)
        assertEquals(0, moved.y)

        assertTrue(controller.resize(window.id, 50, 9000, viewport))
        val resized = controller.all.single()
        assertEquals(240, resized.width)
        assertEquals(viewport.height, resized.height)
        assertEquals(moved.x, resized.x)
        assertEquals(moved.y, resized.y)
    }

    @Test
    fun bringToFrontChangesZOrderWithoutChangingIdentity() {
        val controller = FloatingWindowController()
        val first = controller.create(1, viewport)!!
        val second = controller.create(2, viewport)!!

        assertTrue(controller.bringToFront(first.id))

        assertEquals(listOf(second.id, first.id), controller.all.map { it.id })
    }

    @Test
    fun minimizeRestoreAndCloseAreExplicitStateTransitions() {
        val controller = FloatingWindowController()
        val window = controller.create(1, viewport)!!

        assertTrue(controller.minimize(window.id))
        assertTrue(controller.all.single().minimized)
        assertTrue(controller.restore(window.id))
        assertFalse(controller.all.single().minimized)
        assertTrue(controller.close(window.id))
        assertTrue(controller.all.isEmpty())
        assertFalse(controller.close(window.id))
    }

    @Test
    fun removingTabRemovesItsFloatingWindowOnly() {
        val controller = FloatingWindowController()
        val first = controller.create(1, viewport)!!
        val second = controller.create(2, viewport)!!

        controller.removeTab(1)

        assertEquals(listOf(second.id), controller.all.map { it.id })
        assertFalse(controller.bringToFront(first.id))
    }
}
