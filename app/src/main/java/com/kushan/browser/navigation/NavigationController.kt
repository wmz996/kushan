package com.kushan.browser.navigation

import android.content.Intent
import android.net.Uri
import com.kushan.browser.Util

/** Applies the browser's external-scheme policy. */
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
            true
        }
    }
}
