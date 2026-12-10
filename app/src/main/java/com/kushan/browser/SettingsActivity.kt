package com.kushan.browser

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private lateinit var box: LinearLayout

    private val pickBg = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
            Prefs.bgUri = uri.toString()
            Toaster("背景已设置，回到首页看看")
            build()
        }
    }

    private val pickDir = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (e: Exception) {
            }
            Prefs.saveTree = uri.toString()
            build()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.parseColor("#0F1113"))
        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(0, Util.dp(this, 8f), 0, Util.dp(this, 40f))
        scroll.addView(box)
        setContentView(scroll)
        build()
    }

    private fun Toaster(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun label(text: String) {
        val tv = TextView(this)
        tv.text = text
        tv.setTextColor(Color.parseColor("#8C9792"))
        tv.textSize = 12f
        tv.setPadding(Util.dp(this, 18f), Util.dp(this, 20f), Util.dp(this, 18f), Util.dp(this, 6f))
        box.addView(tv)
    }

    private fun row(title: String, sub: String, onClick: () -> Unit) {
        val ll = LinearLayout(this)
        ll.orientation = LinearLayout.VERTICAL
        ll.setPadding(Util.dp(this, 18f), Util.dp(this, 14f), Util.dp(this, 18f), Util.dp(this, 14f))
        ll.isClickable = true
        ll.setBackgroundColor(Color.parseColor("#0F1113"))
        val t = TextView(this)
        t.text = title
        t.setTextColor(Color.parseColor("#E8EDEA"))
        t.textSize = 15f
        ll.addView(t)
        if (sub.isNotBlank()) {
            val s = TextView(this)
            s.text = sub
            s.setTextColor(Color.parseColor("#6C7773"))
            s.textSize = 12f
            s.setPadding(0, Util.dp(this, 3f), 0, 0)
            ll.addView(s)
        }
        ll.setOnClickListener { onClick() }
        box.addView(ll)
        val line = View(this)
        line.setBackgroundColor(Color.parseColor("#20262A"))
        box.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
    }

    private fun build() {
        box.removeAllViews()
        val head = TextView(this)
        head.text = "设置"
        head.setTextColor(Color.parseColor("#E8EDEA"))
        head.textSize = 21f
        head.setPadding(Util.dp(this, 18f), Util.dp(this, 16f), Util.dp(this, 18f), Util.dp(this, 6f))
        box.addView(head)

        label("浏览")
        row("默认桌面版", if (Prefs.desktop) "开启 · 按 1280px 宽度排版" else "关闭 · 手机版页面") {
            Prefs.desktop = !Prefs.desktop
            build()
        }
        row("字号缩放", "${Prefs.textZoom}%") {
            val opts = arrayOf("90%", "100%", "115%", "130%", "150%")
            val vals = intArrayOf(90, 100, 115, 130, 150)
            AlertDialog.Builder(this)
                .setItems(opts) { _, i ->
                    Prefs.textZoom = vals[i]
                    build()
                }.show()
        }
        row("默认页面缩放", "${Prefs.zoom}% · 未单独设置的网站用这个") {
            val opts = arrayOf("75%", "90%", "100%", "110%", "125%", "150%")
            val vals = intArrayOf(75, 90, 100, 110, 125, 150)
            AlertDialog.Builder(this)
                .setItems(opts) { _, i ->
                    Prefs.zoom = vals[i]
                    build()
                }.show()
        }
        row("兼容模式 UA", if (Prefs.compatUa) "已开启 · 手机版用真实 Chrome UA（无 wv 标识）" else "关闭 · 使用 WebView 原生 UA") {
            Prefs.compatUa = !Prefs.compatUa
            build()
        }
        row(
            "允许 HTTPS 页面加载 HTTP 资源",
            if (Prefs.allowMixed) "已放宽 · 有中间人风险" else "默认禁止（更安全）"
        ) {
            Prefs.allowMixed = !Prefs.allowMixed
            build()
        }
        row("夜间模式", if (Prefs.night) "已开启（页面反色）" else "关闭") {
            Prefs.night = !Prefs.night
            build()
        }

        label("外观")
        row("首页背景图", if (Prefs.bgUri.isBlank()) "未设置" else "已设置") {
            AlertDialog.Builder(this)
                .setItems(arrayOf("选择图片", "清除")) { _, i ->
                    if (i == 0) pickBg.launch("image/*") else {
                        Prefs.bgUri = ""
                        build()
                    }
                }.show()
        }

        label("嗅探与下载")
        row(
            "下载保存目录",
            if (Prefs.saveTree.isBlank()) {
                "未选择 · 存在应用私有目录（其他软件看不到，卸载会一起删）"
            } else {
                Prefs.saveTree
            }
        ) {
            pickDir.launch(null)
        }
        row("恢复默认下载目录", "清空已选目录") {
            Prefs.saveTree = ""
            build()
        }

        label("翻译")
        row(
            "翻译服务",
            when (Prefs.provider) {
                "openai" -> "OpenAI 兼容接口"
                "off" -> "已关闭"
                else -> "Google 免费接口"
            }
        ) {
            AlertDialog.Builder(this)
                .setItems(arrayOf("Google 免费接口", "OpenAI 兼容接口", "关闭")) { _, i ->
                    Prefs.provider = when (i) {
                        0 -> "google"
                        1 -> "openai"
                        else -> "off"
                    }
                    build()
                }.show()
        }
        row("目标语言", Prefs.targetLang) {
            val langs = arrayOf("zh-CN", "zh-TW", "en", "ja", "ko", "ru", "fr", "de")
            AlertDialog.Builder(this)
                .setSingleChoiceItems(langs, langs.indexOf(Prefs.targetLang)) { d, i ->
                    Prefs.targetLang = langs[i]
                    d.dismiss()
                    build()
                }.show()
        }
        row("接口地址", Prefs.apiBase.ifBlank { "https://api.openai.com/v1" }) {
            input("接口地址", Prefs.apiBase, "https://api.openai.com/v1") { Prefs.apiBase = it; build() }
        }
        row("API Key", if (Prefs.apiKey.isBlank()) "未填写" else "已填写") {
            input("API Key", Prefs.apiKey, "sk-...", password = true) { Prefs.apiKey = it; build() }
        }
        row("模型", Prefs.apiModel.ifBlank { "gpt-4o-mini" }) {
            input("模型名", Prefs.apiModel, "gpt-4o-mini") { Prefs.apiModel = it; build() }
        }
        row("测试翻译", "翻一句 Hello 看看") {
            Translation.test { r -> Toaster(r.ifBlank { "失败" }) }
        }

        label("高级")
        row("自定义 User-Agent", Prefs.ua.ifBlank { "内置桌面 UA" }) {
            input("UA", Prefs.ua, "留空用内置", long = true) { Prefs.ua = it; build() }
        }
        row("书签 / 导入导出", "打开书签列表") {
            startActivity(Intent(this, BookmarksActivity::class.java))
        }
        row("清除历史", "只清浏览记录，不动书签") {
            Bookmarks.clearHistory(this)
            Toaster("已清除")
        }
        row("版本", "0.3.0 · 枯山浏览器") {}
    }

    private fun input(
        title: String,
        cur: String,
        hint: String,
        long: Boolean = false,
        password: Boolean = false,
        onOk: (String) -> Unit
    ) {
        val et = EditText(this)
        et.setText(cur)
        et.hint = hint
        et.setTextColor(Color.parseColor("#E8EDEA"))
        et.setTextSize(14f)
        et.setPadding(Util.dp(this, 20f), Util.dp(this, 10f), Util.dp(this, 20f), Util.dp(this, 10f))
        et.inputType = when {
            password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            else -> InputType.TYPE_CLASS_TEXT
        }
        val wrap = LinearLayout(this)
        wrap.setPadding(Util.dp(this, 8f), Util.dp(this, 6f), Util.dp(this, 8f), 0)
        wrap.addView(et)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(wrap)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ -> onOk(et.text.toString().trim()) }
            .show()
    }
}
