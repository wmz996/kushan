package com.kushan.browser

import com.kushan.browser.workspace.WorkspaceController
import com.kushan.browser.workspace.WorkspaceMode
import com.kushan.browser.workspace.WindowViewport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceControllerTest {
    @Test
    fun movingTabBetweenGroupsKeepsSingleMembership() {
        val workspace = WorkspaceController()
        val first = workspace.createGroup("AI")
        val second = workspace.createGroup("资料")

        assertTrue(workspace.assignTab(12, first.id))
        assertTrue(workspace.assignTab(12, second.id))

        assertEquals(emptyList<Int>(), workspace.tabsInGroup(first.id))
        assertEquals(listOf(12), workspace.tabsInGroup(second.id))
        assertEquals(second.id, workspace.groupForTab(12))
    }

    @Test
    fun invalidGroupAndTabIdsAreRejected() {
        val workspace = WorkspaceController()
        assertFalse(workspace.assignTab(-1, 1L))
        assertFalse(workspace.assignTab(1, 999L))
        assertNull(workspace.groupForTab(1))
    }

    @Test
    fun renamingAndRemovingGroupsDoesNotAffectOtherGroups() {
        val workspace = WorkspaceController()
        val first = workspace.createGroup("  AI  ")
        val second = workspace.createGroup("资料")

        assertEquals("AI", first.name)
        assertTrue(workspace.renameGroup(first.id, "模型"))
        assertEquals("模型", workspace.groups.first { it.id == first.id }.name)
        assertTrue(workspace.removeGroup(first.id))
        assertFalse(workspace.removeGroup(first.id))
        assertEquals(listOf(second.id), workspace.groups.map { it.id })
    }

    @Test
    fun returnedGroupsAreSnapshotsAndTabRemovalClearsMembership() {
        val workspace = WorkspaceController()
        val group = workspace.createGroup("测试")
        workspace.assignTab(3, group.id)

        val snapshot = workspace.groups
        workspace.removeTab(3)

        assertEquals(listOf(3), snapshot.single().tabIds)
        assertEquals(emptyList<Int>(), workspace.tabsInGroup(group.id))
    }

    @Test
    fun workspacePresentationModeIsIndependentState() {
        val workspace = WorkspaceController()
        assertEquals(WorkspaceMode.TABS, workspace.mode)
        workspace.setMode(WorkspaceMode.SPLIT)
        assertEquals(WorkspaceMode.SPLIT, workspace.mode)
        workspace.setMode(WorkspaceMode.FLOATING)
        assertEquals(WorkspaceMode.FLOATING, workspace.mode)
    }

    @Test
    fun workspaceStateRoundTripsAndFiltersClosedTabs() {
        val original = WorkspaceController()
        val ai = original.createGroup("AI 会话")
        val reading = original.createGroup("阅读")
        original.assignTab(2, ai.id)
        original.assignTab(5, ai.id)
        original.assignTab(8, reading.id)
        assertTrue(original.activateSplit(2, 8))

        val restored = WorkspaceController()
        restored.restore(original.serialize(), setOf(2, 8))

        assertEquals(WorkspaceMode.SPLIT, restored.mode)
        assertEquals(listOf(2, 8), restored.splitTabIds())
        assertEquals(listOf(2), restored.tabsInGroup(ai.id))
        assertEquals(listOf(8), restored.tabsInGroup(reading.id))
        assertNull(restored.groupForTab(5))
    }

    @Test
    fun restoreRejectsDuplicateMembershipAndUnknownTabIds() {
        val raw = """{
            "version":1,
            "mode":"FLOATING",
            "groups":[
                {"id":2,"name":"first","tabIds":[1,2,99]},
                {"id":3,"name":"second","tabIds":[2,3]}
            ]
        }"""
        val restored = WorkspaceController()
        restored.restore(raw, setOf(1, 2, 3))

        assertEquals(listOf(1, 2), restored.tabsInGroup(2L))
        assertEquals(listOf(3), restored.tabsInGroup(3L))
        assertEquals(2L, restored.groupForTab(2))
        assertEquals(WorkspaceMode.FLOATING, restored.mode)
    }

    @Test
    fun splitModeRequiresTwoDistinctExistingTabsWhenRestored() {
        val invalidReference = """{
            "version":2,
            "mode":"SPLIT",
            "splitPrimaryTabId":1,
            "splitSecondaryTabId":99,
            "groups":[]
        }"""
        val restored = WorkspaceController()
        restored.restore(invalidReference, setOf(1, 2))

        assertEquals(WorkspaceMode.TABS, restored.mode)
        assertTrue(restored.splitTabIds().isEmpty())
        assertFalse(restored.activateSplit(2, 2))
        assertTrue(restored.activateSplit(1, 2))

        restored.removeTab(2)
        assertEquals(WorkspaceMode.TABS, restored.mode)
        assertTrue(restored.splitTabIds().isEmpty())
    }

    @Test
    fun nextGroupIdContinuesAfterRestoringSavedGroups() {
        val workspace = WorkspaceController()
        workspace.restore(
            """{"version":1,"mode":"TABS","groups":[{"id":12,"name":"saved","tabIds":[4]}]}""",
            setOf(4)
        )

        val created = workspace.createGroup("new")

        assertEquals(13L, created.id)
    }

    @Test
    fun malformedWorkspaceStateResetsToDefaults() {
        val restored = WorkspaceController()
        restored.setMode(WorkspaceMode.FLOATING)
        restored.createGroup("temporary")

        restored.restore("not-json", setOf(1))

        assertEquals(WorkspaceMode.TABS, restored.mode)
        assertTrue(restored.groups.isEmpty())
    }
    @Test
    fun floatingWindowsAreSavedRestoredAndFilteredToExistingTabs() {
        val original = WorkspaceController()
        val viewport = WindowViewport(1080, 1920)
        val first = original.floatingWindows.create(2, viewport)!!
        val second = original.floatingWindows.create(5, viewport)!!
        original.floatingWindows.minimize(first.id)
        original.setMode(WorkspaceMode.FLOATING)

        val restored = WorkspaceController()
        restored.restore(original.serialize(), setOf(2, 5))

        assertEquals(WorkspaceMode.FLOATING, restored.mode)
        assertEquals(listOf(2, 5), restored.floatingWindows.all.map { it.tabId })
        assertTrue(restored.floatingWindows.all.first { it.tabId == 2 }.minimized)
        assertEquals(second.width, restored.floatingWindows.all.first { it.tabId == 5 }.width)

        val filtered = WorkspaceController()
        filtered.restore(original.serialize(), setOf(5))
        assertEquals(WorkspaceMode.FLOATING, filtered.mode)
        assertEquals(listOf(5), filtered.floatingWindows.all.map { it.tabId })
    }

    @Test
    fun removingLastFloatingTabReturnsWorkspaceToTabsMode() {
        val workspace = WorkspaceController()
        workspace.setMode(WorkspaceMode.FLOATING)
        workspace.floatingWindows.create(7, WindowViewport(1080, 1920))

        workspace.removeTab(7)

        assertEquals(WorkspaceMode.TABS, workspace.mode)
        assertTrue(workspace.floatingWindows.all.isEmpty())
    }

    @Test
    fun versionThreeFloatingModeRequiresAtLeastOneRestorableWindow() {
        val workspace = WorkspaceController()

        workspace.restore(
            """{"version":3,"mode":"FLOATING","groups":[],"floatingWindows":{"version":1,"windows":[]}}""",
            setOf(1)
        )

        assertEquals(WorkspaceMode.TABS, workspace.mode)
        assertTrue(workspace.floatingWindows.all.isEmpty())
    }

}
