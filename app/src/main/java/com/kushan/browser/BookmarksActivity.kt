package com.kushan.browser

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.text.Editable
import android.text.TextWatcher

class BookmarksActivity : AppCompatActivity() {

    private val items = mutableListOf<Bm>()
    private lateinit var adapter: Adapter
    private var historyMode = false
    private var selectedFolderId = ""
    private var query = ""

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use {
                    it.write(Bookmarks.exportJson(this).toByteArray())
                }
                Toast.makeText(this, "已导出", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "导出失败：${e.message}", Toast.LENGTH_LONG).show()
            }
        }

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult
            try {
                val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: ""
                val n = Bookmarks.importJson(this, text)
                reload()
                Toast.makeText(this, "导入 $n 条", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "导入失败：${e.message}", Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bookmarks)

        adapter = Adapter()
        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@BookmarksActivity)
            adapter = this@BookmarksActivity.adapter
        }
        findViewById<TextView>(R.id.btn_close).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btn_folder).setOnClickListener { showFolderPicker() }
        findViewById<TextView>(R.id.btn_history).setOnClickListener {
            historyMode = !historyMode
            selectedFolderId = ""
            findViewById<TextView>(R.id.btn_history).text =
                if (historyMode) "书签" else "历史记录"
            findViewById<TextView>(R.id.btn_folder).visibility =
                if (historyMode) View.GONE else View.VISIBLE
            findViewById<TextView>(R.id.title).text =
                if (historyMode) "历史记录" else "书签"
            reload()
        }
        findViewById<EditText>(R.id.search).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                query = s?.toString().orEmpty()
                reload()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        findViewById<TextView>(R.id.btn_export).setOnClickListener {
            exportLauncher.launch("kushan-bookmarks-${Util.stamp()}.json")
        }
        findViewById<TextView>(R.id.btn_import).setOnClickListener {
            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        }
        reload()
    }

    private fun reload() {
        val source = if (historyMode) Bookmarks.history(this) else Bookmarks.list(this)
        items.clear()
        items.addAll(source.filter { item ->
            val inFolder = historyMode || selectedFolderId.isBlank() ||
                BookmarkFolders.folderFor(this, item.url) == selectedFolderId
            val matches = query.isBlank() || item.title.contains(query, true) ||
                item.url.contains(query, true)
            inFolder && matches
        })
        adapter.notifyDataSetChanged()
        findViewById<TextView>(R.id.empty).apply {
            text = if (historyMode) "暂无历史记录" else "这个文件夹里还没有书签"
            visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        }
        val folder = BookmarkFolders.all(this).firstOrNull { it.id == selectedFolderId }
        findViewById<TextView>(R.id.btn_folder).text =
            (folder?.name ?: "全部书签") + " ▾"
    }

    private fun showFolderPicker() {
        val folders = BookmarkFolders.all(this)
        val ordered = mutableListOf<BookmarkFolder>()
        fun append(parent: String) {
            folders.filter { it.parentId == parent }.forEach { folder ->
                ordered.add(folder)
                append(folder.id)
            }
        }
        append("")
        val labels = arrayOf("全部书签", "＋ 新建文件夹", "管理文件夹", *ordered.map { it.name }.toTypedArray())
        AlertDialog.Builder(this)
            .setTitle("选择文件夹")
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> { selectedFolderId = ""; reload() }
                    1 -> createFolder("")
                    2 -> showFolderManager()
                    else -> {
                        val folder = ordered[which - 3]
                        selectedFolderId = folder.id
                        reload()
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showFolderManager() {
        val folders = BookmarkFolders.all(this)
        val ordered = mutableListOf<BookmarkFolder>()
        val labels = mutableListOf<String>()
        fun append(parent: String, depth: Int) {
            folders.filter { it.parentId == parent }.forEach { folder ->
                ordered.add(folder)
                labels.add("　".repeat(depth) + folder.name)
                append(folder.id, depth + 1)
            }
        }
        append("", 0)
        if (ordered.isEmpty()) {
            Toast.makeText(this, "还没有文件夹", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this).setTitle("管理文件夹")
            .setItems(labels.toTypedArray()) { _, which ->
                ordered.getOrNull(which)?.let(::showFolderActions)
            }.show()
    }

    private fun createFolder(parentId: String) {
        val input = EditText(this).apply { hint = "文件夹名称" }
        AlertDialog.Builder(this)
            .setTitle("新建文件夹")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("创建") { _, _ ->
                val folder = BookmarkFolders.create(this, input.text.toString(), parentId)
                if (folder == null) Toast.makeText(this, "名称无效或同级文件夹已存在", Toast.LENGTH_SHORT).show()
                else { selectedFolderId = folder.id; reload() }
            }.show()
    }

    private fun showFolderActions(folder: BookmarkFolder) {
        AlertDialog.Builder(this)
            .setTitle(folder.name)
            .setItems(arrayOf("新建子文件夹", "重命名", "解散文件夹（保留书签）", "删除文件夹及其中书签")) { _, which ->
                when (which) {
                    0 -> createFolder(folder.id)
                    1 -> {
                        val input = EditText(this).apply { setText(folder.name) }
                        AlertDialog.Builder(this).setTitle("重命名文件夹").setView(input)
                            .setNegativeButton("取消", null)
                            .setPositiveButton("保存") { _, _ ->
                                if (!BookmarkFolders.rename(this, folder.id, input.text.toString()))
                                    Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show()
                                reload()
                            }.show()
                    }
                    2 -> {
                        BookmarkFolders.dissolve(this, folder.id)
                        if (selectedFolderId == folder.id) selectedFolderId = folder.parentId
                        reload()
                    }
                    3 -> AlertDialog.Builder(this).setMessage("删除该文件夹及其所有子文件夹，并删除其中的书签？")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("删除") { _, _ ->
                            BookmarkFolders.deleteTree(this, folder.id, true)
                            selectedFolderId = ""
                            reload()
                        }.show()
                }
            }.show()
    }

    private fun moveBookmark(item: Bm) {
        val folders = BookmarkFolders.all(this)
        val labels = arrayOf("全部书签", *folders.map { it.name }.toTypedArray())
        AlertDialog.Builder(this).setTitle("移动到文件夹")
            .setItems(labels) { _, which ->
                val id = if (which == 0) "" else folders[which - 1].id
                BookmarkFolders.assign(this, item.url, id)
                reload()
                Toast.makeText(this, "已移动", Toast.LENGTH_SHORT).show()
            }.show()
    }

    inner class Adapter : RecyclerView.Adapter<Adapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val title: TextView = v.findViewById(R.id.bm_title)
            val url: TextView = v.findViewById(R.id.bm_url)
            val del: TextView = v.findViewById(R.id.bm_del)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_bookmark, parent, false))

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val b = items[position]
            h.title.text = b.title
            h.url.text = b.url
            h.itemView.setOnLongClickListener {
                if (!historyMode) moveBookmark(b)
                true
            }
            h.itemView.setOnClickListener {
                startActivity(
                    Intent(this@BookmarksActivity, BrowserActivity::class.java)
                        .putExtra("url", b.url)
                )
                finish()
            }
            h.del.visibility = if (historyMode) View.GONE else View.VISIBLE
            h.del.setOnClickListener {
                AlertDialog.Builder(this@BookmarksActivity)
                    .setMessage("删除「${b.title}」？")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("删除") { _, _ ->
                        Bookmarks.remove(this@BookmarksActivity, b.url)
                        reload()
                    }
                    .show()
            }
        }
    }
}
