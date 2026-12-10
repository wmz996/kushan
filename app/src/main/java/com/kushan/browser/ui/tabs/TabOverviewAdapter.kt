package com.kushan.browser.ui.tabs

import android.graphics.Bitmap
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.kushan.browser.R
import com.kushan.browser.tabs.Tab

data class TabOverviewItem(
    val tab: Tab,
    val groupName: String?,
    val isCurrent: Boolean,
    val isFloating: Boolean,
    val thumbnail: Bitmap?
)

/** Renders tab cards and forwards actions; it does not own browser or workspace state. */
class TabOverviewAdapter(
    private val onSelect: (Tab) -> Unit,
    private val onGroup: (Tab) -> Unit,
    private val onSplit: (Tab) -> Unit,
    private val onFloat: (Tab) -> Unit,
    private val onClose: (Tab) -> Unit,
    private val displayUrl: (String) -> String = { it }
) : RecyclerView.Adapter<TabOverviewAdapter.ViewHolder>() {

    private var items: List<TabOverviewItem> = emptyList()

    init {
        setHasStableIds(true)
    }

    fun submitItems(newItems: List<TabOverviewItem>) {
        items = newItems.toList()
        notifyDataSetChanged()
    }

    override fun getItemId(position: Int): Long = items[position].tab.id.toLong()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_tab, parent, false)
        )

    override fun getItemCount(): Int = items.size

    override fun onViewRecycled(holder: ViewHolder) {
        holder.preview.setImageDrawable(null)
        super.onViewRecycled(holder)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val tab = item.tab
        val host = hostLabel(tab.url)

        val isHomePage = tab.url.startsWith("file:///android_asset/")
        holder.title.text = tab.title.ifBlank {
            host.ifBlank { if (isHomePage) "枯山首页" else "新标签页" }
        }
        holder.url.text = displayUrl(tab.url).ifBlank {
            if (isHomePage) "枯山首页" else "空白标签页"
        }
        holder.group.text = item.groupName?.let { "▾ $it" } ?: "＋ 添加分组"
        holder.state.text = when {
            item.isCurrent && item.isFloating -> "当前 · 浮窗"
            item.isCurrent -> "当前"
            item.isFloating -> "浮窗中"
            else -> "后台"
        }
        holder.title.setTextColor(
            if (item.isCurrent) Color.rgb(111, 211, 182) else Color.rgb(232, 237, 234)
        )

        if (item.thumbnail != null && !item.thumbnail.isRecycled) {
            holder.preview.setImageBitmap(item.thumbnail)
            holder.previewPlaceholder.visibility = View.GONE
        } else {
            holder.preview.setImageDrawable(null)
            holder.previewPlaceholder.text = host.ifBlank { "网页预览" }
            holder.previewPlaceholder.visibility = View.VISIBLE
        }

        holder.itemView.setOnClickListener { onSelect(tab) }
        holder.group.setOnClickListener { onGroup(tab) }
        holder.split.setOnClickListener { onSplit(tab) }
        holder.floating.setOnClickListener { onFloat(tab) }
        holder.close.setOnClickListener { onClose(tab) }
    }

    private fun hostLabel(url: String): String =
        runCatching { android.net.Uri.parse(url).host.orEmpty() }.getOrDefault("")

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val preview: ImageView = view.findViewById(R.id.tab_preview)
        val previewPlaceholder: TextView = view.findViewById(R.id.tab_preview_placeholder)
        val state: TextView = view.findViewById(R.id.tab_state)
        val title: TextView = view.findViewById(R.id.tab_title)
        val url: TextView = view.findViewById(R.id.tab_url)
        val group: TextView = view.findViewById(R.id.tab_group)
        val split: TextView = view.findViewById(R.id.tab_split)
        val floating: TextView = view.findViewById(R.id.tab_float)
        val close: TextView = view.findViewById(R.id.tab_close)
    }
}
