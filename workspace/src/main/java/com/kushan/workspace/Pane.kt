package com.kushan.workspace

import com.kushan.core.model.PaneStatus

/**
 * 一个窗格 = 一个位置 + 当前绑定的标签。
 * 窗格不持有 WebView，只持有 tabId；WebView 由 :web 模块按 tabId 托管。
 */
class Pane(
    var index: Int,
    var tabId: String,
    var status: PaneStatus = PaneStatus.IDLE,
    var detail: String = ""
) {
    fun reset() {
        status = PaneStatus.IDLE
        detail = ""
    }
}
