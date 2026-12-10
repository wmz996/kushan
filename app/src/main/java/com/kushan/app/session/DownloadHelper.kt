package com.kushan.app.session

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.URLUtil

object DownloadHelper {

    /** 交给系统下载器，返回猜测的文件名，失败返回空串。 */
    fun enqueue(
        activity: Activity,
        url: String,
        userAgent: String,
        contentDisposition: String,
        mime: String
    ): String {
        if (!url.startsWith("http")) return ""
        return try {
            val name = URLUtil.guessFileName(url, contentDisposition, mime)
            val request = DownloadManager.Request(Uri.parse(url))
            request.setMimeType(mime)
            request.addRequestHeader("User-Agent", userAgent)
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            val manager = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            name
        } catch (e: Exception) {
            ""
        }
    }
}
