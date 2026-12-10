package com.kushan.browser.navigation

/**
 * Resolves text entered in the address bar into either a URL-like target or a
 * search URL. It owns no Activity, WebView, or browser session state.
 */
class AddressInputResolver(
    private val searchEngine: () -> String,
    private val encodeQuery: (String) -> String
) {
    fun resolve(input: String): String? {
        val query = input.trim()
        if (query.isEmpty()) return null
        return if (looksLikeUrl(query)) query else searchUrl(query)
    }

    fun looksLikeUrl(value: String): Boolean {
        if (SCHEME_PREFIX.containsMatchIn(value)) return true
        if (LOCALHOST.matches(value)) return true
        if (IPV4_LIKE.matches(value)) return true
        return DOMAIN_LIKE.matches(value) && !value.contains(' ')
    }

    private fun searchUrl(query: String): String {
        val base = when (searchEngine().lowercase()) {
            "baidu" -> BAIDU_SEARCH
            "google" -> GOOGLE_SEARCH
            "ddg" -> DUCKDUCKGO_SEARCH
            else -> BING_SEARCH
        }
        return base + encodeQuery(query)
    }

    private companion object {
        val SCHEME_PREFIX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
        val LOCALHOST = Regex("^localhost(:\\d+)?(/.*)?$", RegexOption.IGNORE_CASE)
        val IPV4_LIKE = Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$")
        val DOMAIN_LIKE = Regex("^[\\w-]+(\\.[\\w-]+)+(/.*|:\\d+.*)?$")

        const val BAIDU_SEARCH = "https://www.baidu.com/s?wd="
        const val GOOGLE_SEARCH = "https://www.google.com/search?q="
        const val DUCKDUCKGO_SEARCH = "https://duckduckgo.com/?q="
        const val BING_SEARCH = "https://www.bing.com/search?q="
    }
}
