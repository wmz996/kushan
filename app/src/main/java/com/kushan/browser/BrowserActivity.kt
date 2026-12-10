package com.kushan.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.SslErrorHandler
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject

class Tab(val id: Int, val web: WebView) {
    var title: String = ""
    var url: String = ""
}

class BrowserActivity : AppCompatActivity() {

    private lateinit var container: FrameLayout
    private lateinit var urlEdit: EditText
    private lateinit var progress: ProgressBar
    private lateinit var tabPanel: View
    private lateinit var tabList: RecyclerView
    private lateinit var btnTabs: TextView
    private lateinit var btnDesktop: TextView
    private lateinit var btnMenu: TextView

    private val tabs = mutableListOf<Tab>()
    private var current: Tab? = null
    private var seq = 0
    private var desktop = true

    private var fileCb: ValueCallback<Array<Uri>>? = null
    private val filePicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val cb = fileCb
        fileCb = null
        if (cb == null) return@registerForActivityResult
        if (res.resultCode != Activity.RESULT_OK || res.data == null) {
            cb.onReceiveValue(null)
            return@registerForActivityResult
        }
        val data = res.data!!
        val clip = data.clipData
        val uris: Array<Uri> = if (clip != null && clip.itemCount > 0) {
            Array(clip.itemCount) { clip.getItemAt(it).uri }
        } else {
            arrayOf(data.data!!)
        }
        cb.onReceiveValue(uris)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        desktop = Prefs.desktop
        setContentView(R.layout.activity_browser)

        container = findViewById(R.id.web_container)
        urlEdit = findViewById(R.id.url_edit)
        progress = findViewById(R.id.progress)
        tabPanel = findViewById(R.id.tab_panel)
        tabList = findViewById(R.id.tab_list)
        btnTabs = findViewById(R.id.btn_tabs)
        btnDesktop = findViewById(R.id.btn_desktop)
        btnMenu = findViewById(R.id.btn_menu)

        tabList.layoutManager = LinearLayoutManager(this)
        tabList.adapter = TabAdapter()

        findViewById<TextView>(R.id.btn_back).setOnClickListener { goBack() }
        findViewById<TextView>(R.id.btn_forward).setOnClickListener {
            current?.web?.let { if (it.canGoForward()) it.goForward() }
        }
        findViewById<TextView>(R.id.btn_reload).setOnClickListener { reload() }
        btnTabs.setOnClickListener { showTabs() }
        btnDesktop.setOnClickListener { toggleDesktop() }
        findViewById<TextView>(R.id.btn_sniff).setOnClickListener { doSniff() }
        findViewById<TextView>(R.id.btn_more).setOnClickListener { showMenu(anchorMore = true) }
        findViewById<TextView>(R.id.btn_close_tabs).setOnClickListener { hideTabs() }
        findViewById<TextView>(R.id.btn_new_tab).setOnClickListener { newTab(Prefs.HOME, select = true); hideTabs() }

