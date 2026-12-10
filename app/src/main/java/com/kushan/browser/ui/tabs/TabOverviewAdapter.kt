package com.kushan.browser.ui.tabs

import android.graphics.Bitmap
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.kushan.browser.R
import com.kushan.browser.tabs.Tab

data class TabOverviewItem(
    val tab: Tab,
    val groupName: String?,
    val isCurrent: Boolean,
    val isSplitPane: Boolean,
    val isFloating: Boolean,
    val isDiscarded: Boolean,
    val isPinned: Boolean,
    val isSelected: Boolean,
    val selectionMode: Boolean,
    val favicon: Bitmap?,
    val thumbnail: Bitmap?,
    val title: String = tab.title,
    val url: String = tab.url
)

/** Renders tab cards and forwards actions; it does not own browser or workspace state. */
class TabOverviewAdapter(
    private val onSelect: (Tab) -> Unit,
    private val onGroup: (Tab) -> Unit,
    private val onSplit: (Tab) -> Unit,
    private val onFloat: (Tab) -> Unit,
    private val onClose: (Tab) -> Unit,
    private val onRelease: (Tab) -> Unit,
    private val onTogglePin: (Tab) -> Unit,
    private val onSwapTabs: (Int, Int) -> Boolean,
    private val canReorder: () -> Boolean,
    private val onStartDrag: (RecyclerView.ViewHolder) -> Unit,
    private val onDragFinished: () -> Unit,
    private val onToggleSelection: (Tab) -> Unit,
    private val isSelectionMode: () -> Boolean,
    private val displayUrl: (String) -> String = { it }
) : RecyclerView.Adapter<TabOverviewAdapter.ViewHolder>() {

    private var items: List<TabOverviewItem> = emptyList()

    init {
        setHasStableIds(true)
    }

    fun submitItems(newItems: List<TabOverviewItem>) {
        val updated = newItems.toList()
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = items.size
            override fun getNewListSize(): Int = updated.size

            override fun areItemsTheSame(oldPosition: Int, newPosition: Int): Boolean =
                items[oldPosition].tab.id == updated[newPosition].tab.id

            override fun areContentsTheSame(oldPosition: Int, newPosition: Int): Boolean {
                val old = items[oldPosition]
                val new = updated[newPosition]
                return old.title == new.title &&
                    old.url == new.url &&
                    old.groupName == new.groupName &&
                    old.isCurrent == new.isCurrent &&
                    old.isSplitPane == new.isSplitPane &&
                    old.isFloating == new.isFloating &&
                    old.isDiscarded == new.isDiscarded &&
                    old.isPinned == new.isPinned &&
                    old.isSelected == new.isSelected &&
                    old.selectionMode == new.selectionMode &&
                    old.favicon === new.favicon &&
                    old.thumbnail === new.thumbnail
            }
        })
        items = updated
        diff.dispatchUpdatesTo(this)
    }

    override fun getItemId(position: Int): Long = items[position].tab.id.toLong()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_tab, parent, false)
        )

    override fun getItemCount(): Int = items.size

    /** Called by ItemTouchHelper; search-filtered lists are intentionally not reorderable. */
    fun moveItem(fromPosition: Int, toPosition: Int): Boolean {
        if (fromPosition !in items.indices || toPosition !in items.indices) return false
        if (fromPosition == toPosition) return false

        val fromItem = items[fromPosition]
        val toItem = items[toPosition]
        if (fromItem.isPinned != toItem.isPinned) return false
        if (!onSwapTabs(fromItem.tab.id, toItem.tab.id)) return false

        // The repository uses the same swap operation, so UI and persisted order stay identical.
        val moved = items.toMutableList()
        val item = moved[fromPosition]
        moved[fromPosition] = moved[toPosition]
        moved[toPosition] = item
        items = moved
        notifyItemMoved(fromPosition, toPosition)
        return true
    }

    fun finishDrag() = onDragFinished()

    fun tabsBetweenPositions(firstPosition: Int, lastPosition: Int): List<Tab> {
        if (items.isEmpty() || firstPosition < 0 || lastPosition < firstPosition) return emptyList()
        val start = firstPosition.coerceAtMost(items.lastIndex)
        val end = lastPosition.coerceAtMost(items.lastIndex)
        if (start > end) return emptyList()
        return items.subList(start, end + 1).map { it.tab }
    }

    override fun onViewRecycled(holder: ViewHolder) {
        holder.preview.setImageDrawable(null)
        holder.favicon.setImageDrawable(null)
        super.onViewRecycled(holder)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val tab = item.tab
        val host = hostLabel(item.url)

        val isHomePage = com.kushan.browser.web.LocalAssets.isLocal(item.url)
        holder.title.text = item.title.ifBlank {
            host.ifBlank { if (isHomePage) "枯山首页" else "新标签页" }
        }
        holder.url.text = displayUrl(item.url).ifBlank {
            if (isHomePage) "枯山首页" else "空白标签页"
        }
        holder.group.text = item.groupName?.let { "▾ $it" } ?: "＋ 添加分组"
        val pageState = when {
            item.isDiscarded -> "未加载"
            item.isCurrent && item.isFloating -> "当前 · 浮窗"
            item.isCurrent && item.isSplitPane -> "当前 · 分屏"
            item.isCurrent -> "当前"
            item.isSplitPane -> "分屏中"
            item.isFloating -> "浮窗中"
            else -> "后台"
        }
        holder.state.text = if (item.isPinned) "固定 · $pageState" else pageState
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

        if (item.favicon != null && !item.favicon.isRecycled) {
            holder.favicon.setImageBitmap(item.favicon)
            holder.favicon.visibility = View.VISIBLE
        } else {
            holder.favicon.setImageDrawable(null)
            holder.favicon.visibility = View.GONE
        }

        holder.selected.visibility = if (item.selectionMode && item.isSelected) View.VISIBLE else View.GONE
        holder.selected.text = if (item.isSelected) "✓ 已选" else ""
        holder.dragHandle.visibility = if (item.selectionMode) View.GONE else View.VISIBLE
        holder.dragHandle.alpha = if (canReorder()) 1f else 0.35f
        holder.dragHandle.setOnLongClickListener {
            if (canReorder()) {
                onStartDrag(holder)
                true
            } else {
                false
            }
        }
        val actionsVisibility = if (item.selectionMode) View.GONE else View.VISIBLE
        holder.group.visibility = actionsVisibility
        holder.split.visibility = actionsVisibility
        holder.floating.visibility = actionsVisibility
        holder.release.visibility = actionsVisibility
        holder.pin.visibility = actionsVisibility
        holder.close.visibility = actionsVisibility
        holder.itemView.setOnClickListener {
            if (item.selectionMode) onToggleSelection(tab) else onSelect(tab)
        }
        holder.group.setOnClickListener { onGroup(tab) }
        holder.split.setOnClickListener { onSplit(tab) }
        holder.floating.setOnClickListener { onFloat(tab) }
        holder.pin.text = if (item.isPinned) "取消固定" else "固定"
        holder.pin.setTextColor(
            if (item.isPinned) Color.rgb(111, 211, 182) else Color.rgb(174, 188, 187)
        )
        holder.pin.setOnClickListener { onTogglePin(tab) }
        holder.release.text = if (item.isDiscarded) "未加载" else "释放"
        holder.release.isEnabled = !item.isDiscarded
        holder.release.setTextColor(
            if (item.isDiscarded) Color.rgb(126, 138, 139) else Color.rgb(111, 211, 182)
        )
        val shouldShowRelease = item.isDiscarded ||
            (!item.isCurrent && !item.isSplitPane && !item.isFloating)
        holder.release.visibility = if (!item.selectionMode && shouldShowRelease) {
            View.VISIBLE
        } else {
            View.GONE
        }
        holder.release.setOnClickListener {
            if (!item.isDiscarded) onRelease(tab)
        }
        holder.close.setOnClickListener { onClose(tab) }
    }

    private fun hostLabel(url: String): String =
        runCatching { android.net.Uri.parse(url).host.orEmpty() }.getOrDefault("")

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val preview: ImageView = view.findViewById(R.id.tab_preview)
        val dragHandle: TextView = view.findViewById(R.id.tab_drag_handle)
        val selected: TextView = view.findViewById(R.id.tab_selected)
        val previewPlaceholder: TextView = view.findViewById(R.id.tab_preview_placeholder)
        val state: TextView = view.findViewById(R.id.tab_state)
        val title: TextView = view.findViewById(R.id.tab_title)
        val favicon: ImageView = view.findViewById(R.id.tab_favicon)
        val url: TextView = view.findViewById(R.id.tab_url)
        val group: TextView = view.findViewById(R.id.tab_group)
        val split: TextView = view.findViewById(R.id.tab_split)
        val floating: TextView = view.findViewById(R.id.tab_float)
        val release: TextView = view.findViewById(R.id.tab_release)
        val pin: TextView = view.findViewById(R.id.tab_pin)
        val close: TextView = view.findViewById(R.id.tab_close)
    }
}
