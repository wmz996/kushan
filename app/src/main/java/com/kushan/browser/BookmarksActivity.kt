package com.kushan.browser

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class BookmarksActivity : AppCompatActivity() {

    private val items = mutableListOf<Bm>()
    private lateinit var adapter: Adapter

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
        findViewById<TextView>(R.id.btn_export).setOnClickListener {
            exportLauncher.launch("kushan-bookmarks-${Util.stamp()}.json")
        }
        findViewById<TextView>(R.id.btn_import).setOnClickListener {
            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        }
        reload()
    }

    private fun reload() {
        items.clear()
        items.addAll(Bookmarks.list(this))
        adapter.notifyDataSetChanged()
        findViewById<TextView>(R.id.empty).visibility =
            if (items.isEmpty()) View.VISIBLE else View.GONE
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
            h.itemView.setOnClickListener {
                startActivity(
                    Intent(this@BookmarksActivity, BrowserActivity::class.java)
                        .putExtra("url", b.url)
                )
                finish()
            }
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
