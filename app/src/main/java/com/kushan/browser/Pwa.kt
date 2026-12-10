package com.kushan.browser

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.webkit.WebView
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * 「安装到桌面」的最小可用实现。
 *
 * WebView 拿不到 WebAPK 的 mint 流程（那是 Google Play / WebView 服务的事），
 * 所以这里做的是真正能落地的两件事：
 *  1. 读站点 manifest，拿到应用名和 512px 图标；
 *  2. 用系统快捷方式 API 在桌面固定一个入口，点开直接进这个网址。
 * 没有 Service Worker 独立进程，所以离线缓存这类能力仍然是网页自己的。
 */
object Pwa {

    data class Info(
        val title: String,
        val pageUrl: String,
        val manifestUrl: String,
        val theme: String
    )

    private val pool = Executors.newSingleThreadExecutor()

    /** 从当前页面读出标题、manifest 地址、主题色 */
    fun probe(w: WebView, cb: (Info?) -> Unit) {
        val js = """
            (function(){
              try{
                var l=document.querySelector('link[rel~=manifest]');
                var t=document.querySelector('meta[name=theme-color]');
                return JSON.stringify({
                  t:document.title||'',
                  u:location.href,
                  m:l?l.href:'',
                  c:(t&&t.content)?t.content:''
                });
              }catch(e){return JSON.stringify({t:'',u:location.href,m:'',c:''});}
            })();
        """.trimIndent()
        Js.eval(w, js) { raw ->
            if (raw == null) {
                cb(null)
                return@eval
            }
            try {
                val o = JSONObject(raw)
                cb(
                    Info(
                        o.optString("t"),
                        o.optString("u"),
                        o.optString("m"),
                        o.optString("c")
                    )
                )
            } catch (e: Exception) {
                cb(null)
            }
        }
    }

    private fun fetch(url: String, maxBytes: Int = 3 * 1024 * 1024): ByteArray? = try {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", Web.UA_DESKTOP)
            .header("Accept", "*/*")
            .build()
        Downloader.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) null
            else r.body?.bytes()?.let { if (it.size > maxBytes) it.copyOf(maxBytes) else it }
        }
    } catch (e: Exception) {
        null
    }

    /** 读取 manifest 里的名字和最大图标 */
    private fun readManifest(manifestUrl: String): Pair<String, String> {
        val bytes = fetch(manifestUrl) ?: return "" to ""
        val text = String(bytes, Charsets.UTF_8)
        return try {
            val o = JSONObject(text)
            val name = o.optString("short_name").ifBlank { o.optString("name") }
            var best = ""
            var bestScore = -1
            val icons = o.optJSONArray("icons")
            if (icons != null) {
                for (i in 0 until icons.length()) {
                    val ic = icons.optJSONObject(i) ?: continue
                    val src = ic.optString("src")
                    if (src.isBlank()) continue
                    val size = ic.optString("sizes")
                        .split(' ')
                        .mapNotNull { it.substringBefore('x').toIntOrNull() }
                        .maxOrNull() ?: 0
                    val maskable = ic.optString("purpose").contains("maskable")
                    // 系统会自己加圆角，maskable 图标反而可能被裁掉一圈，排后面
                    val score = size - if (maskable) 100000 else 0
                    if (score > bestScore) {
                        bestScore = score
                        best = try {
                            java.net.URI(manifestUrl).resolve(src).toString()
                        } catch (e: Exception) {
                            ""
                        }
                    }
                }
            }
            name to best
        } catch (e: Exception) {
            "" to ""
        }
    }

    private fun letterIcon(letter: String, theme: String): Bitmap {
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = try {
            if (theme.isNotBlank()) Color.parseColor(theme) else Color.parseColor("#2E5F52")
        } catch (e: Exception) {
            Color.parseColor("#2E5F52")
        }
        c.drawColor(bg)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.WHITE
        p.textSize = size * 0.52f
        p.textAlign = Paint.Align.CENTER
        val ch = letter.trim().take(1).ifBlank { "K" }
        val b = Rect()
        p.getTextBounds(ch, 0, ch.length, b)
        c.drawText(ch, size / 2f, size / 2f - b.exactCenterY(), p)
        return bmp
    }

    fun install(
        activity: Activity,
        info: Info,
        fallbackIcon: Bitmap?,
        onDone: (Boolean, String) -> Unit
    ) {
        pool.execute {
            val (manifestName, iconUrl) = if (info.manifestUrl.isNotBlank()) {
                readManifest(info.manifestUrl)
            } else "" to ""

            val label = manifestName.ifBlank { info.title.ifBlank { Util.host(info.pageUrl) } }
            val iconBytes = if (iconUrl.isNotBlank()) fetch(iconUrl, 2 * 1024 * 1024) else null
            val bitmap = iconBytes?.let {
                BitmapFactory.decodeByteArray(it, 0, it.size)
            } ?: fallbackIcon ?: letterIcon(label, info.theme)

            activity.runOnUiThread {
                try {
                    val target = Intent(activity, BrowserActivity::class.java).apply {
                        action = Intent.ACTION_VIEW
                        data = Uri.parse(info.pageUrl)
                        putExtra("pwa", true)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val shortcut = ShortcutInfoCompat.Builder(activity, "pwa-" + info.pageUrl.hashCode())
                        .setShortLabel(label.take(10))
                        .setLongLabel(label)
                        .setIcon(IconCompat.createWithBitmap(bitmap))
                        .setIntent(target)
                        .build()

                    if (ShortcutManagerCompat.isRequestPinShortcutSupported(activity)) {
                        ShortcutManagerCompat.requestPinShortcut(activity, shortcut, null)
                        onDone(true, "已请求添加「$label」，在系统弹窗里确认即可")
                    } else {
                        // 老启动器：走兼容的 INSTALL_SHORTCUT 广播
                        val legacy = Intent("com.android.launcher.action.INSTALL_SHORTCUT").apply {
                            putExtra(Intent.EXTRA_SHORTCUT_INTENT, target)
                            putExtra(Intent.EXTRA_SHORTCUT_NAME, label)
                            putExtra(Intent.EXTRA_SHORTCUT_ICON, bitmap)
                            putExtra("duplicate", false)
                        }
                        activity.sendBroadcast(legacy)
                        onDone(true, "已发送创建快捷方式请求（部分桌面需要手动确认）")
                    }
                } catch (e: Exception) {
                    onDone(false, "添加失败：${e.message}")
                }
            }
        }
    }
}
