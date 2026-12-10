package com.kushan.browser.ui.tabs

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.LruCache
import android.webkit.WebView

/**
 * Small in-memory preview cache for the tab overview.
 * Thumbnails are derived from existing WebViews; no page is reloaded and no bitmap is persisted.
 */
class TabThumbnailCache(
    maxBytes: Int = 2 * 1024 * 1024,
    private val targetWidth: Int = 320,
    private val targetHeight: Int = 180
) {
    private val cache = object : LruCache<Int, Bitmap>(maxBytes) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }

    operator fun get(tabId: Int): Bitmap? = cache.get(tabId)

    fun capture(tabId: Int, webView: WebView): Boolean {
        if (webView.width <= 0 || webView.height <= 0) return false
        val bitmap = try {
            Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.RGB_565)
        } catch (_: Exception) {
            return false
        }

        return try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.rgb(21, 29, 34))
            val scale = maxOf(
                targetWidth.toFloat() / webView.width,
                targetHeight.toFloat() / webView.height
            )
            val dx = (targetWidth - webView.width * scale) / 2f
            val dy = (targetHeight - webView.height * scale) / 2f
            canvas.translate(dx, dy)
            canvas.scale(scale, scale)
            webView.draw(canvas)
            cache.put(tabId, bitmap)
            true
        } catch (_: Exception) {
            bitmap.recycle()
            false
        }
    }

    fun remove(tabId: Int) {
        cache.remove(tabId)
    }

    fun clear() {
        cache.evictAll()
    }
}
