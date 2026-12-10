package com.kushan.app.ui

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import com.kushan.ai.SiteAdapter
import com.kushan.ai.Sites

/**
 * 新标签页：搜索框 + 常用站点。
 * 用原生控件画，比塞一个本地 HTML 更快，也不会和 WebView 生命周期纠缠。
 */
class StartPage(
    context: Context,
    private val onSearch: (String) -> Unit,
    private val onOpen: (String) -> Unit,
    private val onMore: () -> Unit
) : LinearLayout(context) {

    private val d: (Int) -> Int = { context.dp(it) }

    init {
        orientation = VERTICAL
        setBackgroundColor(Palette.bg)
        setPadding(d(20), d(24), d(20), d(18))

        addView(
            context.textView("枯山", 19f, Palette.text, true).apply {
                letterSpacing = 0.12f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            },
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
        addView(
            context.textView("多窗格 AI 工作台", 11f, Palette.textDim).apply { setPadding(0, d(4), 0, d(18)) },
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )

        val box = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = context.roundBg(Palette.surface2, 12, Palette.line, 1)
            setPadding(d(12), 0, d(6), 0)
        }
        box.addView(context.iconView(com.kushan.browser.R.drawable.ic_search, 16, Palette.textDim).apply {
            layoutParams = LinearLayout.LayoutParams(d(22), d(22))
            setPadding(0, 0, 0, 0)
        })
        val input = EditText(context).apply {
            isSingleLine = true
            maxLines = 1
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(Palette.text)
            setHintTextColor(Palette.textDim)
            hint = "搜索或输入网址"
            background = null
            setPadding(d(8), 0, d(8), 0)
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, actionId, _ ->
                val text = text?.toString().orEmpty().trim()
                if (actionId == EditorInfo.IME_ACTION_SEARCH && text.isNotEmpty()) {
                    onSearch(text)
                    true
                } else false
            }
        }
        box.addView(input, LinearLayout.LayoutParams(0, d(44), 1f))
        box.addView(context.textView("搜索", 12f, Palette.bg, true).apply {
            gravity = Gravity.CENTER
            background = context.roundBg(Palette.accent, 9)
            isClickable = true
            setPadding(d(14), d(7), d(14), d(7))
            setOnClickListener {
                val text = input.text?.toString().orEmpty().trim()
                if (text.isNotEmpty()) onSearch(text)
            }
        })
        addView(box, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        addView(
            context.textView("常用", 10f, Palette.textDim).apply { setPadding(d(2), d(20), 0, d(10)) },
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )

        val sites = Sites.all.filter { it.homeUrl.isNotBlank() }.take(12)
        var row: LinearLayout? = null
        sites.forEachIndexed { index, site ->
            if (index % 2 == 0) {
                row = LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    setPadding(0, 0, 0, d(8))
                }
                addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            }
            val chip = siteChip(site)
            row?.addView(chip, LinearLayout.LayoutParams(0, d(46), 1f).apply {
                if (index % 2 == 0) marginEnd = d(8)
            })
        }

        addView(
            context.textView("更多站点与设置", 11f, Palette.accent).apply {
                setPadding(d(2), d(10), 0, d(6))
                isClickable = true
                setOnClickListener { onMore() }
            },
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )

        addView(View(context), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(
            context.textView("长按链接或图片可下载、分享；地址栏右侧可开阅读模式", 10f, Palette.textDim),
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
    }

    private fun siteChip(site: SiteAdapter): LinearLayout =
        LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = context.roundBg(Palette.surface, 11, Palette.line, 1)
            setPadding(d(11), d(6), d(11), d(6))
            isClickable = true
            setOnClickListener { onOpen(site.homeUrl) }
            addView(View(context).apply { background = context.roundBg(site.color, 5) },
                LinearLayout.LayoutParams(d(8), d(8)).apply { marginEnd = d(9) })
            addView(context.textView(site.name, 12f, Palette.text, true).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }

    /** 淡出空态用的包装：外面再套一层滚动，键盘弹出也能看到站点。 */
    fun asScrollable(): ScrollView = ScrollView(context).apply {
        setBackgroundColor(Palette.bg)
        isFillViewport = true
        addView(this@StartPage, android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT))
    }
}