        urlEdit.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                navigate(urlEdit.text.toString())
                true
            } else false
        }
        urlEdit.setOnFocusChangeListener { _, has ->
            if (!has) {
                val t = current ?: return@setOnFocusChangeListener
                urlEdit.setText(displayUrl(t.url))
            }
        }

        val startUrl = incomingUrl(intent)
        if (savedInstanceState == null) {
            restoreTabs(startUrl)
        } else {
            if (tabs.isEmpty()) newTab(startUrl ?: Prefs.lastUrl.ifBlank { Prefs.HOME }, true)
        }
        refreshTabs()
    }

    // ---------------- 标签 ----------------

    private fun newTab(url: String, select: Boolean = true): Tab {
        val w = WebView(this)
        Web.configure(w, desktop)
        w.setBackgroundColor(Color.parseColor("#101314"))
        w.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        w.visibility = View.GONE
        val tab = Tab(seq++, w)
        hook(tab)
        container.addView(w)
        tabs.add(tab)
        if (select) select(tab)
        w.loadUrl(url)
        refreshTabs()
        return tab
    }

    private fun select(tab: Tab) {
        tabs.forEach { it.web.visibility = if (it === tab) View.VISIBLE else View.GONE }
        current = tab
        urlEdit.setText(displayUrl(tab.url))
        urlEdit.clearFocus()
        updateNav()
        refreshTabs()
    }

    private fun closeTab(tab: Tab) {
        if (tabs.size <= 1) {
            tab.web.loadUrl(Prefs.HOME)
            return
        }
        val idx = tabs.indexOf(tab)
        tabs.remove(tab)
        container.removeView(tab.web)
        try {
            tab.web.destroy()
        } catch (e: Exception) {
        }
        if (current === tab) select(tabs[(idx - 1).coerceAtLeast(0)])
        refreshTabs()
    }

    private fun refreshTabs() {
        btnTabs.text = tabs.size.toString()
        (tabList.adapter as? TabAdapter)?.notifyDataSetChanged()
        updateNav()
        saveTabs()
    }

    private fun updateNav() {
        val t = current ?: return
        (findViewById<TextView>(R.id.btn_back)).alpha = if (t.web.canGoBack()) 1f else 0.3f
        (findViewById<TextView>(R.id.btn_forward)).alpha = if (t.web.canGoForward()) 1f else 0.3f
        btnDesktop.alpha = if (desktop) 1f else 0.35f
    }

    private fun saveTabs() {
        try {
            val arr = JSONArray()
            tabs.forEach { t -> if (Util.isHttp(t.url)) arr.put(t.url) }
            Prefs.tabsJson = arr.toString()
        } catch (e: Exception) {
        }
    }

    private fun restoreTabs(extra: String?) {
        if (extra != null) {
            newTab(extra, true)
            return
        }
        val urls = mutableListOf<String>()
        try {
            val arr = JSONArray(Prefs.tabsJson)
            for (i in 0 until arr.length()) {
                val u = arr.optString(i)
                if (u.isNotBlank()) urls.add(u)
            }
        } catch (e: Exception) {
        }
        if (urls.isEmpty()) newTab(Prefs.HOME, true)
        else urls.take(8).forEach { newTab(it, it == urls.first()) }
    }

    private fun showTabs() {
        (tabList.adapter as? TabAdapter)?.notifyDataSetChanged()
        tabPanel.visibility = View.VISIBLE
    }

    private fun hideTabs() {
        tabPanel.visibility = View.GONE
    }

    private inner class TabAdapter : RecyclerView.Adapter<TabAdapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val title: TextView = v.findViewById(R.id.tab_title)
            val url: TextView = v.findViewById(R.id.tab_url)
            val close: TextView = v.findViewById(R.id.tab_close)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_tab, parent, false))

        override fun getItemCount(): Int = tabs.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val t = tabs[position]
            h.title.text = t.title.ifBlank { Util.host(t.url).ifBlank { "新标签页" } }
            h.url.text = t.url
            h.title.setTextColor(
                if (t === current) Color.parseColor("#6FD3B6") else Color.parseColor("#E8EDEA")
            )
            h.itemView.setOnClickListener {
                select(t)
                hideTabs()
            }
            h.close.setOnClickListener { closeTab(t) }
        }
    }

    // ---------------- WebView 钩子 ----------------

    @SuppressLint("SetJavaScriptEnabled")
    private fun hook(tab: Tab) {
        val w = tab.web
        w.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                tab.url = url ?: tab.url
                if (tab === current) {
                    progress.visibility = View.VISIBLE
                    progress.progress = 0
                    if (!urlEdit.hasFocus()) urlEdit.setText(displayUrl(tab.url))
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (view == null) return
                tab.url = url ?: tab.url
                tab.title = view.title ?: ""
                if (tab === current) {
                    progress.visibility = View.GONE
                    if (!urlEdit.hasFocus()) urlEdit.setText(displayUrl(tab.url))
                    if (desktop && !isAsset(tab.url)) Web.applyDesktop(view)
                    Web.applyNight(view, Prefs.night)
                    afterLoad(view, tab.url)
                    updateNav()
                }
                Bookmarks.pushHistory(this@BrowserActivity, tab.title, tab.url)
                (tabList.adapter as? TabAdapter)?.notifyDataSetChanged()
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                if (view != null && desktop && !isAsset(tab.url)) Web.applyDesktop(view)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: android.webkit.WebResourceError?
            ) {
                if (request?.isForMainFrame == true && tab === current) {
                    val detail = "网页加载失败：${error?.errorCode ?: "未知"} ${error?.description ?: ""}"
                    toast(detail)
                }
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: android.webkit.WebResourceResponse?
            ) {
                if (request?.isForMainFrame == true && tab === current) {
                    toast("网页返回 HTTP ${errorResponse?.statusCode ?: "错误"}")
                }
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: android.net.http.SslError?
            ) {
                handler?.cancel()
                if (tab === current) toast("网站证书验证失败，已阻止连接")
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?, request: WebResourceRequest?
            ): Boolean = intercept(request?.url?.toString())

            @Deprecated("old")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
                intercept(url)
        }

        w.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                if (!isUserGesture || resultMsg == null) return false
                val child = newTab("about:blank", select = true)
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: run {
                    closeTab(child)
                    return false
                }
                transport.webView = child.web
                resultMsg.sendToTarget()
                hideTabs()
                return true
            }

            override fun onCloseWindow(window: WebView?) {
                val child = tabs.firstOrNull { it.web === window } ?: return
                closeTab(child)
            }

            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (tab === current) {
                    progress.progress = newProgress
                    progress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                tab.title = title ?: ""
                (tabList.adapter as? TabAdapter)?.notifyDataSetChanged()
            }

            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = callback
                return try {
                    val i = Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params?.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                    }
                    filePicker.launch(Intent.createChooser(i, "选择文件"))
                    true
                } catch (e: Exception) {
                    fileCb = null
                    false
                }
            }
        }

        w.setDownloadListener { url, _, contentDisposition, mime, _ ->
            val name = Util.fileName(url, Util.extOf(url, mime))
            AlertDialog.Builder(this)
                .setTitle("下载文件")
                .setMessage("$name\n${Util.fmtSize(-1)}".replace("\n—", ""))
                .setNegativeButton("取消", null)
                .setPositiveButton("下载") { _, _ ->
                    Downloader.download(this, url, name) { saved ->
                        if (saved == null) toast("下载失败")
                        else toast("已保存 ${saved.name} → ${saved.where}")
                    }
                }
                .show()
        }
    }

    private fun intercept(url: String?): Boolean {
        val u = url ?: return false
        if (Util.isHttp(u) || u.startsWith("file:")) return false
        if (u.startsWith("intent:")) {
            try {
                val i = Intent.parseUri(u, Intent.URI_INTENT_SCHEME)
                startActivity(i)
                return true
            } catch (e: Exception) {
            }
        }
        return try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
            true
        } catch (e: Exception) {
            true
        }
    }

    private fun afterLoad(view: WebView, url: String) {
        if (url.startsWith(Prefs.HOME) || url.startsWith("file:///android_asset/home")) {
            val bg = Prefs.bgUri
            val js = StringBuilder()
            js.append("window.__ksn_setQuick && window.__ksn_setQuick(")
                .append(quickJson()).append(");")
            js.append("window.__ksn_setBg && window.__ksn_setBg(")
                .append(JSONObject.quote(bg)).append(");")
            Js.eval(view, js.toString())
        }
    }

    private fun quickJson(): String {
        val arr = JSONArray()
        try {
            val o = JSONArray(Prefs.quick)
            for (i in 0 until o.length()) arr.put(o.getJSONObject(i))
        } catch (e: Exception) {
        }
        if (arr.length() == 0) {
            val def = listOf(
                "GitHub" to "https://github.com",
                "B站" to "https://www.bilibili.com",
                "知乎" to "https://www.zhihu.com",
                "微博" to "https://m.weibo.cn"
            )
            def.forEach {
                arr.put(JSONObject().put("t", it.first).put("u", it.second))
            }
        }
        return arr.toString()
    }

    // ---------------- 导航 ----------------

    private fun isAsset(u: String): Boolean =
        u.startsWith(Prefs.HOME) || u.startsWith("file:///android_asset")

    private fun displayUrl(u: String): String =
        if (u.startsWith(Prefs.HOME) || u.startsWith("file:///android_asset")) "" else u

    private fun navigate(input: String) {
        val q = input.trim()
        if (q.isEmpty()) return
        val t = current ?: newTab(Prefs.HOME)
        val url = if (looksUrl(q)) q else searchUrl(q)
        t.web.loadUrl(url)
        urlEdit.clearFocus()
    }

    private fun looksUrl(s: String): Boolean {
        if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(s)) return true
        if (Regex("^localhost(:\\d+)?(/.*)?$", RegexOption.IGNORE_CASE).matches(s)) return true
        if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$").matches(s)) return true
        return Regex("^[\\w-]+(\\.[\\w-]+)+(/.*|:\\d+.*)?$").matches(s) && !s.contains(' ')
    }

    private fun searchUrl(q: String): String {
        val e = Prefs.searchEngine
        val base = when (e) {
            "baidu" -> "https://www.baidu.com/s?wd="
            "google" -> "https://www.google.com/search?q="
            "ddg" -> "https://duckduckgo.com/?q="
            else -> "https://www.bing.com/search?q="
        }
        return base + Uri.encode(q)
    }

    private fun reload() {
        current?.web?.reload()
    }

    private fun goBack() {
        val t = current ?: return
        if (t.web.canGoBack()) t.web.goBack()
        else if (tabs.size > 1) closeTab(t)
        else if (!t.url.startsWith("file:")) t.web.loadUrl(Prefs.HOME)
    }

    private fun toggleDesktop() {
        desktop = !desktop
        Prefs.desktop = desktop
        val t = current ?: return
        Web.configure(t.web, desktop)
        t.web.reload()
        toast(if (desktop) "桌面版" else "手机版")
        updateNav()
    }

    // ---------------- 菜单 ----------------

    private fun showMenu(anchorMore: Boolean) {
        val pop = PopupMenu(this, if (anchorMore) btnMenu else btnMenu)
        val t = current
        pop.menu.add(0, 1, 0, if (desktop) "切换到手机版" else "切换到桌面版")
        pop.menu.add(0, 2, 1, if (Prefs.night) "关闭夜间模式" else "夜间模式")
        pop.menu.add(0, 3, 2, "资源嗅探")
        pop.menu.add(0, 4, 3, "阅读模式")
        pop.menu.add(0, 5, 4, "翻译此页")
        pop.menu.add(0, 6, 5, "还原翻译")
        pop.menu.add(0, 7, 6, "新建标签页")
        pop.menu.add(0, 8, 7, "收藏本页")
        pop.menu.add(0, 9, 8, "加入首页快捷")
        pop.menu.add(0, 10, 9, "复制链接")
        pop.menu.add(0, 11, 10, "分享")
        pop.menu.add(0, 12, 11, "书签 / 历史")
        pop.menu.add(0, 13, 12, "设置")

        pop.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> toggleDesktop()
                2 -> {
                    Prefs.night = !Prefs.night
                    t?.web?.let { Web.applyNight(it, Prefs.night) }
                }
                3 -> doSniff()
                4 -> doReader()
                5 -> doTranslate()
                6 -> doRestoreTranslate()
                7 -> newTab(Prefs.HOME, true)
                8 -> {
                    val url = t?.url ?: ""
                    if (Bookmarks.add(this, t?.title ?: "", url)) toast("已收藏")
                    else toast("收藏失败或已存在")
                }
                9 -> addQuick()
                10 -> copy(t?.url ?: "")
                11 -> share(t?.url ?: "")
                12 -> startActivity(Intent(this, BookmarksActivity::class.java))
                13 -> startActivity(Intent(this, SettingsActivity::class.java))
            }
            true
        }
        pop.show()
    }

    private fun copy(s: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("link", s))
        toast("已复制")
    }

    private fun share(s: String) {
        if (s.isBlank()) return
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, s)
                }, "分享链接"
            )
        )
    }

    private fun addQuick() {
        val t = current ?: return
        if (!Util.isHttp(t.url)) {
            toast("当前页不能加")
            return
        }
        try {
            val arr = JSONArray(quickJson())
            arr.put(JSONObject().put("t", t.title.ifBlank { Util.host(t.url) }).put("u", t.url))
            val capped = JSONArray()
            val start = if (arr.length() > 8) arr.length() - 8 else 0
            for (i in start until arr.length()) capped.put(arr.get(i))
            Prefs.quick = capped.toString()
            toast("已加入首页")
            afterLoad(t.web, t.url)
        } catch (e: Exception) {
        }
    }

    // ---------------- 嗅探 / 阅读 / 翻译 ----------------

    private fun doSniff() {
        val t = current ?: return
        toast("正在搜集资源…")
        Js.eval(t.web, Js.wrap(this, "sniff.js", "__ksn_scan({})")) { raw ->
            if (raw == null) {
                toast("这个页面暂时取不到（试试等加载完再点）")
                return@eval
            }
            try {
                val o = JSONObject(raw)
                val arr = o.optJSONArray("items") ?: JSONArray()
                val list = mutableListOf<SniffItem>()
                for (i in 0 until arr.length()) {
                    val it = arr.optJSONObject(i) ?: continue
                    val u = it.optString("u")
                    if (u.isBlank()) continue
                    list.add(
                        SniffItem(
                            u, it.optString("k", "file"),
                            it.optInt("w"), it.optInt("h"), it.optString("x")
                        )
                    )
                }
                if (list.isEmpty()) {
                    toast("这个页面没有可抓的资源")
                    return@eval
                }
                SnifferStore.items = list
                SnifferStore.pageUrl = o.optString("url")
                SnifferStore.pageTitle = o.optString("title")
                startActivity(Intent(this, SnifferActivity::class.java))
            } catch (e: Exception) {
                toast("解析失败：${e.message}")
            }
        }
    }

    private fun doReader() {
        val t = current ?: return
        Js.eval(t.web, Js.wrap(this, "sniff.js", "__ksn_reader()")) { raw ->
            if (raw == null) {
                toast("阅读模式失败")
                return@eval
            }
            try {
                val o = JSONObject(raw)
                if (!o.optBoolean("ok")) {
                    toast("这页不太像文章")
                    return@eval
                }
                SnifferStore.reader = ReaderPayload(
                    o.optString("title"),
                    o.optString("url"),
                    o.optString("html"),
                    o.optString("text")
                )
                startActivity(Intent(this, ReaderActivity::class.java))
            } catch (e: Exception) {
                toast("解析失败")
            }
        }
    }

    private fun doTranslate() {
        val t = current ?: return
        if (Prefs.provider == "off") {
            toast("翻译已在设置里关掉了")
            return
        }
        toast("提取文本…")
        Js.eval(t.web, Js.wrap(this, "translate.js", "__ksn_collect()")) { raw ->
            if (raw == null) {
                toast("没取到文本")
                return@eval
            }
            try {
                val arr = JSONArray(raw)
                if (arr.length() == 0) {
                    toast("没取到可翻译的文本")
                    return@eval
                }
                val order = ArrayList<String>(arr.length())
                val uniq = LinkedHashSet<String>()
                for (i in 0 until arr.length()) {
                    val s = arr.getJSONObject(i).optString("t")
                    order.add(s)
                    uniq.add(s)
                }
                toast("翻译 ${uniq.size} 段…")
                Translation.translate(uniq.toList()) { res ->
                    val map = HashMap<String, String>()
                    uniq.toList().forEachIndexed { i, s -> map[s] = res.getOrElse(i) { s } }
                    val out = JSONArray()
                    for (i in order.indices) {
                        out.put(JSONObject().put("i", i).put("t", map[order[i]] ?: order[i]))
                    }
                    Js.eval(
                        t.web,
                        Js.wrap(this, "translate.js", "__ksn_apply(" + out.toString() + ")")
                    ) { }
                    toast("翻译完成")
                }
            } catch (e: Exception) {
                toast("翻译失败：${e.message}")
            }
        }
    }

    private fun doRestoreTranslate() {
        val t = current ?: return
        Js.eval(t.web, Js.wrap(this, "translate.js", "__ksn_restore()")) { }
        toast("已还原")
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---------------- 生命周期 ----------------

    override fun onPause() {
        super.onPause()
        current?.let {
            Prefs.lastUrl = it.url
            it.web.onPause()
        }
        saveTabs()
    }

    override fun onResume() {
        super.onResume()
        current?.web?.onResume()
        if (desktop != Prefs.desktop) {
            desktop = Prefs.desktop
            current?.web?.let {
                Web.configure(it, desktop)
                it.reload()
            }
        }
        btnDesktop.alpha = if (desktop) 1f else 0.35f
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingUrl(intent)?.let { newTab(it, true) }
    }

    /** Accept ACTION_VIEW links and URLs shared by other Android apps. */
    private fun incomingUrl(source: Intent?): String? {
        if (source == null) return null
        source.getStringExtra("url")?.trim()?.takeIf { Util.isHttp(it) }?.let { return it }

        if (Intent.ACTION_VIEW == source.action) {
            source.dataString?.trim()?.takeIf { Util.isHttp(it) }?.let { return it }
        }

        if (Intent.ACTION_SEND == source.action) {
            val shared = source.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            val match = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
                .find(shared)
                ?.value
                ?.trimEnd('.', ',', ';', ')', ']', '}', '，', '。', '；')
            if (!match.isNullOrBlank() && Util.isHttp(match)) return match
        }
        return null
    }

    override fun onBackPressed() {
        if (tabPanel.visibility == View.VISIBLE) {
            hideTabs()
            return
        }
        val t = current
        when {
            t == null -> super.onBackPressed()
            t.web.canGoBack() -> t.web.goBack()
            tabs.size > 1 -> closeTab(t)
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        saveTabs()
        tabs.forEach {
            it.web.stopLoading()
        }
        super.onDestroy()
    }
}
