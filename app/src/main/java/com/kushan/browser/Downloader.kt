package com.kushan.browser

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.CookieManager
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object Downloader {

    private val pool = Executors.newFixedThreadPool(4)

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Follow redirects manually so CookieManager cookies are fetched again for each
     * destination host. Never forward a source site's Cookie header to another host.
     */
    private fun executeWithSafeRedirects(
        initialUrl: String,
        buildRequest: (String) -> Request
    ): okhttp3.Response {
        var current = initialUrl
        repeat(10) {
            val response = client.newCall(buildRequest(current)).execute()
            val location = response.header("Location")
            if (response.code !in setOf(301, 302, 303, 307, 308) || location.isNullOrBlank()) {
                return response
            }
            val next = response.request.url.resolve(location)
            response.close()
            if (next == null || next.scheme !in setOf("http", "https") ||
                (response.request.url.scheme == "https" && next.scheme != "https")) {
                throw java.io.IOException("Unsafe redirect target")
            }
            current = next.toString()
        }
        throw java.io.IOException("Too many redirects")
    }

    fun request(url: String): Request {
        val b = Request.Builder()
            .url(url)
            .header("User-Agent", Web.UA_DESKTOP)
            .header("Accept", "*/*")
        val cookie = try {
            CookieManager.getInstance().getCookie(url)
        } catch (e: Exception) {
            null
        }
        if (!cookie.isNullOrBlank()) b.header("Cookie", cookie)
        return b.build()
    }

    /** 返回 (字节数, mime)。先用 HEAD，服务器不给长度就发 Range 请求读总长度 */
    fun probe(url: String): Pair<Long, String> {
        var mime = ""
        try {
            executeWithSafeRedirects(url) { target ->
                Request.Builder()
                    .url(target)
                    .head()
                    .header("User-Agent", Web.UA_DESKTOP)
                    .build()
            }.use { r ->
                mime = r.header("Content-Type") ?: ""
                val len = r.header("Content-Length")?.toLongOrNull() ?: -1L
                if (len > 0) return Pair(len, mime)
            }
        } catch (e: Exception) {
        }
        try {
            executeWithSafeRedirects(url) { target ->
                request(target).newBuilder().header("Range", "bytes=0-1").build()
            }.use { r ->
                if (mime.isBlank()) mime = r.header("Content-Type") ?: ""
                val cr = r.header("Content-Range")
                if (cr != null && cr.contains('/')) {
                    val total = cr.substringAfterLast('/').trim().toLongOrNull() ?: -1L
                    if (total > 0) return Pair(total, mime)
                }
                val len = r.header("Content-Length")?.toLongOrNull() ?: -1L
                if (len > 0) return Pair(len, mime)
            }
        } catch (e: Exception) {
        }
        return Pair(-1L, mime)
    }

    fun probeAsync(url: String, cb: (Long, String) -> Unit) {
        pool.execute {
            val p = probe(url)
            android.os.Handler(android.os.Looper.getMainLooper()).post { cb(p.first, p.second) }
        }
    }

    data class Saved(val name: String, val where: String, val uri: String = "")

    /** 写文件：优先写进用户选过的保存目录，否则退回系统下载目录 */
    fun write(ctx: Context, rawName: String, mime: String, writer: (OutputStream) -> Unit): Saved? {
        val tree = Prefs.saveTree
        if (tree.isNotBlank()) {
            var name = rawName
            for (attempt in 0..1) {
                try {
                    val treeUri = Uri.parse(tree)
                    val parent = DocumentsContract.buildDocumentUriUsingTree(
                        treeUri,
                        DocumentsContract.getTreeDocumentId(treeUri)
                    )
                    val doc = DocumentsContract.createDocument(ctx.contentResolver, parent, mime, name)
                    if (doc != null) {
                        val out = ctx.contentResolver.openOutputStream(doc)
                        if (out != null) {
                            out.use { writer(it) }
                            val saved = Saved(name, "所选目录", doc.toString())
                            DownloadStore.add(
                                ctx,
                                DownloadRecord(name, saved.where, saved.uri, System.currentTimeMillis())
                            )
                            return saved
                        }
                    }
                } catch (e: Exception) {
                    // 重名或目录授权失效；重名就换个名字再试一次
                }
                if (attempt == 0) {
                    val base = name.substringBeforeLast('.', name)
                    val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
                    name = base + "_" + System.currentTimeMillis() % 100000 + ext
                }
            }
        }
        // 没选过目录时优先走系统「下载」目录（Android 10+ 用 MediaStore，不需要存储权限，
        // 文件在文件管理器里可见，但写入权只给这一次插入的条目，沙箱并没有被整体打开）。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val saved = writeToMediaStore(ctx, rawName, mime, writer)
            if (saved != null) return saved
        }

        // 更老的系统或 MediaStore 失败时，落到应用自己的外部私有目录：
        // 其他应用（以及文件管理器）看不到，卸载应用时随之清除。
        return try {
            val dir = File(ctx.getExternalFilesDir(null), "downloads")
            dir.mkdirs()
            val f = File(dir, rawName)
            FileOutputStream(f).use { writer(it) }
            Saved(rawName, dir.absolutePath)
        } catch (e: Exception) {
            try {
                val dir = File(ctx.filesDir, "downloads")
                dir.mkdirs()
                val f = File(dir, rawName)
                FileOutputStream(f).use { writer(it) }
                record(ctx, rawName, dir.absolutePath, "")
                Saved(rawName, dir.absolutePath)
            } catch (e2: Exception) {
                null
            }
        }
    }

    private fun record(ctx: Context, name: String, where: String, uri: String) {
        try {
            DownloadStore.add(
                ctx,
                DownloadRecord(name, where, uri, System.currentTimeMillis())
            )
        } catch (e: Exception) {
        }
    }

    private fun writeToMediaStore(
        ctx: Context,
        rawName: String,
        mime: String,
        writer: (OutputStream) -> Unit
    ): Saved? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, rawName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime.ifBlank { "application/octet-stream" })
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/Kushan"
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = try {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        } catch (e: Exception) {
            null
        } ?: return null
        return try {
            val out = resolver.openOutputStream(uri) ?: return null
            out.use { writer(it) }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            record(ctx, rawName, "下载/Kushan", uri.toString())
            Saved(rawName, "下载/Kushan", uri.toString())
        } catch (e: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (e2: Exception) {
            }
            null
        }
    }

    fun writeText(ctx: Context, rawName: String, mime: String, text: String): Saved? =
        write(ctx, rawName, mime) { it.write(text.toByteArray(Charsets.UTF_8)) }

    fun download(ctx: Context, url: String, rawName: String, cb: (Saved?) -> Unit) {
        pool.execute {
            var saved: Saved? = null
            try {
                val resp = executeWithSafeRedirects(url) { target -> request(target) }
                resp.use { r ->
                    if (r.isSuccessful) {
                        val mime = r.header("Content-Type")?.substringBefore(';')?.trim()
                            ?: Util.mimeOf(url)
                        val body = r.body
                        if (body != null) {
                            saved = write(ctx, rawName, mime) { out -> body.byteStream().copyTo(out, 64 * 1024) }
                        }
                    }
                }
            } catch (e: Exception) {
                saved = null
            }
            val s = saved
            android.os.Handler(android.os.Looper.getMainLooper()).post { cb(s) }
        }
    }
}
