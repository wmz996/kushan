package com.kushan.workspace

/**
 * 窗格排布。1 / 2 / 4 / 6 对应界面上的四个按钮；
 * 6 个时是 2 列 × 3 行，够把常见几家模型同时摆开。
 */
enum class LayoutMode(val panes: Int) {
    ONE(1),
    TWO(2),
    FOUR(4),
    SIX(6);

    companion object {
        val counts: List<Int> = listOf(1, 2, 4, 6)

        fun fromPanes(panes: Int): LayoutMode = when (panes) {
            1 -> ONE
            2 -> TWO
            6 -> SIX
            else -> FOUR
        }

        fun fromCount(count: Int): LayoutMode = fromPanes(count)
    }
}
