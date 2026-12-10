package com.kushan.core.util

import java.net.URI
import java.net.URLEncoder

/**
 * 地址栏输入解析。纯函数，不依赖 Android，方便单测。
 */
object Urls {

    private val HOST_LIKE = Regex("^[a-zA-Z0-9][a-zA-Z0-9.-]*\\.[a-zA-Z]{2,}(:\\d+)?(/.*)?$")
    private val BARE_HOST = Regex("^[a-zA-Z0-9-]+(:\\d+)?(/.*)?$")

    fun searchUrl(engine: String, query: String): String {
        val q = URLEncoder.encode(query, "UTF-8")
        return when (engine) {
            "google" -> "https://www.google.com/search?q=$q"
            "duckduckgo" -> "https://duckduckgo.com/?q=$q"
            "baidu" -> "https://www.baidu.com/s?wd=$q"
            else -> "https://www.bing.com/search?q=$q"
        }
    }

    /** 用户输入 → 可加载的地址。空串保持空串。 */
    fun toUrlOrSearch(input: String, engine: String = "bing"): String {
        val text = input.trim()
        if (text.isEmpty()) return ""
        val lower = text.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) return text
        if (lower.startsWith("about:") || lower.startsWith("data:") || lower.startsWith("file:")) return text
        if (text.contains(" ")) return searchUrl(engine, text)
        if (HOST_LIKE.matches(text)) return "https://$text"
        if (text.startsWith("localhost") || BARE_HOST.matches(text) && text.contains(":")) {
            return "http://$text"
        }
        return searchUrl(engine, text)
    }

    fun host(url: String): String {
        if (url.isBlank()) return ""
        return try {
            URI(url).host ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    fun hostOrTitle(url: String): String {
        val h = host(url)
        return if (h.isNotEmpty()) h.removePrefix("www.") else url
    }

    fun isHttp(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    /** 用于比较「是不是同一个页面」时去掉锚点。 */
    fun stripFragment(url: String): String = url.substringBefore('#')
}
