package com.kushan.browser.privacy

import java.net.URI
import java.util.Locale

/**
 * Normalizes a WebView origin and allows only HTTPS plus plain-HTTP loopback.
 * Credentials, paths, queries and fragments are not part of a valid origin here.
 */
object SiteOriginPolicy {
    fun normalizeSecureOrigin(originValue: String): String? {
        val origin = runCatching { URI(originValue) }.getOrNull() ?: return null
        val scheme = origin.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = origin.host?.lowercase(Locale.ROOT) ?: return null
        val isLoopback = host in setOf("localhost", "127.0.0.1", "::1", "[::1]")
        val isSecure = scheme == "https" || (scheme == "http" && isLoopback)

        if (!isSecure || origin.rawUserInfo != null ||
            origin.rawQuery != null || origin.rawFragment != null ||
            origin.rawPath !in setOf(null, "", "/")
        ) {
            return null
        }

        return "${scheme}://${host}" + if (origin.port >= 0) ":${origin.port}" else ""
    }
}
