package com.kushan.browser.navigation

import android.content.Intent
import com.kushan.browser.Util

/** Converts Android share/view intents into a validated HTTP(S) navigation target. */
object IncomingShareHandler {
    private val urlPattern = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

    fun extractUrl(source: Intent?): String? {
        if (source == null) return null

        source.getStringExtra("url")
            ?.trim()
            ?.takeIf { Util.isHttp(it) }
            ?.let { return it }

        if (Intent.ACTION_VIEW == source.action) {
            source.dataString?.trim()?.takeIf(Util::isHttp)?.let { return it }
        }

        if (source.action == Intent.ACTION_SEND ||
            source.action == Intent.ACTION_SEND_MULTIPLE
        ) {
            val sharedText = source.getCharSequenceExtra(Intent.EXTRA_TEXT)
                ?.toString()
                .orEmpty()
            val match = urlPattern.find(sharedText)
                ?.value
                ?.trimEnd('.', ',', ';', ')', ']', '}', '，', '。', '；')
            if (!match.isNullOrBlank() && Util.isHttp(match)) return match
        }
        return null
    }
}
