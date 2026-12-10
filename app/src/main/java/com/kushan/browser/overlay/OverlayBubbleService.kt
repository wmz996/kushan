package com.kushan.browser.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.kushan.browser.BrowserActivity
import com.kushan.browser.Prefs
import com.kushan.browser.R
import com.kushan.browser.Util
import com.kushan.browser.Web
import com.kushan.browser.navigation.AddressInputResolver

/**
 * 悬浮窗：在其他应用上面放一个球，点开就是一个小浏览器，用来随手搜索。
 *
 * 注意这是实验功能：
 *  - 需要「显示在其他应用上层」权限；
 *  - 用前台服务保活，Android 13+ 还要通知权限；
 *  - 和主浏览器共用同一个 WebView 数据目录（Cookie 是通的），但不共享标签页。
 */
class OverlayBubbleService : Service() {

    companion object {
        private const val CHANNEL = "kushan_overlay"
        private const val NOTIF_ID = 0x4b53
        const val ACTION_START = "com.kushan.browser.overlay.START"
        const val ACTION_STOP = "com.kushan.browser.overlay.STOP"
        @Volatile
        var running = false
            private set
    }

    private lateinit var wm: WindowManager
    private var bubble: View? = null
    private var panel: View? = null
    private var web: WebView? = null
    private var editor: EditText? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var lastUrl: String = ""

    private val resolver = AddressInputResolver(
        searchEngine = { Prefs.searchEngine },
        encodeQuery = { Uri.encode(it) }
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startAsForeground()
        runCatching { showBubble() }
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        runCatching { bubble?.let { wm.removeView(it) } }
        runCatching { hidePanel() }
        runCatching { web?.destroy() }
        bubble = null
        panel = null
        web = null
        super.onDestroy()
    }

