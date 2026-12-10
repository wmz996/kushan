package com.kushan.browser.ui.tabs

import android.graphics.Bitmap
import android.util.LruCache

/**
 * Small in-memory favicon cache for tab cards.
 * Icons are scaled for the compact title row and are never persisted.
 */
class TabFaviconCache(
    maxBytes: Int = 512 * 1024,
    private val targetSize: Int = 48
) {
    private val cache = object : LruCache<Int, Bitmap>(maxBytes) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }

    operator fun get(tabId: Int): Bitmap? = cache.get(tabId)

    fun put(tabId: Int, source: Bitmap?): Boolean {
        if (source == null || source.isRecycled || targetSize <= 0) return false
        val favicon = runCatching {
            Bitmap.createScaledBitmap(source, targetSize, targetSize, true)
        }.getOrNull() ?: return false
        cache.put(tabId, favicon)
        return true
    }

    fun remove(tabId: Int) {
        cache.remove(tabId)
    }

    fun clear() {
        cache.evictAll()
    }
}
