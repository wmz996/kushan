package com.kushan.browser

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.atomic.AtomicInteger

class SnifferActivity : AppCompatActivity() {

    private val all = SnifferStore.items
    private val shown = mutableListOf<SniffItem>()
    private var filter = "all"
    private lateinit var adapter: Adapter
    private lateinit var list: RecyclerView
    private lateinit var sub: TextView
    private lateinit var chips: LinearLayout

    private val pickDir = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (e: Exception) {
            }
            Prefs.saveTree = uri.toString()
            Toast.makeText(this, "保存位置已更新", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sniffer)

        list = findViewById(R.id.list)
        sub = findViewById(R.id.sub)
        chips = findViewById(R.id.chips)

        sub.text = SnifferStore.pageTitle.ifBlank { SnifferStore.pageUrl }

        adapter = Adapter()
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        buildChips()
        applyFilter("all")
        probeVisible()

        findViewById<TextView>(R.id.btn_close).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btn_dir).setOnClickListener { pickDir.launch(null) }
        findViewById<TextView>(R.id.btn_all).setOnClickListener {
            val anyUnchecked = shown.any { !it.checked }
            shown.forEach { it.checked = anyUnchecked }
            adapter.notifyDataSetChanged()
            updateLabel()
        }
        findViewById<TextView>(R.id.btn_download).setOnClickListener { downloadChecked() }
    }

    private fun buildChips() {
        val defs = listOf(
            "all" to "全部", "image" to "图片", "video" to "视频",
            "audio" to "音频", "file" to "文件"
        )
        chips.removeAllViews()
        for ((key, label) in defs) {
            val tv = TextView(this)
            tv.text = label
            tv.textSize = 13f
            tv.setPadding(Util.dp(this, 14f), Util.dp(this, 7f), Util.dp(this, 14f), Util.dp(this, 7f))
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.rightMargin = Util.dp(this, 8f)
            tv.layoutParams = lp
            tv.background = getDrawable(if (key == filter) R.drawable.bg_input else R.drawable.bg_card)
            tv.setTextColor(
                if (key == filter) Color.parseColor("#6FD3B6") else Color.parseColor("#8C9792")
            )
            tv.setOnClickListener {
                filter = key
                buildChips()
                applyFilter(key)
                probeVisible()
            }
            chips.addView(tv)
        }
    }

    private fun applyFilter(key: String) {
        shown.clear()
        for (i in all) {
            val ok = when (key) {
                "image" -> i.isImage
                "video" -> i.kind == "video"
                "audio" -> i.kind == "audio"
                "file" -> !i.isImage && !i.isMedia
                else -> true
            }
            if (ok) shown.add(i)
        }
        adapter.notifyDataSetChanged()
        updateLabel()
    }

    private fun updateLabel() {
        val n = shown.count { it.checked }
        findViewById<TextView>(R.id.btn_download).text = if (n > 0) "下载 $n 项" else "下载选中"
        sub.text = (SnifferStore.pageTitle.ifBlank { SnifferStore.pageUrl }) +
                "    共 ${all.size} 项"
    }

    private fun probeVisible() {
        for (i in shown) {
            if (i.size > 0 || i.probing) continue
            i.probing = true
            Downloader.probeAsync(i.url) { size, mime ->
                i.size = size
                if (i.mime.isBlank() && mime.isNotBlank()) i.mime = mime.substringBefore(';')
                i.probing = false
                val idx = shown.indexOf(i)
                if (idx >= 0) adapter.notifyItemChanged(idx)
            }
        }
    }

    private fun downloadChecked() {
        val target = shown.filter { it.checked }
        if (target.isEmpty()) {
            Toast.makeText(this, "先选点东西", Toast.LENGTH_SHORT).show()
            return
        }
        if (Prefs.saveTree.isBlank()) {
            Toast.makeText(this, "先选个保存目录（保存位置）", Toast.LENGTH_SHORT).show()
            return
        }
        val total = target.size
        val ok = AtomicInteger(0)
        val finished = AtomicInteger(0)
        Toast.makeText(this, "开始下载 $total 项", Toast.LENGTH_SHORT).show()
        for (item in target) {
            val name = Util.fileName(item.url, Util.extOf(item.url, item.mime))
            Downloader.download(this, item.url, name) { saved ->
                if (saved != null) ok.incrementAndGet()
                if (finished.incrementAndGet() == total) {
                    Toast.makeText(
                        this, "完成：成功 ${ok.get()} / $total",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    inner class Adapter : RecyclerView.Adapter<Adapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val cb: CheckBox = v.findViewById(R.id.cb)
            val name: TextView = v.findViewById(R.id.name)
            val meta: TextView = v.findViewById(R.id.meta)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_sniff, parent, false))

        override fun getItemCount(): Int = shown.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val item = shown[position]
            h.name.text = item.title()
            h.meta.text = item.meta()
            h.cb.setOnCheckedChangeListener(null)
            h.cb.isChecked = item.checked
            h.cb.setOnCheckedChangeListener { _, checked ->
                item.checked = checked
                updateLabel()
            }
            h.itemView.setOnClickListener {
                item.checked = !item.checked
                h.cb.isChecked = item.checked
            }
            h.itemView.setOnLongClickListener {
                val clip = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clip.setPrimaryClip(android.content.ClipData.newPlainText("url", item.url))
                Toast.makeText(this@SnifferActivity, "链接已复制", Toast.LENGTH_SHORT).show()
                true
            }
        }
    }
}
