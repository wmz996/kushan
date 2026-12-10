package com.kushan.app.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.TextView

object Palette {
    const val bg = 0xFF0B0D0F.toInt()
    const val surface = 0xFF14171A.toInt()
    const val surface2 = 0xFF1D2226.toInt()
    const val accent = 0xFF6FD3B6.toInt()
    const val accentDim = 0xFF2C5D50.toInt()
    const val accentSoft = 0xFF16302A.toInt()
    const val text = 0xFFE9EEEC.toInt()
    const val textDim = 0xFF8A958F.toInt()
    const val line = 0xFF262C31.toInt()
    const val bad = 0xFFE0685F.toInt()
    const val warn = 0xFFD8A657.toInt()
}

fun Context.dp(value: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

fun Context.sp(value: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

fun Context.roundBg(fill: Int, radiusDp: Int, stroke: Int? = null, strokeDp: Int = 1): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(dp(strokeDp), stroke)
    }

fun TextView.style(sizeSp: Float, color: Int, medium: Boolean = false) {
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    setTextColor(color)
    typeface = if (medium) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
}

fun Context.textView(text: String, sizeSp: Float, color: Int, medium: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text
        style(sizeSp, color, medium)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
    }

fun Context.hairline(): View = View(this).apply {
    setBackgroundColor(Palette.line)
}

/** 底部小按钮：默认描边，selected 时用强调色填充。 */
fun Context.pillButton(label: String, selected: Boolean = false, onClick: () -> Unit): TextView =
    TextView(this).apply {
        text = label
        style(12f, if (selected) Palette.bg else Palette.text, true)
        gravity = Gravity.CENTER
        setPadding(dp(12), 0, dp(12), 0)
        background = roundBg(if (selected) Palette.accent else Palette.surface2, 8, if (selected) null else Palette.line, 1)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(34)
        ).apply { marginEnd = dp(6) }
    }

fun Context.iconButton(glyph: String, sizeSp: Float = 18f, onClick: () -> Unit): TextView =
    TextView(this).apply {
        text = glyph
        style(sizeSp, Palette.text, false)
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(dp(36), dp(40))
    }

/** 矢量图标按钮：统一 40dp 点击区，图标本体 20dp。 */
fun Context.iconView(res: Int, sizeDp: Int = 20, tint: Int = Palette.text): ImageView =
    ImageView(this).apply {
        setImageResource(res)
        setColorFilter(tint)
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp + 18), dp(sizeDp + 18))
        setPadding(dp(9), dp(9), dp(9), dp(9))
    }

fun Context.toolButton(res: Int, tint: Int = Palette.text, onClick: () -> Unit): ImageView =
    iconView(res, 20, tint).apply {
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

/** 小号图标按钮，用在标签条和窗格标题栏。 */
fun Context.smallIcon(res: Int, sizeDp: Int = 16, tint: Int = Palette.textDim, onClick: (() -> Unit)? = null): ImageView =
    ImageView(this).apply {
        setImageResource(res)
        setColorFilter(tint)
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp + 16), dp(sizeDp + 16))
        setPadding(dp(8), dp(8), dp(8), dp(8))
        if (onClick != null) {
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }
