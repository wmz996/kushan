package com.kushan.browser

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import java.util.Locale

object Util {

    fun fmtSize(bytes: Long): String {
        if (bytes <= 0) return "—"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun host(url: String): String = try {
        Uri.parse(url).host ?: ""
    } catch (e: Exception) {
        ""
    }

    fun fileName(url: String, fallbackExt: String = "bin"): String {
        var name = ""
        try {
            name = Uri.parse(url).lastPathSegment ?: ""
        } catch (e: Exception) {
        }
        name = name.substringBefore('?').substringBefore('#')
        if (name.isBlank()) name = "file_" + System.currentTimeMillis()
        name = name.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(90)
        if (!name.contains('.')) name = "$name.$fallbackExt"
        return name
    }

    fun extOf(url: String, mime: String): String {
        val fromUrl = url.substringBefore('?').substringAfterLast('.', "").lowercase(Locale.US)
        if (fromUrl.length in 2..5 && fromUrl.all { it.isLetterOrDigit() }) return fromUrl
        val fromMime = mime.substringAfter('/', "").lowercase(Locale.US)
        return if (fromMime.isNotBlank() && fromMime.length <= 5) fromMime else "bin"
    }

    fun mimeOf(url: String): String {
        val ext = url.substringBefore('?').substringAfterLast('.', "").lowercase(Locale.US)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    fun isHttp(url: String): Boolean =
        url.startsWith("http://", true) || url.startsWith("https://", true)

    fun stamp(): String {
        val d = java.util.Date()
        return java.text.SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(d)
    }

    fun dp(c: Context, v: Float): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()
}
