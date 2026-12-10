package com.kushan.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.kushan.app.session.BrowserSession
import com.kushan.app.ui.BrowserScreen
import com.kushan.app.ui.Sheets

/**
 * 只做三件事：装配界面、转发系统回调、处理返回键。
 * 所有浏览逻辑在 BrowserSession，WebView 细节在 :web。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var session: BrowserSession
    private lateinit var screen: BrowserScreen
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null

    private val filePicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = pendingFileCallback
            pendingFileCallback = null
            callback?.onReceiveValue(
                WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            )
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = BrowserSession(this)
        screen = BrowserScreen(this, session)
        session.listener = screen
        setContentView(screen.root)
        // 隐藏的 WebView 需要留在窗口里，否则会被系统节流
        addContentView(
            session.host.stashView(),
            android.view.ViewGroup.LayoutParams(1, 1)
        )

        session.fileChooserDelegate = { callback ->
            pendingFileCallback = callback
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            try {
                filePicker.launch(Intent.createChooser(intent, "选择文件"))
                true
            } catch (e: Exception) {
                pendingFileCallback = null
                false
            }
        }

        onBackPressedDispatcher.addCallback(this) {
            if (!session.goBack()) {
                if (session.tabs().size > 1) session.closeFocusedTab() else moveTaskToBack(true)
            }
        }

        session.start()
        Sheets.applyKeepScreenOn(this)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        // 从别的应用分享进来的文字：抠出第一个链接打开，没链接就当搜索词
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val url = firstUrl(shared)
            when {
                url != null -> session.openInFocusedPane(url)
                shared.isNotBlank() -> session.openInFocusedPane(
                    com.kushan.core.util.Urls.toUrlOrSearch(shared.take(180))
                )
            }
            return
        }
        val data = intent.data ?: return
        val scheme = data.scheme ?: return
        if (intent.action == Intent.ACTION_VIEW && (scheme == "http" || scheme == "https")) {
            session.openInFocusedPane(data.toString())
        }
    }

    private fun firstUrl(text: String): String? {
        val match = Regex("https?://[^\\s\"'<>]+").find(text) ?: return null
        return match.value
    }

    override fun onResume() {
        super.onResume()
        session.setForeground(true)
        Sheets.applyKeepScreenOn(this)
    }

    override fun onPause() {
        super.onPause()
        session.save()
        session.setForeground(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) session.shutdown()
    }
}
