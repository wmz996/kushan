package com.kushan.app.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.kushan.ai.Sites
import com.kushan.core.model.Tab
import com.kushan.core.util.Urls

/**
 * Vivaldi 式的横向标签条：所有标签排一行，当前窗格里的标签高亮。
 *
 * 点一下：换进当前窗格（已经在别的窗格就跳过去）
 * 长按：菜单（新窗格打开 / 复制链接 / 分享 / 关闭）
 * 右侧 ＋：新标签
 */
class TabStrip(context: Context) : HorizontalScrollView(context) {

    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(6), context.dp(4), context.dp(6), context.dp(4))
    }

    private val d: (Int) -> Int = { context.dp(it) }

    var onSelect: ((Tab) -> Unit)? = null
    var onLongPress: ((Tab, View) -> Unit)? = null
    var onClose: ((Tab) -> Unit)? = null
    var onNewTab: (() -> Unit)? = null

    init {
        isHorizontalScrollBarEnabled = false
        setBackgroundColor(Palette.surface)
        addView(row, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    fun render(tabs: List<Tab>, activeIds: Set<String>, focusedId: String) {
        row.removeAllViews()
        tabs.forEach { tab ->
            row.addView(chip(tab, activeIds.contains(tab.id), tab.id == focusedId))
        }
        row.addView(plusChip())
    }

    private fun chip(tab: Tab, shown: Boolean, focused: Boolean): LinearLayout {
        val adapter = Sites.find(tab.url)
        val label = when {
            tab.title.isNotBlank() -> tab.title
            tab.url.isNotBlank() -> Urls.hostOrTitle(tab.url)
            else -> "新标签"
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = context.roundBg(
                when {
                    focused -> Palette.accentSoft
                    shown -> Palette.surface2
                    else -> Palette.surface
                },
                9,
                when {
                    focused -> Palette.accentDim
                    else -> Palette.line
                },
                1
            )
            setPadding(d(8), 0, d(4), 0)
            isClickable = true
            isFocusable = true
            setOnClickListener { onSelect?.invoke(tab) }
            setOnLongClickListener {
                onLongPress?.invoke(tab, this)
                true
            }
        }
        container.addView(
            View(context).apply {
                background = context.roundBg(if (tab.url.isBlank()) Palette.line else adapter.color, 4)
            },
            LinearLayout.LayoutParams(d(7), d(7)).apply { marginEnd = d(7) }
        )
        container.addView(
            context.textView(label, 11f, if (focused) Palette.text else Palette.textDim, focused).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                maxWidth = d(132)
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        container.addView(
            context.smallIcon(com.kushan.browser.R.drawable.ic_close, 12, Palette.textDim) { onClose?.invoke(tab) },
            LinearLayout.LayoutParams(d(26), d(26)).apply { marginStart = d(2) }
        )
        return container.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                d(32)
            ).apply { marginEnd = d(5) }
        }
    }

    private fun plusChip(): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = context.roundBg(Palette.surface2, 9, Palette.line, 1)
            isClickable = true
            setOnClickListener { onNewTab?.invoke() }
            addView(context.smallIcon(com.kushan.browser.R.drawable.ic_add, 15, Palette.textDim),
                LinearLayout.LayoutParams(d(30), d(30)))
            layoutParams = LinearLayout.LayoutParams(d(34), d(32))
        }

    /** 让当前标签可见，切换后不至于找不到。 */
    fun scrollToEnd() {
        post { fullScroll(View.FOCUS_RIGHT) }
    }
}
