package com.kushan.browser

import com.kushan.browser.tabs.TabReleasePolicy
import com.kushan.browser.tabs.TabReleaseResult
import org.junit.Assert.assertEquals
import org.junit.Test

class TabReleasePolicyTest {

    @Test
    fun currentTabIsProtectedBeforeDiscardedStateIsChecked() {
        assertEquals(
            TabReleaseResult.CURRENT_OR_VISIBLE,
            TabReleasePolicy.evaluate(
                tabId = 4,
                currentTabId = 4,
                visibleTabIds = emptySet(),
                isDiscarded = true,
                hasLiveWebView = false
            )
        )
    }

    @Test
    fun everyVisibleWorkspaceTabIsProtected() {
        assertEquals(
            TabReleaseResult.CURRENT_OR_VISIBLE,
            TabReleasePolicy.evaluate(
                tabId = 9,
                currentTabId = 4,
                visibleTabIds = setOf(4, 9),
                isDiscarded = false,
                hasLiveWebView = true
            )
        )
    }

    @Test
    fun alreadyDiscardedBackgroundTabIsIdempotent() {
        assertEquals(
            TabReleaseResult.ALREADY_RELEASED,
            TabReleasePolicy.evaluate(
                tabId = 9,
                currentTabId = 4,
                visibleTabIds = setOf(4),
                isDiscarded = true,
                hasLiveWebView = false
            )
        )
    }

    @Test
    fun missingRuntimeInstanceIsReportedAsAlreadyReleased() {
        assertEquals(
            TabReleaseResult.ALREADY_RELEASED,
            TabReleasePolicy.evaluate(
                tabId = 9,
                currentTabId = 4,
                visibleTabIds = setOf(4),
                isDiscarded = false,
                hasLiveWebView = false
            )
        )
    }

    @Test
    fun liveBackgroundTabCanBeReleased() {
        assertEquals(
            TabReleaseResult.RELEASED,
            TabReleasePolicy.evaluate(
                tabId = 9,
                currentTabId = 4,
                visibleTabIds = setOf(4),
                isDiscarded = false,
                hasLiveWebView = true
            )
        )
    }
}
