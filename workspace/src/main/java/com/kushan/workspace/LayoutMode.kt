package com.kushan.workspace

/** 窗格数量只有这三种，界面上的 1 / 2 / 4 直接对应。 */
enum class LayoutMode(val panes: Int) {
    ONE(1),
    TWO(2),
    FOUR(4);

    companion object {
        fun fromCount(count: Int): LayoutMode = when {
            count <= 1 -> ONE
            count == 2 -> TWO
            else -> FOUR
        }

        fun fromPanes(panes: Int): LayoutMode = when (panes) {
            1 -> ONE
            2 -> TWO
            else -> FOUR
        }
    }
}