    // ---------------- 前台服务 ----------------

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL, "悬浮窗", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_fg)
            .setContentTitle("枯山悬浮搜索")
            .setContentText("点悬浮球打开搜索面板")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIF_ID,
                    notif,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (e: Exception) {
            // 前台服务被系统拒绝时不要连累悬浮球，退化成普通服务
            runCatching { startForeground(NOTIF_ID, notif) }
        }
    }

    // ---------------- 悬浮球 ----------------

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        if (bubble != null) return
        val size = Util.dp(this, 52f)
        val tv = TextView(this).apply {
            text = "枯"
            setTextColor(Color.parseColor("#EAF3EF"))
            textSize = 18f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#1E4C3F"))
                setStroke(Util.dp(this@OverlayBubbleService, 1f), Color.parseColor("#3F8A72"))
            }
            elevation = Util.dp(this@OverlayBubbleService, 6f).toFloat()
            alpha = 0.92f
        }

        val params = WindowManager.LayoutParams(
            size,
            size,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = Util.dp(this@OverlayBubbleService, 8f)
            y = Util.dp(this@OverlayBubbleService, 220f)
        }
        bubbleParams = params

        var downX = 0
        var downY = 0
        var startX = 0
        var startY = 0
        var moved = false

        tv.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX.toInt()
                    downY = ev.rawY.toInt()
                    startX = params.x
                    startY = params.y
                    moved = false
                    tv.alpha = 1f
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX.toInt() - downX
                    val dy = ev.rawY.toInt() - downY
                    if (Math.abs(dx) > Util.dp(this, 4f) || Math.abs(dy) > Util.dp(this, 4f)) moved = true
                    params.x = startX + dx
                    params.y = startY + dy
                    runCatching { wm.updateViewLayout(tv, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    tv.alpha = 0.92f
                    if (!moved) togglePanel()
                    true
                }
                else -> false
            }
        }

        bubble = tv
        wm.addView(tv, params)
    }

    // ---------------- 面板 ----------------

    private fun togglePanel() {
        if (panel != null) hidePanel() else showPanel()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun showPanel() {
        if (panel != null) return
        val dm = resources.displayMetrics
        val width = (dm.widthPixels * 0.94f).toInt()
        val height = (dm.heightPixels * 0.66f).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = Util.dp(this@OverlayBubbleService, 16f).toFloat()
                setColor(Color.parseColor("#0E1214"))
                setStroke(Util.dp(this@OverlayBubbleService, 1f), Color.parseColor("#2A3A36"))
            }
            setPadding(
                Util.dp(this@OverlayBubbleService, 10f),
                Util.dp(this@OverlayBubbleService, 8f),
                Util.dp(this@OverlayBubbleService, 10f),
                Util.dp(this@OverlayBubbleService, 8f)
            )
        }

        // 标题栏：拖动区 + 关闭
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "悬浮搜索"
            setTextColor(Color.parseColor("#8FA39B"))
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, Util.dp(this@OverlayBubbleService, 32f), 1f)
            gravity = Gravity.CENTER_VERTICAL
        }
        val openInBrowser = TextView(this).apply {
            text = "↗"
            setTextColor(Color.parseColor("#6FD3B6"))
            textSize = 16f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                Util.dp(this@OverlayBubbleService, 36f),
                Util.dp(this@OverlayBubbleService, 32f)
            )
            setOnClickListener { openCurrentInBrowser() }
        }
        val close = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#8FA39B"))
            textSize = 15f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                Util.dp(this@OverlayBubbleService, 36f),
                Util.dp(this@OverlayBubbleService, 32f)
            )
            setOnClickListener { hidePanel() }
        }
        bar.addView(title)
        bar.addView(openInBrowser)
        bar.addView(close)

        val input = EditText(this).apply {
            hint = "搜索或输入网址"
            setHintTextColor(Color.parseColor("#5C6B66"))
            setTextColor(Color.parseColor("#E8EDEA"))
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_GO
            maxLines = 1
            setSingleLine(true)
            setPadding(
                Util.dp(this@OverlayBubbleService, 14f),
                Util.dp(this@OverlayBubbleService, 8f),
                Util.dp(this@OverlayBubbleService, 14f),
                Util.dp(this@OverlayBubbleService, 8f)
            )
            background = GradientDrawable().apply {
                cornerRadius = Util.dp(this@OverlayBubbleService, 18f).toFloat()
                setColor(Color.parseColor("#1A2124"))
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO ||
                    actionId == EditorInfo.IME_ACTION_DONE ||
                    actionId == EditorInfo.IME_ACTION_SEARCH
                ) {
                    navigateTo(text.toString())
                    true
                } else false
            }
        }
        editor = input

        val wv = WebView(android.view.ContextThemeWrapper(this, R.style.Theme_Kushan))
        web = wv
        runCatching { Web.configure(wv, false) }
        wv.setBackgroundColor(Color.parseColor("#0E1214"))
        wv.webViewClient = object : android.webkit.WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                if (!url.isNullOrBlank()) lastUrl = url
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (!url.isNullOrBlank()) lastUrl = url
                // 悬浮窗里的页面也按站点记忆缩放
                runCatching {
                    val pct = Prefs.zoomFor(Util.host(url ?: ""))
                    if (pct != 100) Web.applyZoom(view!!, pct)
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: android.webkit.WebResourceRequest?
            ): Boolean {
                val u = request?.url?.toString() ?: return false
                val scheme = request.url.scheme ?: ""
                if (scheme == "http" || scheme == "https") return false
                // 非 http 交给系统
                return runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                }.getOrDefault(true)
            }
        }

        root.addView(bar)
        root.addView(
            input,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = Util.dp(this@OverlayBubbleService, 2f) }
        )
        root.addView(
            wv,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                .apply { topMargin = Util.dp(this@OverlayBubbleService, 8f) }
        )

        // 面板本身也支持拖动，避免挡住底部按钮
        var downX = 0
        var downY = 0
        var sx = 0
        var sy = 0
        run {
            val p = WindowManager.LayoutParams(
                width,
                height,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (dm.widthPixels - width) / 2
                y = (dm.heightPixels * 0.12f).toInt()
            }
            panelParams = p

            bar.setOnTouchListener { _, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.rawX.toInt()
                        downY = ev.rawY.toInt()
                        sx = p.x
                        sy = p.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        p.x = sx + (ev.rawX.toInt() - downX)
                        p.y = sy + (ev.rawY.toInt() - downY)
                        runCatching { wm.updateViewLayout(root, p) }
                        true
                    }
                    else -> false
                }
            }
            panel = root
            runCatching { wm.addView(root, p) }
        }
        input.requestFocus()
    }

    private fun hidePanel() {
        val p = panel ?: return
        panel = null
        runCatching { wm.removeView(p) }
    }

    private fun navigateTo(raw: String) {
        val target = resolver.resolve(raw) ?: return
        val w = web ?: return
        lastUrl = target
        w.loadUrl(target)
        editor?.clearFocus()
    }

    private fun openCurrentInBrowser() {
        if (lastUrl.isBlank() || !Util.isHttp(lastUrl)) {
            toast("还没有打开任何页面")
            return
        }
        runCatching {
            startActivity(
                Intent(this, BrowserActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                    .setData(Uri.parse(lastUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            hidePanel()
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
