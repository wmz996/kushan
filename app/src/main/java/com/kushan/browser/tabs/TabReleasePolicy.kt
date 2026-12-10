package com.kushan.browser.tabs

/**
 * Pure release policy for a tab's live WebView.
 *
 * Current and visible tabs take precedence over stale runtime metadata: even if a
 * tab is incorrectly marked as discarded, a tab in use must never be released.
 */
enum class TabReleaseResult {
    RELEASED,
    ALREADY_RELEASED,
    CURRENT_OR_VISIBLE,
    NOT_FOUND
}

object TabReleasePolicy {
    fun evaluate(
        tabId: Int,
        currentTabId: Int?,
        visibleTabIds: Set<Int>,
        isDiscarded: Boolean,
        hasLiveWebView: Boolean
    ): TabReleaseResult {
        if (currentTabId == tabId || tabId in visibleTabIds) {
            return TabReleaseResult.CURRENT_OR_VISIBLE
        }
        if (isDiscarded || !hasLiveWebView) {
            return TabReleaseResult.ALREADY_RELEASED
        }
        return TabReleaseResult.RELEASED
    }
}
