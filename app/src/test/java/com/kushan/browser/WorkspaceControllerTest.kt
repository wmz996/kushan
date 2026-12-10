package com.kushan.browser

import com.kushan.browser.workspace.WorkspaceController
import com.kushan.browser.workspace.WorkspaceMode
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
}
