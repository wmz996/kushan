package com.kushan.browser

import android.content.Intent
import android.net.Uri

/**
 * Applies the browser's external-scheme policy.
 * HTTP(S) and file URLs remain inside WebView; other schemes are delegated to Android.
 */
class NavigationController(
    private val launchExternal: (Intent) -> Unit
) {
    fun shouldOverride(url: String?): Boolean {
        val target = url ?: return false
        if (Util.isHttp(target) || target.startsWith("file:")) return false

        if (target.startsWith("intent:")) {
            try {
                launchExternal(Intent.parseUri(target, Intent.URI_INTENT_SCHEME))
                return true
            } catch (_: Exception) {
                // Fall through to a normal ACTION_VIEW attempt.
            }
        }

        return try {
            launchExternal(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
            true
        } catch (_: Exception) {
            // Prevent WebView from attempting to navigate to an unsupported scheme.
            true
        }
    }
}
