package com.kushan.browser.navigation

import android.content.Intent
import android.net.Uri
import com.kushan.browser.Util

/**
 * Applies the browser's external-scheme policy.
 * Only HTTP(S) and this app's packaged assets stay inside WebView.
 */
class NavigationController(
    private val launchExternal: (Intent) -> Unit
) {
    fun shouldOverride(url: String?): Boolean {
        val target = url ?: return false
        if (Util.isHttp(target) && !com.kushan.browser.web.LocalAssets.isLocal(target)) {
            return false
        }

        // 内置页面只允许以本地资产源访问，别的 file:// 一律拒绝。
        if (com.kushan.browser.web.LocalAssets.isLocal(target)) return false

        // Never let a website navigate WebView to arbitrary device file:// paths.
        if (target.startsWith("file:", ignoreCase = true)) return true

        if (target.startsWith("intent:", ignoreCase = true)) {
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
