package com.kushan.browser

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class BookmarksActivity : AppCompatActivity() {

    private sealed class Row {
        data class Folder(val name: String, val count: Int) : Row()
        data class Link(val bm: Bm) : Row()
        data class Head(val text: String) : Row()
    }

    private val rows = mutableListOf<Row>()
    private lateinit var adapter: Adapter
    private lateinit var pathView: TextView
    private lateinit var pathBar: View
    private lateinit var search: EditText
    private var mode = MODE_BOOKMARKS
    private var path = Bookmarks.ROOT

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use {
                    it.write(Bookmarks.exportJson(this).toByteArray())
                }
                toast("已导出")
            } catch (e: Exception) {
                toast("导出失败：${e.message}")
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
                toast("导入 $n 条")
            } catch (e: Exception) {
                toast("导入失败：${e.message}")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bookmarks)

        pathView = findViewById(R.id.path)
        pathBar = findViewById(R.id.path_bar)
        search = findViewById(R.id.search)

        adapter = Adapter()
        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@BookmarksActivity)
            adapter = this@BookmarksActivity.adapter
        }
        findViewById<TextView>(R.id.btn_close).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tab_bookmarks).setOnClickListener { setMode(MODE_BOOKMARKS) }
        findViewById<TextView>(R.id.tab_history).setOnClickListener { setMode(MODE_HISTORY) }
        findViewById<TextView>(R.id.btn_new_folder).setOnClickListener { newFolder() }
        findViewById<TextView>(R.id.btn_more).setOnClickListener { anchor -> showMore(anchor) }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                reload()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        reload()
    }

    private fun setMode(m: Int) {
        if (mode == m) return
        mode = m
        path = Bookmarks.ROOT
        search.setText("")
        findViewById<TextView>(R.id.tab_bookmarks).setTextColor(
            Color.parseColor(if (m == MODE_BOOKMARKS) "#6FD3B6" else "#8C9792")
        )
        findViewById<TextView>(R.id.tab_history).setTextColor(
            Color.parseColor(if (m == MODE_HISTORY) "#6FD3B6" else "#8C9792")
        )
        reload()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun query(): String = search.text?.toString()?.trim().orEmpty()

    private fun reload() {
        rows.clear()
        val q = query()
        val searching = q.isNotBlank()

        if (mode == MODE_HISTORY) {
            val all = Bookmarks.history(this)
            val hit = if (searching) all.filter { matches(it, q) } else all
            if (hit.isEmpty()) rows.add(Row.Head(if (searching) "没有匹配的记录" else "还没有浏览记录"))
            else {
                if (!searching) rows.add(Row.Head("最近访问的 ${hit.size} 条"))
                hit.forEach { rows.add(Row.Link(it)) }
            }
            pathBar.visibility = View.GONE
        } else {
            val all = Bookmarks.list(this)
            if (searching) {
                val hit = all.filter { matches(it, q) }
                if (hit.isEmpty()) rows.add(Row.Head("没有匹配的书签"))
                else hit.forEach { rows.add(Row.Link(it)) }
                pathBar.visibility = View.GONE
            } else {
                pathBar.visibility = View.VISIBLE
                pathView.text = if (path.isBlank()) "全部书签 · ${all.size} 条" else "全部书签 › $path"
                if (path.isBlank()) {
                    val folders = Bookmarks.folders(this).filter { !it.contains('/') }
                    if (folders.isNotEmpty()) {
                        rows.add(Row.Head("文件夹"))
                        folders.forEach { rows.add(Row.Folder(it, Bookmarks.countIn(this, it))) }
                        rows.add(Row.Head("未分类"))
                    }
                    val loose = all.filter { it.folder.isBlank() }
                    if (loose.isEmpty() && folders.isEmpty()) {
                        rows.add(Row.Head("还没有书签，浏览网页时用菜单里的「收藏本页」添加"))
                    }
                    loose.forEach { rows.add(Row.Link(it)) }
                } else {
                    val children = Bookmarks.folders(this).filter {
                        it.startsWith("$path/") && !it.removePrefix("$path/").contains('/')
                    }
                    if (children.isNotEmpty()) {
                        rows.add(Row.Head("子文件夹"))
                        children.forEach { rows.add(Row.Folder(it, Bookmarks.countIn(this, it))) }
                        rows.add(Row.Head("书签"))
                    }
                    val inside = all.filter { it.folder == path }
                    if (inside.isEmpty() && children.isEmpty()) {
                        rows.add(Row.Head("这个文件夹是空的"))
                    }
                    inside.forEach { rows.add(Row.Link(it)) }
                }
            }
        }

        adapter.notifyDataSetChanged()
        findViewById<View>(R.id.empty).visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun matches(b: Bm, q: String): Boolean =
        b.title.contains(q, true) || b.url.contains(q, true) || b.folder.contains(q, true)

    override fun onBackPressed() {
        if (mode == MODE_BOOKMARKS && path.isNotBlank() && query().isBlank()) {
            path = if (path.contains('/')) path.substringBeforeLast('/') else Bookmarks.ROOT
            reload()
            return
        }
        super.onBackPressed()
    }

    private fun showMore(anchor: View) {
        val pop = PopupMenu(this, anchor)
        pop.menu.add(0, 1, 0, "导入书签")
        pop.menu.add(0, 2, 1, "导出书签")
        pop.menu.add(0, 3, 2, "新建文件夹")
        if (mode == MODE_HISTORY) pop.menu.add(0, 4, 3, "清空浏览历史")
        pop.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                2 -> exportLauncher.launch("kushan-bookmarks-${Util.stamp()}.json")
                3 -> newFolder()
                4 -> AlertDialog.Builder(this)
                    .setMessage("清空全部浏览历史？书签不受影响。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("清空") { _, _ ->
                        Bookmarks.clearHistory(this)
                        reload()
                    }
                    .show()
            }
            true
        }
        pop.show()
    }

    private fun newFolder() {
        if (mode != MODE_BOOKMARKS) return
        val et = EditText(this)
        et.hint = "文件夹名称"
        et.setTextColor(Color.parseColor("#E8EDEA"))
        et.setPadding(Util.dp(this, 20f), Util.dp(this, 10f), Util.dp(this, 20f), Util.dp(this, 10f))
        val wrap = LinearLayout(this)
        wrap.setPadding(Util.dp(this, 8f), Util.dp(this, 6f), Util.dp(this, 8f), 0)
        wrap.addView(et)
        AlertDialog.Builder(this)
            .setTitle(if (path.isBlank()) "新建文件夹" else "在「$path」下新建")
            .setView(wrap)
            .setNegativeButton("取消", null)
            .setPositiveButton("创建") { _, _ ->
                val name = et.text.toString().trim().replace("/", "-")
                if (name.isBlank()) return@setPositiveButton
                val target = if (path.isBlank()) name else "$path/$name"
                if (Bookmarks.folders(this).contains(target)) {
                    toast("文件夹已存在")
                } else {
                    Bookmarks.createFolder(this, target)
                    toast("已创建「$name」")
                }
                reload()
            }
            .show()
    }

    private fun moveDialog(bm: Bm) {
        val folders = Bookmarks.folders(this)
        val names = ArrayList<String>()
        names.add("未分类（根目录）")
        names.addAll(folders)
        names.add("＋ 新建文件夹…")
        AlertDialog.Builder(this)
            .setTitle("移动到")
            .setItems(names.toTypedArray()) { _, i ->
                when {
                    i == 0 -> {
                        Bookmarks.moveTo(this, bm.url, Bookmarks.ROOT)
                        reload()
                        toast("已移回根目录")
                    }
                    i == names.size - 1 -> promptNewFolderFor(bm)
                    else -> {
                        Bookmarks.moveTo(this, bm.url, names[i])
                        reload()
                        toast("已移动到「${names[i]}」")
                    }
                }
            }
            .show()
    }

    private fun promptNewFolderFor(bm: Bm) {
        val et = EditText(this)
        et.hint = "文件夹名称"
        et.setTextColor(Color.parseColor("#E8EDEA"))
        et.setPadding(Util.dp(this, 20f), Util.dp(this, 10f), Util.dp(this, 20f), Util.dp(this, 10f))
        AlertDialog.Builder(this)
            .setTitle("新建文件夹并移动")
            .setView(et)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ ->
                val name = et.text.toString().trim()
                if (name.isBlank()) return@setPositiveButton
                Bookmarks.moveTo(this, bm.url, name)
                reload()
                toast("已移动到「$name」")
            }
            .show()
    }

    private fun open(b: Bm) {
        startActivity(
            Intent(this, BrowserActivity::class.java)
                .putExtra("url", b.url)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    inner class Adapter : RecyclerView.Adapter<Adapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val title: TextView = v.findViewById(R.id.bm_title)
            val url: TextView = v.findViewById(R.id.bm_url)
            val del: TextView = v.findViewById(R.id.bm_del)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_bookmark, parent, false))

        override fun getItemCount(): Int = rows.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val row = rows[position]
            h.del.visibility = View.GONE
            h.itemView.setBackgroundColor(Color.TRANSPARENT)
            when (row) {
                is Row.Head -> {
                    h.title.text = row.text
                    h.title.setTextColor(Color.parseColor("#6C7773"))
                    h.title.textSize = 12f
                    h.url.visibility = View.GONE
                    h.itemView.setOnClickListener(null)
                    h.itemView.setPadding(
                        Util.dp(this@BookmarksActivity, 18f), Util.dp(this@BookmarksActivity, 18f),
                        Util.dp(this@BookmarksActivity, 18f), Util.dp(this@BookmarksActivity, 4f)
                    )
                }
                is Row.Folder -> {
                    h.title.text = "📁  ${row.name.substringAfterLast('/')}"
                    h.title.setTextColor(Color.parseColor("#E8EDEA"))
                    h.title.textSize = 15f
                    h.url.visibility = View.VISIBLE
                    h.url.text = "${row.count} 个书签"
                    h.itemView.setOnClickListener {
                        path = row.name
                        reload()
                    }
                    h.itemView.setOnLongClickListener {
                        folderMenu(row.name)
                        true
                    }
                }
                is Row.Link -> {
                    val b = row.bm
                    h.title.text = b.title
                    h.title.setTextColor(Color.parseColor("#E8EDEA"))
                    h.title.textSize = 15f
                    h.url.visibility = View.VISIBLE
                    h.url.text = if (mode == MODE_BOOKMARKS && b.folder.isNotBlank()) {
                        "📁 ${b.folder} · ${b.url}"
                    } else b.url
                    h.del.visibility = View.VISIBLE
                    h.itemView.setOnClickListener { open(b) }
                    h.del.setOnClickListener { delete(b) }
                    h.itemView.setOnLongClickListener {
                        if (mode == MODE_BOOKMARKS) itemMenu(b) else historyMenu(b)
                        true
                    }
                }
            }
        }
    }

    private fun folderMenu(name: String) {
        AlertDialog.Builder(this)
            .setTitle(name)
            .setItems(arrayOf("重命名", "解散文件夹（书签退回根目录）", "删除文件夹和里面的书签")) { _, i ->
                when (i) {
                    0 -> {
                        val et = EditText(this)
                        et.setText(name.substringAfterLast('/'))
                        et.setTextColor(Color.parseColor("#E8EDEA"))
                        AlertDialog.Builder(this)
                            .setTitle("重命名")
                            .setView(et)
                            .setNegativeButton("取消", null)
                            .setPositiveButton("确定") { _, _ ->
                                val n = et.text.toString().trim()
                                if (n.isNotBlank()) {
                                    val parent = if (name.contains('/')) name.substringBeforeLast('/') + "/" else ""
                                    Bookmarks.renameFolder(this, name, parent + n)
                                    reload()
                                }
                            }
                            .show()
                    }
                    1 -> {
                        Bookmarks.dissolveFolder(this, name)
                        reload()
                    }
                    2 -> {
                        Bookmarks.deleteFolderWithItems(this, name)
                        reload()
                    }
                }
            }
            .show()
    }

    private fun itemMenu(bm: Bm) {
        AlertDialog.Builder(this)
            .setTitle(bm.title)
            .setItems(arrayOf("打开", "移动到文件夹", "编辑标题", "删除书签")) { _, i ->
                when (i) {
                    0 -> open(bm)
                    1 -> moveDialog(bm)
                    2 -> {
                        val et = EditText(this)
                        et.setText(bm.title)
                        et.setTextColor(Color.parseColor("#E8EDEA"))
                        AlertDialog.Builder(this)
                            .setTitle("编辑标题")
                            .setView(et)
                            .setNegativeButton("取消", null)
                            .setPositiveButton("保存") { _, _ ->
                                val t = et.text.toString().trim()
                                if (t.isNotBlank()) {
                                    val l = Bookmarks.list(this)
                                    val idx = l.indexOfFirst { it.url == bm.url }
                                    if (idx >= 0) {
                                        l[idx] = l[idx].copy(title = t)
                                        // 通过 add/remove 组合写回，保持接口简单
                                        Bookmarks.remove(this, bm.url)
                                        Bookmarks.add(this, t, bm.url, bm.folder)
                                    }
                                    reload()
                                }
                            }
                            .show()
                    }
                    3 -> delete(bm)
                }
            }
            .show()
    }

    private fun historyMenu(bm: Bm) {
        AlertDialog.Builder(this)
            .setItems(arrayOf("打开", "从历史中删除")) { _, i ->
                when (i) {
                    0 -> open(bm)
                    1 -> {
                        Bookmarks.removeHistory(this, bm.url)
                        reload()
                    }
                }
            }
            .show()
    }

    private fun delete(bm: Bm) {
        AlertDialog.Builder(this)
            .setMessage("删除「${bm.title}」？")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                if (mode == MODE_HISTORY) Bookmarks.removeHistory(this, bm.url)
                else Bookmarks.remove(this, bm.url)
                reload()
            }
            .show()
    }
}

private const val MODE_BOOKMARKS = 0
private const val MODE_HISTORY = 1
