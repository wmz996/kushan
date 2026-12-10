package com.kushan.core.model

/** 一个标签页。url 只保存可序列化的地址，WebView 本身由 :web 模块托管。 */
data class Tab(
    val id: String,
    val url: String = "",
    val title: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    val isEmptyPage: Boolean get() = url.isBlank() || url == ABOUT_BLANK

    companion object {
        const val ABOUT_BLANK = "about:blank"
    }
}
