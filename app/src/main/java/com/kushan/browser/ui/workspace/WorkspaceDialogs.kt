package com.kushan.browser.ui.workspace

import com.kushan.browser.Util
import com.kushan.browser.tabs.Tab
import android.text.InputType
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.kushan.browser.workspace.TabGroup
import com.kushan.browser.workspace.WorkspaceController

/**
 * Android dialog layer for workspace actions.
 * WorkspaceController remains a pure state owner and knows nothing about Views.
 */
class WorkspaceDialogs(
    private val activity: AppCompatActivity,
    private val workspace: WorkspaceController,
    private val onChanged: () -> Unit
) {

    fun showSplitPartnerPicker(primaryTabId: Int, tabs: List<Tab>, onSelected: (Int) -> Unit) {
        val candidates = tabs.filter { it.id != primaryTabId }
        if (candidates.isEmpty()) return
        val labels = candidates.map { tab ->
            tab.title.ifBlank { Util.host(tab.url).ifBlank { "标签 " + tab.id } }
        }.toTypedArray()

        AlertDialog.Builder(activity)
            .setTitle("选择另一个分屏标签")
            .setItems(labels) { _, which ->
                candidates.getOrNull(which)?.let { onSelected(it.id) }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    fun showTabGroupPicker(tabId: Int) {
        val groups = workspace.groups
        val options = buildList {
            add("不分组")
            add("＋ 新建分组")
            groups.forEach { group -> add(group.name) }
        }.toTypedArray()

        val currentGroupId = workspace.groupForTab(tabId)
        val selectedIndex = groups.indexOfFirst { it.id == currentGroupId }
            .let { if (it < 0) 0 else it + 2 }

        AlertDialog.Builder(activity)
            .setTitle("选择标签分组")
            .setSingleChoiceItems(options, selectedIndex) { dialog, which ->
                when (which) {
                    0 -> {
                        workspace.ungroupTab(tabId)
                        onChanged()
                    }
                    1 -> promptNewGroup { group ->
                        workspace.assignTab(tabId, group.id)
                        onChanged()
                    }
                    else -> {
                        workspace.assignTab(tabId, groups[which - 2].id)
                        onChanged()
                    }
                }
                dialog.dismiss()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    fun showGroupManager() {
        val groups = workspace.groups
        val options = buildList {
            add("＋ 新建分组")
            groups.forEach { group ->
                add(group.name + "  ·  " + group.tabIds.size + " 个标签")
            }
        }.toTypedArray()

        AlertDialog.Builder(activity)
            .setTitle("标签分组")
            .setItems(options) { _, which ->
                if (which == 0) {
                    promptNewGroup { onChanged() }
                } else {
                    showGroupActions(groups[which - 1])
                }
            }
            .setNegativeButton("完成", null)
            .show()
    }

    private fun showGroupActions(group: TabGroup) {
        AlertDialog.Builder(activity)
            .setTitle(group.name)
            .setItems(arrayOf("重命名", "删除分组")) { _, which ->
                when (which) {
                    0 -> promptRenameGroup(group)
                    1 -> confirmRemoveGroup(group)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun promptNewGroup(onCreated: (TabGroup) -> Unit) {
        val input = EditText(activity).apply {
            hint = "分组名称"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        AlertDialog.Builder(activity)
            .setTitle("新建分组")
            .setView(input, 24, 8, 24, 0)
            .setNegativeButton("取消", null)
            .setPositiveButton("创建") { _, _ ->
                val name = input.text?.toString().orEmpty().trim()
                val group = workspace.createGroup(name)
                onCreated(group)
            }
            .show()
    }

    private fun promptRenameGroup(group: TabGroup) {
        val input = EditText(activity).apply {
            setText(group.name)
            setSelection(text.length)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        AlertDialog.Builder(activity)
            .setTitle("重命名分组")
            .setView(input, 24, 8, 24, 0)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                workspace.renameGroup(group.id, input.text?.toString().orEmpty())
                onChanged()
            }
            .show()
    }

    private fun confirmRemoveGroup(group: TabGroup) {
        AlertDialog.Builder(activity)
            .setTitle("删除分组")
            .setMessage("删除分组不会关闭其中的网页，只会取消这些标签的分组归属。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                workspace.removeGroup(group.id)
                onChanged()
            }
            .show()
    }
}
