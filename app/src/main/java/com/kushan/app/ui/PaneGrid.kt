package com.kushan.app.ui

import android.content.Context
import android.view.View
import android.view.ViewGroup
import kotlin.math.max

/**
 * 窗格容器：1 / 2 / 4 三种排布，手动测量保证每个窗格严格等分。
 * 2 个窗格时上下排（手机上宽度更够用），4 个时 2×2。
 */
class PaneGrid(context: Context) : ViewGroup(context) {

    private val cells = ArrayList<PaneCell>()
    private var shown = 1

    init {
        setPadding(context.dp(3), context.dp(3), context.dp(3), context.dp(3))
        setBackgroundColor(Palette.bg)
    }

    fun setPaneCount(count: Int) {
        val target = count.coerceIn(1, 4)
        while (cells.size < target) {
            val cell = PaneCell(context, cells.size)
            addView(cell)
            cells.add(cell)
        }
        shown = target
        cells.forEachIndexed { index, cell ->
            cell.visibility = if (index < shown) View.VISIBLE else View.GONE
        }
        requestLayout()
    }

    fun cell(index: Int): PaneCell? = cells.getOrNull(index)

    fun visibleCount(): Int = shown

    private fun columns(): Int = if (shown <= 2) 1 else 2

    private fun rows(): Int = if (shown <= 2) shown else 2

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

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val gap = context.dp(3)
        val cols = columns()
        val cellW = if (cols == 1) {
            width - paddingLeft - paddingRight - gap * 2
        } else {
            (width - paddingLeft - paddingRight - gap * 3) / 2
        }
        val rows = rows()
        val cellH = if (rows == 1) {
            height - paddingTop - paddingBottom - gap * 2
        } else {
            (height - paddingTop - paddingBottom - gap * 3) / 2
        }
        for (i in 0 until shown) {
            val col = i % cols
            val row = i / cols
            val left = paddingLeft + gap + col * (cellW + gap)
            val top = paddingTop + gap + row * (cellH + gap)
            cells[i].layout(left, top, left + cellW, top + cellH)
        }
    }
}
