package com.kushan.core.model

/** 从某个窗格收回来的一段回复。 */
data class CollectedReply(
    val id: String,
    val site: String,
    val title: String,
    val url: String,
    val text: String,
    val createdAt: Long,
    val approximate: Boolean = false
) {
    fun toMarkdown(index: Int): String {
        val time = com.kushan.core.util.Time.hhmm(createdAt)
        val note = if (approximate) "\n> 近似抓取，建议人工核对" else ""
        return buildString {
            append("## ").append(index).append(". ").append(site).append(" · ").append(time).append('\n')
            if (url.isNotBlank()) append(url).append('\n')
            append('\n').append(text.trim()).append('\n').append(note).append('\n')
        }
    }
}
