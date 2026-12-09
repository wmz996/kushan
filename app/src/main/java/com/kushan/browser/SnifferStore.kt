package com.kushan.browser

class SniffItem(
    val url: String,
    val kind: String,
    var w: Int = 0,
    var h: Int = 0,
    val extra: String = ""
) {
    var size: Long = -1L
    var mime: String = ""
    var checked: Boolean = true
    var probing: Boolean = false

    val isImage: Boolean get() = kind == "image"
    val isMedia: Boolean get() = kind == "video" || kind == "audio"

    fun title(): String {
        val name = Util.fileName(url, Util.extOf(url, mime))
        val label = extra.trim()
        return if (label.isNotEmpty() && isImage) "$name · $label" else name
    }

    fun meta(): String {
        val sb = StringBuilder()
        sb.append(kind.uppercase())
        if (w > 0 && h > 0) sb.append("  ").append(w).append('×').append(h)
        sb.append("  ")
        sb.append(if (probing) "测算中…" else if (size > 0) Util.fmtSize(size) else "大小未知")
        return sb.toString()
    }
}

object SnifferStore {
    var items: MutableList<SniffItem> = mutableListOf()
    var pageUrl: String = ""
    var pageTitle: String = ""
    var reader: ReaderPayload? = null
}

class ReaderPayload(
    val title: String,
    val url: String,
    val html: String,
    val text: String
)
