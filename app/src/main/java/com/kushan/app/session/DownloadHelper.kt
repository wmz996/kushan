package com.kushan.app.session

import android.app.Activity
import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.URLUtil
import java.io.File
import java.io.FileOutputStream

/**
 * 下载落地处。
 *
 * 三种来源分开处理：
 * - http/https：交给系统 DownloadManager，进度和通知都由系统管
 * - data: URL：本地解码后写进「下载/Kushan」
 * - blob:：WebView 拿不到内容，由页面 fetch 成 data URL 再走上一行
 *
 * 文件名统一清洗，避免 ../ 这类路径穿越。
 */
object DownloadHelper {

    private const val MAX_BYTES = 48 * 1024 * 1024

    fun enqueue(
        activity: Activity,
        url: String,
        userAgent: String,
        contentDisposition: String,
        mime: String
    ): String {
        if (url.startsWith("data:")) return saveDataUrl(activity, "", mime, url)
        if (!url.startsWith("http")) return ""
        return try {
            val name = sanitize(URLUtil.guessFileName(url, contentDisposition, mime), fallbackMime(mime))
            val request = DownloadManager.Request(Uri.parse(url))
            request.setMimeType(mime)
            if (userAgent.isNotBlank()) request.addRequestHeader("User-Agent", userAgent)
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            request.setAllowedOverMetered(true)
            request.setAllowedOverRoaming(true)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            val manager = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            name
        } catch (e: Exception) {
            ""
        }
    }

    /** 页面桥送来的 data URL，直接落盘，返回文件名。 */
    fun saveDataUrl(context: Context, suggestedName: String, mime: String, dataUrl: String): String {
        val comma = dataUrl.indexOf(',')
        if (comma <= 0) return ""
        val header = dataUrl.substring(5, comma)
        val payload = dataUrl.substring(comma + 1)
        val isBase64 = header.contains("base64", ignoreCase = true)
        val declaredMime = header.substringBefore(';').ifBlank { mime }
        val bytes = try {
            if (isBase64) Base64.decode(payload, Base64.DEFAULT) else Uri.decode(payload).toByteArray()
        } catch (e: Exception) {
            return ""
        }
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return ""
        val name = sanitize(
            suggestedName.ifBlank { "kushan-" + System.currentTimeMillis() },
            fallbackMime(declaredMime)
        )
        return if (writeToDownloads(context, name, declaredMime.ifBlank { "application/octet-stream" }, bytes)) name else ""
    }

    private fun writeToDownloads(context: Context, name: String, mime: String, bytes: ByteArray): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Kushan")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return false
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            } else {
                // Android 9 及以下不申请存储权限，直接落到应用自己的下载目录
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                if (!dir.exists() && !dir.mkdirs()) return false
                val file = File(dir, name)
                FileOutputStream(file).use { it.write(bytes) }
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun sanitize(name: String, fallbackExt: String): String {
        var clean = name.replace(Regex("[/\\\\:*?\"<>|]"), "_").trim().trim('.')
        if (clean.isEmpty()) clean = "kushan-" + System.currentTimeMillis()
        if (clean.length > 96) {
            val dot = clean.lastIndexOf('.')
            clean = if (dot > 0) clean.substring(0, 90) + clean.substring(dot) else clean.take(96)
        }
        return if (clean.contains('.')) clean else clean + fallbackExt
    }

    private fun fallbackMime(mime: String): String = when {
        mime.contains("pdf", true) -> ".pdf"
        mime.startsWith("image/png") -> ".png"
        mime.startsWith("image/jpeg") -> ".jpg"
        mime.startsWith("image/webp") -> ".webp"
        mime.startsWith("image/") -> ".png"
        mime.startsWith("audio/") -> ".mp3"
        mime.startsWith("video/") -> ".mp4"
        mime.contains("zip", true) -> ".zip"
        mime.startsWith("text/csv") -> ".csv"
        mime.startsWith("text/") -> ".txt"
        else -> ".bin"
    }
}
