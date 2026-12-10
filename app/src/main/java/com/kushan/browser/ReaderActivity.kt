package com.kushan.browser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class ReaderActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private var payload: ReaderPayload? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reader)

        payload = SnifferStore.reader
        val p = payload
        if (p == null) {
            finish()
            return
        }

        findViewById<TextView>(R.id.title).text = p.title
        findViewById<TextView>(R.id.btn_close).setOnClickListener { finish() }

        web = findViewById(R.id.web)
        web.setBackgroundColor(0xFF0F1113.toInt())
        web.settings.javaScriptEnabled = false
        web.settings.textZoom = Prefs.textZoom
        web.settings.builtInZoomControls = true
        web.settings.displayZoomControls = false
        // 阅读视图自己控制排版：关掉「按桌面宽度缩放」，否则窄屏会把正文挤成左边一列
        web.settings.loadWithOverviewMode = false
        web.settings.useWideViewPort = false
        web.settings.setSupportZoom(true)
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?, request: WebResourceRequest?
            ): Boolean {
                val u = request?.url?.toString() ?: return true
                if (Util.isHttp(u)) {
                    startActivity(Intent(this@ReaderActivity, BrowserActivity::class.java)
                        .putExtra("url", u))
                    finish()
                }
                return true
            }
        }
        web.loadDataWithBaseURL(p.url, buildHtml(p), "text/html", "utf-8", null)

        findViewById<TextView>(R.id.btn_md).setOnClickListener { save(p) }
    }

    private fun buildHtml(p: ReaderPayload): String {
        val css = """
            :root{color-scheme:dark}
            *{box-sizing:border-box}
            html,body{width:100%}
            body{margin:0;padding:18px 18px 60px;background:#0F1113;color:#E8EDEA;
              max-width:760px;
              font-family:-apple-system,"PingFang SC","Noto Sans SC",system-ui,sans-serif;
              font-size:17px;line-height:1.9;-webkit-text-size-adjust:100%;
              overflow-wrap:break-word;word-break:break-word}
            h1,h2,h3{line-height:1.4;margin:1.4em 0 .6em;color:#F3F7F5}
            h1{font-size:23px}
            h2{font-size:20px}
            h3{font-size:18px}
            p{margin:0 0 1.05em}
            a{color:#6FD3B6}
            img{max-width:100%;height:auto;border-radius:10px;margin:10px 0;display:block}
            figure{margin:16px 0}
            figcaption{font-size:13px;color:#8C9792}
            blockquote{margin:1em 0;padding:2px 0 2px 14px;border-left:3px solid #2E5F52;color:#B9C4BF}
            pre{overflow:auto;background:#161A1D;padding:12px;border-radius:10px;font-size:13px}
            code{background:#161A1D;padding:2px 5px;border-radius:5px;font-size:14px}
            ul,ol{padding-left:1.3em}
            li{margin:.35em 0}
            table{width:100%;border-collapse:collapse;font-size:14px;display:block;overflow-x:auto}
            div,p,li,blockquote{max-width:100%}
            iframe,video{max-width:100%}
            td,th{border:1px solid #2A3034;padding:6px}
            hr{border:none;border-top:1px solid #2A3034;margin:1.6em 0}
        """.trimIndent()
        return "<!doctype html><html><head><meta charset='utf-8'>" +
                "<meta name='viewport' content='width=device-width,initial-scale=1'>" +
                "<style>$css</style><title>${esc(p.title)}</title></head><body>" +
                "<div class='wrap'>" + p.html + "</div></body></html>"
    }

    private fun esc(s: String): String = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun save(p: ReaderPayload) {
        val md = buildString {
            append("# ").append(p.title).append("\n\n")
            append("> ").append(p.url).append("\n\n")
            append(p.text).append("\n")
        }
        val name = Util.fileName(p.url.substringBefore('?').ifBlank { "article" }) + ".md"
        Thread {
            val saved = Downloader.writeText(this, name.replace(".bin", ".md"), "text/markdown", md)
            Handler(Looper.getMainLooper()).post {
                if (saved == null) {
                    // 保存失败就退回复制
                    val clip = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    clip.setPrimaryClip(ClipData.newPlainText("article", p.text))
                    Toast.makeText(this, "保存失败，已复制到剪贴板", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "已保存 ${saved.name} → ${saved.where}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    override fun onDestroy() {
        if (::web.isInitialized) {
            try {
                web.destroy()
            } catch (e: Exception) {
            }
        }
        super.onDestroy()
    }
}
