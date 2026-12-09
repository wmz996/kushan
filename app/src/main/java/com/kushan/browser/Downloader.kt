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
            val head = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", Web.UA_DESKTOP)
                .build()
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

    data class Saved(val name: String, val where: String)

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
                            return Saved(name, "所选目录")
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
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val name = rawName
                val cv = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Kushan")
                }
                val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                    ?: return null
                val out = ctx.contentResolver.openOutputStream(uri) ?: return null
                out.use { writer(it) }
                Saved(name, "下载/Kushan")
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "Kushan"
                )
                dir.mkdirs()
                val f = File(dir, rawName)
                FileOutputStream(f).use { writer(it) }
                Saved(rawName, f.parentFile?.absolutePath ?: "下载")
            }
        } catch (e: Exception) {
            try {
                val dir = File(ctx.getExternalFilesDir(null), "saved")
                dir.mkdirs()
                val f = File(dir, rawName)
                FileOutputStream(f).use { writer(it) }
                Saved(rawName, dir.absolutePath)
            } catch (e2: Exception) {
                null
            }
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
