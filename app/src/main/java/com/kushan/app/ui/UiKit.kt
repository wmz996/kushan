package com.kushan.app.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

object Palette {
    const val bg = 0xFF0F1113.toInt()
    const val surface = 0xFF171A1D.toInt()
    const val surface2 = 0xFF202529.toInt()
    const val accent = 0xFF6FD3B6.toInt()
    const val accentDim = 0xFF2E5F52.toInt()
    const val text = 0xFFE8EDEA.toInt()
    const val textDim = 0xFF8C9792.toInt()
    const val line = 0xFF2A3034.toInt()
    const val bad = 0xFFE0685F.toInt()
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
