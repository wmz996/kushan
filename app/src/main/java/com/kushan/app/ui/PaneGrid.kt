package com.kushan.app.ui

import android.content.Context
import android.view.View
import android.view.ViewGroup
import kotlin.math.ceil
import kotlin.math.max

/**
 * 窗格容器：1 / 2 / 4 / 6 个窗格，等分排布。
 *
 * - 1、2 个：单列上下排，手机上宽度够用
 * - 3 个以上：两列，行数按 ceil(n / 2)
 * - 单窗格放大：只显示指定窗格并铺满
 */
class PaneGrid(context: Context) : ViewGroup(context) {

    private val cells = ArrayList<PaneCell>()
    private var shown = 1
    private var maximized = -1

    init {
        setPadding(context.dp(3), context.dp(3), context.dp(3), context.dp(3))
        setBackgroundColor(Palette.bg)
    }

    fun setPaneCount(count: Int) {
        val target = count.coerceIn(1, 6)
        while (cells.size < target) {
            val cell = PaneCell(context, cells.size)
            addView(cell)
            cells.add(cell)
        }
        shown = target
        if (maximized >= shown) maximized = -1
        syncVisibility()
        requestLayout()
    }

    fun setMaximized(index: Int) {
        maximized = if (index in 0 until shown) index else -1
        syncVisibility()
        requestLayout()
    }

    fun maximizedIndex(): Int = maximized

    private fun syncVisibility() {
        cells.forEachIndexed { index, cell ->
            val visible = index < shown && (maximized < 0 || index == maximized)
            cell.visibility = if (visible) View.VISIBLE else View.GONE
        }
    }

    fun cell(index: Int): PaneCell? = cells.getOrNull(index)

    fun visibleCount(): Int = shown

    private fun columns(): Int = if (shown <= 2) 1 else 2

    private fun rows(): Int = if (maximized >= 0) 1 else ceil(shown.toDouble() / columns()).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val gap = context.dp(3)
        val cols = columns()
        val rows = rows()
        val cellW = max(0, (width - paddingLeft - paddingRight - gap * (cols + 1)) / cols)
        val cellH = max(0, (height - paddingTop - paddingBottom - gap * (rows + 1)) / rows)
        for (i in 0 until shown) {
            cells[i].measure(
                MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY)
            )
        }
        setMeasuredDimension(width, height)
    }

    private fun fullWidth(): Int = width - paddingLeft - paddingRight - context.dp(3) * 2

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val gap = context.dp(3)
        if (maximized >= 0) {
            val cell = cells.getOrNull(maximized) ?: return
            cell.layout(
                paddingLeft + gap,
                paddingTop + gap,
                width - paddingRight - gap,
                height - paddingBottom - gap
            )
            return
        }
        val cols = columns()
        val rows = rows()
        val cellW = (width - paddingLeft - paddingRight - gap * (cols + 1)) / cols
        val cellH = (height - paddingTop - paddingBottom - gap * (rows + 1)) / rows
        for (i in 0 until shown) {
            val col = i % cols
            val row = i / cols
            val inRow = minOf(cols, shown - row * cols)
            val width = if (inRow == 1) fullWidth() else cellW
            val left = paddingLeft + gap + col * (cellW + gap)
            val top = paddingTop + gap + row * (cellH + gap)
            cells[i].layout(left, top, left + width, top + cellH)
        }
    }
}
