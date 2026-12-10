package com.kushan.app.ui

import android.content.Context
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.kushan.core.model.PaneStatus

/**
 * 一个窗格：标题条 + WebView 容器 + 新标签页。
 *
 * 标题条上有站点色点、标题、状态、放大、关闭。
 * 点任意空白处切换焦点；空标签时显示搜索起始页而不是白屏。
 */
class PaneCell(context: Context, var index: Int) : LinearLayout(context) {

    val header: LinearLayout
    val content: FrameLayout
    private val dot: View
    private val titleView: TextView
    private val statusView: TextView
    private val maximizeView: android.widget.ImageView
    private val closeView: android.widget.ImageView
    private var startScroll: View? = null

    private val d: (Int) -> Int = { context.dp(it) }

    var onFocusRequest: ((Int) -> Unit)? = null
    var onClose: ((Int) -> Unit)? = null
    var onMaximize: ((Int) -> Unit)? = null
    var onStartSearch: ((Int, String) -> Unit)? = null
    var onStartPick: ((Int, String) -> Unit)? = null
    var onStartMore: ((Int) -> Unit)? = null

    init {
        orientation = VERTICAL
        background = context.roundBg(Palette.surface, 10, Palette.line, 1)
        clipToPadding = true

        header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(d(9), 0, d(2), 0)
            setBackgroundColor(Palette.surface)
        }
        dot = View(context).apply { background = context.roundBg(Palette.textDim, 3) }
        header.addView(dot, LinearLayout.LayoutParams(d(7), d(7)).apply { marginEnd = d(7) })

        titleView = context.textView("", 11f, Palette.text, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        header.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        statusView = context.textView("", 10f, Palette.textDim).apply { maxLines = 1 }
        header.addView(
            statusView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = d(2) }
        )

        maximizeView = context.smallIcon(com.kushan.browser.R.drawable.ic_maximize, 14, Palette.textDim) {
            onMaximize?.invoke(index)
        }
        header.addView(maximizeView, LinearLayout.LayoutParams(d(28), d(28)))

        closeView = context.smallIcon(com.kushan.browser.R.drawable.ic_close, 14, Palette.textDim) {
            onClose?.invoke(index)
        }
        header.addView(closeView, LinearLayout.LayoutParams(d(28), d(28)))

        addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, d(32)))

        content = FrameLayout(context).apply { setBackgroundColor(Palette.bg) }
        addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun startPage(): View {
        val existing = startScroll
        if (existing != null) return existing
        val page = StartPage(
            context,
            onSearch = { text -> onStartSearch?.invoke(index, text) },
            onOpen = { url -> onStartPick?.invoke(index, url) },
            onMore = { onStartMore?.invoke(index) }
        )
        val wrapper = page.asScrollable()
        addView(wrapper, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        startScroll = wrapper
        return wrapper
    }

    fun bind(
        title: String,
        url: String,
        status: PaneStatus,
        detail: String,
        siteColor: Int,
        siteName: String,
        focused: Boolean,
        empty: Boolean,
        maximized: Boolean
    ) {
        val label = when {
            title.isNotBlank() -> title
            url.isNotBlank() -> com.kushan.core.util.Urls.hostOrTitle(url)
            else -> "新标签"
        }
        titleView.text = label
        (dot.background as? android.graphics.drawable.GradientDrawable)?.setColor(
            if (url.isBlank()) Palette.line else siteColor
        )
        dot.contentDescription = siteName
        val statusText = buildString {
            if (status != PaneStatus.IDLE) {
                append(status.label())
                if (detail.isNotBlank()) append(" · ").append(detail)
            } else if (detail.isNotBlank()) {
                append(detail)
            }
        }
        statusView.text = statusText
        statusView.visibility = if (statusText.isBlank()) View.GONE else View.VISIBLE
        statusView.setTextColor(
            when (status) {
                PaneStatus.FAILED -> Palette.bad
                PaneStatus.DONE -> Palette.accent
                PaneStatus.IDLE -> Palette.textDim
                else -> Palette.accent
            }
        )
        background = context.roundBg(
            Palette.surface,
            10,
            if (focused) Palette.accentDim else Palette.line,
            if (focused) 1 else 1
        )
        maximizeView.setImageResource(
            if (maximized) com.kushan.browser.R.drawable.ic_restore
            else com.kushan.browser.R.drawable.ic_maximize
        )
        val page = startPage()
        page.visibility = if (empty) View.VISIBLE else View.GONE
        content.visibility = if (empty) View.GONE else View.VISIBLE
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) onFocusRequest?.invoke(index)
        return false
    }
}
