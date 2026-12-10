package com.kushan.core.model

/** 窗格里一次「发送 / 收取」的状态，用于界面上的小字提示。 */
enum class PaneStatus {
    IDLE,
    SENDING,
    WAITING,
    COLLECTING,
    DONE,
    FAILED;

    val isBusy: Boolean get() = this == SENDING || this == WAITING || this == COLLECTING

    fun label(): String = when (this) {
        IDLE -> ""
        SENDING -> "发送中"
        WAITING -> "生成中"
        COLLECTING -> "收取中"
        DONE -> "已回传"
        FAILED -> "失败"
    }
}
