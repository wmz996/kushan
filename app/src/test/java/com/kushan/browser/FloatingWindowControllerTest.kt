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
    @Test
    fun serializedWindowsRestoreOnlyForExistingUniqueTabs() {
        val original = FloatingWindowController()
        val first = original.create(1, viewport)!!
        val second = original.create(2, viewport)!!
        original.move(first.id, 140, 220, viewport)
        original.minimize(second.id)

        val restored = FloatingWindowController()
        restored.restore(original.serialize(), setOf(1, 2, 3))

        assertEquals(listOf(1, 2), restored.all.map { it.tabId })
        assertEquals(140, restored.findByTab(1)?.x)
        assertTrue(restored.findByTab(2)?.minimized == true)

        val filtered = FloatingWindowController()
        filtered.restore(original.serialize(), setOf(1))
        assertEquals(listOf(1), filtered.all.map { it.tabId })
    }

    @Test
    fun restoreMalformedWindowStateStartsEmpty() {
        val controller = FloatingWindowController()
        controller.create(1, viewport)

        controller.restore("not-json", setOf(1))

        assertTrue(controller.all.isEmpty())
        assertEquals(1L, controller.create(2, viewport)?.id)
    }

    @Test
    fun minimumWindowSizeScalesWithDisplayDensity() {
        val controller = FloatingWindowController()
        val highDensityViewport = WindowViewport(1200, 2400, density = 3f)

        val window = controller.create(9, highDensityViewport)!!

        assertTrue(window.width >= 720)
        assertTrue(window.height >= 540)
        controller.resize(window.id, 1, 1, highDensityViewport)
        val resized = controller.all.single()
        assertEquals(720, resized.width)
        assertEquals(540, resized.height)
    }

    @Test
    fun snapsWindowToNearbyEdgesAndCorners() {
        val controller = FloatingWindowController()
        val window = controller.create(4, viewport)!!
        val maxX = viewport.width - window.width
        val maxY = viewport.height - window.height

        assertTrue(controller.move(window.id, maxX - 12, maxY - 18, viewport))
        assertTrue(controller.snapToEdges(window.id, viewport, thresholdPx = 24))

        val snapped = controller.all.single()
        assertEquals(maxX, snapped.x)
        assertEquals(maxY, snapped.y)
    }

    @Test
    fun edgeSnapDoesNotMoveWindowWhenItIsAwayFromEdges() {
        val controller = FloatingWindowController()
        val window = controller.create(6, viewport)!!
        val x = 300
        val y = 400

        assertTrue(controller.move(window.id, x, y, viewport))
        assertTrue(controller.snapToEdges(window.id, viewport, thresholdPx = 20))

        val unchanged = controller.all.single()
        assertEquals(x, unchanged.x)
        assertEquals(y, unchanged.y)
    }

}
