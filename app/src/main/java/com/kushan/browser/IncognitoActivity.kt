package com.kushan.browser

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.kushan.browser.navigation.AddressInputResolver

/**
 * Private browsing runs in :incognito, whose WebView data directory is isolated
 * from the normal browser. No history, bookmark, download or session persistence.
 */
class IncognitoActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private var closing = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < 28) {
            Toast.makeText(this, "无痕窗口需要 Android 9 或更高版本", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(15, 17, 19))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 8, 8, 4)
        }
        address = EditText(this).apply {
            hint = "输入网址或搜索词"
            singleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setBackgroundColor(Color.rgb(35, 40, 43))
            setPadding(12, 6, 12, 6)
        }
        bar.addView(address, LinearLayout.LayoutParams(0, 44, 1f))
        bar.addView(Button(this).apply {
            text = "前往"
            setOnClickListener { navigate() }
        })
        bar.addView(Button(this).apply {
            text = "关闭"
            setOnClickListener { closePrivateWindow() }
        })
        root.addView(bar)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(111, 211, 182))
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, 2))
        web = WebView(this)
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        Web.configure(web, Prefs.desktop)
        web.settings.domStorageEnabled = true
        web.settings.saveFormData = false
        web.settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return true
                return Uri.parse(url).scheme !in setOf("http", "https")
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (!url.isNullOrBlank()) address.setText(url)
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress >= 100) android.view.View.GONE else android.view.View.VISIBLE
            }
        }
        web.setDownloadListener { _, _, _, _, _ ->
            Toast.makeText(this, "无痕窗口不保存下载文件", Toast.LENGTH_SHORT).show()
        }
        address.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                navigate()
                true
            } else false
        }

        // Clear leftovers from an earlier crash before opening a new private session.
        clearPrivateData {
            web.loadUrl(Prefs.HOME)
        }
    }

    private fun navigate() {
        val target = AddressInputResolver(
            searchEngine = { Prefs.searchEngine },
            encodeQuery = { Uri.encode(it) }
        ).resolve(address.text.toString()) ?: return
        web.loadUrl(target)
        address.clearFocus()
    }

    private fun clearPrivateData(onComplete: (() -> Unit)? = null) {
        if (!::web.isInitialized) {
            CookieManager.getInstance().removeAllCookies { onComplete?.invoke() }
            WebStorage.getInstance().deleteAllData()
            return
        }
        web.clearHistory()
        web.clearFormData()
        web.clearCache(true)
        WebStorage.getInstance().deleteAllData()
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
            onComplete?.invoke()
        }
    }

    private fun closePrivateWindow() {
        if (closing) return
        closing = true
        clearPrivateData {
            runOnUiThread { finish() }
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else closePrivateWindow()
    }

    override fun onDestroy() {
        if (::web.isInitialized) {
            clearPrivateData()
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }
}
