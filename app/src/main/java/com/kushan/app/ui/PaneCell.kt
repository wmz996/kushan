package com.kushan.app.ui

import android.content.Context
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.kushan.core.model.PaneStatus

/**
 * 一个窗格外壳：标题条 + WebView 容器 + 空白占位。
 * 只做展示，不处理业务；点标题条可切换焦点窗格。
 */
class PaneCell(context: Context, var index: Int) : LinearLayout(context) {

    val header: LinearLayout
    val content: FrameLayout
    private val dot: View
    private val titleView: TextView
    private val statusView: TextView
    private val closeView: TextView
    private val emptyHint: TextView

    private val d: (Int) -> Int = { context.dp(it) }

    var onFocusRequest: ((Int) -> Unit)? = null
    var onClose: ((Int) -> Unit)? = null
    var onEmptyClick: ((Int) -> Unit)? = null

    init {
        orientation = VERTICAL
        background = context.roundBg(Palette.surface, 8, Palette.line, 1)
        clipToPadding = true

        header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(d(8), 0, d(2), 0)
            setBackgroundColor(Palette.surface)
        }
        dot = View(context).apply { background = context.roundBg(Palette.textDim, 3) }
        header.addView(dot, LinearLayout.LayoutParams(d(6), d(6)).apply { marginEnd = d(6) })

        titleView = context.textView("", 11f, Palette.text, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        header.addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        statusView = context.textView("", 10f, Palette.textDim).apply { maxLines = 1 }
        header.addView(statusView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = d(6) })

        closeView = context.textView("×", 15f, Palette.textDim).apply {
            gravity = Gravity.CENTER
            setOnClickListener { onClose?.invoke(index) }
        }
        header.addView(closeView, LinearLayout.LayoutParams(d(26), d(26)))

        addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, d(30)))

        content = FrameLayout(context).apply { setBackgroundColor(Palette.bg) }

        emptyHint = context.textView("空白窗格\n点此打开站点", 12f, Palette.textDim).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
            setOnClickListener { onEmptyClick?.invoke(index) }
        }

        // 空态覆盖层放在 content 外面，attach WebView 时清空 content 不会误删
        val body = FrameLayout(context)
        body.addView(content, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        body.addView(emptyHint, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun bind(
        title: String,
        url: String,
        status: PaneStatus,
        detail: String,
        siteColor: Int,
        siteName: String,
        focused: Boolean,
        empty: Boolean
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
            append(status.label())
            if (detail.isNotBlank()) {
                if (status != PaneStatus.IDLE) append(" · ")
                append(detail)
            }
        }
        statusView.text = statusText
        statusView.setTextColor(
            when (status) {
                PaneStatus.FAILED -> Palette.bad
                PaneStatus.DONE -> Palette.accent
                PaneStatus.IDLE -> Palette.textDim
                else -> Palette.accent
            }
        )
        background = context.roundBg(Palette.surface, 8, if (focused) Palette.accentDim else Palette.line, 1)
        emptyHint.visibility = if (empty) View.VISIBLE else View.GONE
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) onFocusRequest?.invoke(index)
        return false
    }
}
