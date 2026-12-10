package com.kushan.browser.ui.tabs

import android.webkit.WebView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kushan.browser.tabs.Tab

/**
 * Schedules lightweight previews only for tab cards currently visible on screen.
 *
 * This class owns preview timing and cancellation. It never navigates or recreates a
 * WebView; the caller supplies a read-only lookup for already-live page instances.
 */
class TabThumbnailScheduler(
    private val recyclerView: RecyclerView,
    private val adapter: () -> TabOverviewAdapter,
    private val cache: TabThumbnailCache = TabThumbnailCache(),
    private val filteredTabs: () -> List<Tab>,
    private val currentQuery: () -> String,
    private val getLiveWebView: (Tab) -> WebView?,
    private val canCapture: () -> Boolean,
    private val onCaptured: () -> Unit
) {
    private var generation: Long = 0

    operator fun get(tabId: Int) = cache[tabId]

    fun remove(tabId: Int) {
        generation += 1
        cache.remove(tabId)
    }

    fun clear() {
        generation += 1
        cache.clear()
    }

    /** Invalidates pending work, for example when the overview is hidden or loses focus. */
    fun cancel() {
        generation += 1
    }

    /** Starts a fresh pass over the cards currently visible in the filtered list. */
    fun schedule() {
        val requestGeneration = ++generation
        val query = currentQuery()
        val snapshot = visibleTabs()
        if (snapshot.isEmpty()) return
        recyclerView.post {
            captureNext(0, snapshot, query, requestGeneration)
        }
    }

    private fun visibleTabs(): List<Tab> {
        val visibleAdapter = adapter()
        val layout = recyclerView.layoutManager as? LinearLayoutManager
            ?: return filteredTabs().take(3)
        val first = layout.findFirstVisibleItemPosition()
        val last = layout.findLastVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION || last == RecyclerView.NO_POSITION) {
            return filteredTabs().take(3)
        }
        return visibleAdapter.tabsBetweenPositions(first, last)
    }

    private fun captureNext(
        index: Int,
        snapshot: List<Tab>,
        expectedQuery: String,
        requestGeneration: Long
    ) {
        if (!isCurrentRequest(requestGeneration, expectedQuery) || index >= snapshot.size) return

        val tab = snapshot[index]
        if (tab.isDiscarded || cache[tab.id] != null) {
            recyclerView.post {
                captureNext(index + 1, snapshot, expectedQuery, requestGeneration)
            }
            return
        }

        val webView = getLiveWebView(tab)
        if (webView == null) {
            recyclerView.post {
                captureNext(index + 1, snapshot, expectedQuery, requestGeneration)
            }
            return
        }

        webView.post {
            if (
                isCurrentRequest(requestGeneration, expectedQuery) &&
                filteredTabs().any { it.id == tab.id } &&
                cache[tab.id] == null
            ) {
                if (cache.capture(tab.id, webView)) onCaptured()
            }
            recyclerView.post {
                captureNext(index + 1, snapshot, expectedQuery, requestGeneration)
            }
        }
    }

    private fun isCurrentRequest(requestGeneration: Long, expectedQuery: String): Boolean =
        requestGeneration == generation &&
            canCapture() &&
            expectedQuery == currentQuery()
}
