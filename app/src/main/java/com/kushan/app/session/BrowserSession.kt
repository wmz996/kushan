package com.kushan.app.session

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.ValueCallback
import android.webkit.WebView
import com.kushan.ai.Reader
import com.kushan.ai.ReplyParser
import com.kushan.ai.Scripts
import com.kushan.ai.Sites
import com.kushan.core.model.PaneStatus
import com.kushan.core.model.Tab
import com.kushan.core.storage.CollectStore
import com.kushan.core.storage.Prefs
import com.kushan.core.storage.SessionStore
import com.kushan.core.util.Ids
import com.kushan.core.util.Urls
import com.kushan.web.WebHost
import com.kushan.workspace.LayoutMode
import com.kushan.workspace.WorkspaceState

/**
 * 业务层：标签、窗格、广播发送、回传收取、会话恢复。
 *
 * 标签和窗格是两套东西：标签可以有很多，窗格里只显示其中几个。
 * 不在窗格里的标签照样活着（WebView 挂在隐藏层），点标签条就换进来。
 */
class BrowserSession(private val activity: Activity) : WebHost.Callbacks {

    interface Listener {
        fun onPanesChanged()
        fun onTabsChanged()
        fun onAddressChanged(url: String)
        fun onProgress(progress: Int)
        fun onCollectCount(count: Int)
        fun onMessage(text: String)
        fun onContextMenu(url: String, imageUrl: String, text: String)
        fun onReader(article: Reader.Article)
    }

    val host = WebHost(activity, this)
    val workspace = WorkspaceState()

    var listener: Listener? = null
    var fileChooserDelegate: ((ValueCallback<Array<Uri>>) -> Boolean)? = null

    private val tabs = LinkedHashMap<String, Tab>()
    private val handler = Handler(Looper.getMainLooper())
    private val jobs = HashMap<String, Runnable>()
    private val baselines = HashMap<String, String>()
    private val lastSeen = HashMap<String, String>()
    private val lastCollected = HashMap<String, String>()

    private var started = false
    private var isForeground = true

    // ---------- 启动与恢复 ----------

    fun start() {
        if (started) return
        started = true
        host.setDesktopMode(Prefs.desktopMode)
        val snapshot = SessionStore.load()
        if (snapshot != null) {
            restore(snapshot)
        } else {
            bootstrap()
        }
        notify { it.onCollectCount(CollectStore.count()) }
    }

    private fun bootstrap() {
        workspace.setLayout(LayoutMode.fromPanes(Prefs.layoutPanes))
        val first = Sites.byId("chatgpt")?.homeUrl ?: "https://www.bing.com"
        openInPane(0, first)
        if (workspace.size() > 1) {
            openInPane(1, Sites.byId("gemini")?.homeUrl ?: "https://claude.ai/new")
        }
        notify { it.onPanesChanged() }
        notify { it.onTabsChanged() }
    }

    private fun restore(snapshot: SessionStore.Snapshot) {
        tabs.clear()
        snapshot.tabs.forEach { tabs[it.id] = it }
        workspace.setLayout(LayoutMode.fromPanes(snapshot.layoutPanes))
        snapshot.paneTabIds.forEachIndexed { index, id ->
            if (index < workspace.size() && tabs.containsKey(id)) workspace.assign(index, id)
        }
        workspace.focus(snapshot.focusedPane)
        workspace.panes().forEach { pane ->
            val tab = tabs[pane.tabId] ?: return@forEach
            if (Urls.isHttp(tab.url)) host.load(tab.id, tab.url)
        }
        notify { it.onPanesChanged() }
        notify { it.onTabsChanged() }
    }

    fun save() {
        val snapshot = SessionStore.Snapshot(
            tabs = tabs.values.toList(),
            layoutPanes = workspace.layout.panes,
            paneTabIds = workspace.tabIds(),
            focusedPane = workspace.focusedIndex
        )
        SessionStore.save(snapshot)
    }

    fun shutdown() {
        handler.removeCallbacksAndMessages(null)
        jobs.clear()
        host.destroyAll()
    }

    fun setForeground(foreground: Boolean) {
        isForeground = foreground
        if (!foreground) {
            handler.removeCallbacksAndMessages(null)
            jobs.clear()
        }
    }

    // ---------- 标签 ----------

    fun tabs(): List<Tab> = tabs.values.toList()

    fun tab(tabId: String): Tab? = tabs[tabId]

    fun tabCount(): Int = tabs.size

    @Synchronized
    private fun createTab(url: String, title: String = ""): Tab {
        val tab = Tab(id = Ids.next("tab"), url = url, title = title)
        tabs[tab.id] = tab
        notify { it.onTabsChanged() }
        return tab
    }

    fun openTab(url: String, title: String = ""): Tab = createTab(url, title)

    fun openInPane(paneIndex: Int, url: String) {
        val tab = createTab(url)
        workspace.assign(paneIndex, tab.id)
        if (url.isNotBlank()) host.load(tab.id, url)
        notify { it.onPanesChanged() }
        notify { it.onTabsChanged() }
        notifyAddress()
    }

    fun openInFocusedPane(url: String) {
        openInPane(workspace.focusedIndex, url)
    }

    /**
     * 单独打开：先看能不能扩一层窗格（2 → 4 → 6），
     * 扩不动就在当前窗格里换掉，旧标签留在标签条上。
     */
    fun openInNewPane(url: String) {
        val current = workspace.layout
        val next = when (current) {
            LayoutMode.ONE -> LayoutMode.TWO
            LayoutMode.TWO -> LayoutMode.FOUR
            LayoutMode.FOUR -> LayoutMode.SIX
            LayoutMode.SIX -> LayoutMode.SIX
        }
        if (next != current) {
            applyLayout(next)
            val blank = workspace.panes().indexOfFirst { pane -> tabs[pane.tabId]?.url.isNullOrBlank() }
            openInPane(if (blank >= 0) blank else workspace.focusedIndex, url)
        } else {
            openInFocusedPane(url)
            notify { it.onMessage("窗格已满，已换到当前窗格；旧标签仍在标签条上") }
        }
    }

    fun selectTab(tabId: String) {
        val tab = tabs[tabId] ?: return
        val moved = workspace.show(tabId)
        if (!host.has(tabId) && Urls.isHttp(tab.url)) {
            host.load(tabId, tab.url)
        }
        notify { it.onPanesChanged() }
        notify { it.onTabsChanged() }
        notifyAddress()
        if (!moved) notify { it.onMessage("已定位到该标签所在的窗格") }
    }

    fun closeTab(tabId: String) {
        cancelJob(tabId)
        val wasShown = workspace.isShown(tabId)
        tabs.remove(tabId)
        host.destroy(tabId)
        baselines.remove(tabId)
        lastSeen.remove(tabId)
        lastCollected.remove(tabId)
        if (wasShown) {
            val paneIndex = workspace.focusedIndex
            val keep = tabs.keys.firstOrNull { !workspace.isShown(it) }
            if (keep != null) {
                workspace.unload(tabId, keep)
                if (!host.has(keep)) tabs[keep]?.let { if (Urls.isHttp(it.url)) host.load(keep, it.url) }
            } else {
                val fresh = createTab("")
                workspace.unload(tabId, fresh.id)
            }
            workspace.focus(paneIndex.coerceIn(0, workspace.size() - 1))
        }
        notify { it.onTabsChanged() }
        notify { it.onPanesChanged() }
        notifyAddress()
    }

    fun closeFocusedTab() {
        val pane = workspace.focusedPane() ?: return
        closeTab(pane.tabId)
    }

    fun newBlankTabInFocusedPane() {
        openInPane(workspace.focusedIndex, "")
    }

    fun copyLink() {
        val url = currentUrl()
        if (url.isBlank()) {
            notify { it.onMessage("当前页没有可复制的链接") }
            return
        }
        val clipboard = activity.getSystemService(android.content.ClipboardManager::class.java)
        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("链接", url))
        notify { it.onMessage("链接已复制") }
    }

    fun shareCurrent() {
        val url = currentUrl()
        if (url.isBlank()) {
            notify { it.onMessage("当前页没有可分享的链接") }
            return
        }
        val title = focusedTabId()?.let { host.currentTitle(it) }.orEmpty()
        shareText(if (title.isBlank()) url else "$title\n$url")
    }

    /** 长按菜单里的下载入口：三种地址在 DownloadHelper 里分流。 */
    fun downloadUrl(url: String, mime: String = "") {
        if (url.isBlank()) {
            notify { it.onMessage("这个目标没有可下载的地址") }
            return
        }
        when {
            url.startsWith("blob:") -> {
                host.captureBlob(focusedTabId().orEmpty(), url, "", mime)
                notify { it.onMessage("正在解析 blob 文件") }
            }
            url.startsWith("data:") -> {
                val name = DownloadHelper.saveDataUrl(activity, "", mime, url)
                notify { it.onMessage(if (name.isEmpty()) "下载失败" else "已保存到下载/Kushan：$name") }
            }
            else -> {
                val name = DownloadHelper.enqueue(activity, url, "", "", mime)
                notify { it.onMessage(if (name.isEmpty()) "下载失败" else "开始下载 $name") }
            }
        }
    }

    fun shareText(text: String) {
        if (text.isBlank()) return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            activity.startActivity(Intent.createChooser(send, "分享到"))
        } catch (e: Exception) {
            notify { it.onMessage("没有可用的分享目标") }
        }
    }

    // ---------- 布局 ----------

    fun setLayout(mode: LayoutMode) {
        applyLayout(mode)
        notify { it.onPanesChanged() }
        notify { it.onTabsChanged() }
        notifyAddress()
    }

    private fun applyLayout(mode: LayoutMode) {
        val dropped = workspace.setLayout(mode)
        dropped.forEach { tabId ->
            // 窗格减少时标签不销毁，只是收进标签条
            if (tabs.containsKey(tabId) && host.has(tabId)) host.detach(tabId)
        }
        Prefs.layoutPanes = mode.panes
    }

    fun growLayout(): LayoutMode {
        val next = when (workspace.layout) {
            LayoutMode.ONE -> LayoutMode.TWO
            LayoutMode.TWO -> LayoutMode.FOUR
            else -> LayoutMode.SIX
        }
        setLayout(next)
        return next
    }

    fun focusPane(index: Int) {
        workspace.focus(index)
        notify { it.onPanesChanged() }
        notifyAddress()
    }

    fun focusedTabId(): String? = workspace.focusedPane()?.tabId

    fun currentUrl(): String {
        val tabId = focusedTabId() ?: return ""
        return host.currentUrl(tabId).ifBlank { tabs[tabId]?.url.orEmpty() }
    }

    // ---------- 导航 ----------

    fun navigate(input: String) {
        val tabId = focusedTabId() ?: return
        val url = Urls.toUrlOrSearch(input, Prefs.searchEngine)
        if (url.isEmpty()) return
        host.load(tabId, url)
    }

    fun loadInFocused(url: String) {
        val tabId = focusedTabId() ?: return
        updateTab(tabId, url = url)
        host.load(tabId, url)
        notify { it.onTabsChanged() }
    }

    fun reload() {
        focusedTabId()?.let { host.reload(it) }
    }

    fun stop() {
        focusedTabId()?.let { host.stop(it) }
    }

    fun goBack(): Boolean {
        val tabId = focusedTabId() ?: return false
        return if (host.canGoBack(tabId)) {
            host.goBack(tabId)
            true
        } else false
    }

    fun goForward() {
        focusedTabId()?.let { host.goForward(it) }
    }

    fun canGoBack(): Boolean = focusedTabId()?.let { host.canGoBack(it) } == true

    fun canGoForward(): Boolean = focusedTabId()?.let { host.canGoForward(it) } == true

    fun setDesktopMode(enabled: Boolean) {
        Prefs.desktopMode = enabled
        host.setDesktopMode(enabled)
        notify { it.onMessage(if (enabled) "已切换桌面版" else "已切回手机版") }
    }

    fun clearCookies() {
        host.clearCookies()
        notify { it.onMessage("已清除 Cookie") }
    }

    // ---------- 阅读模式 ----------

    fun openReader() {
        val tabId = focusedTabId() ?: return
        if (!Urls.isHttp(currentUrl())) {
            notify { it.onMessage("先打开一个网页再用阅读模式") }
            return
        }
        notify { it.onMessage("正在提取正文") }
        host.eval(tabId, Reader.script()) { raw ->
            val article = Reader.parse(raw)
            if (!article.ok || article.text.length < 80) {
                notify { it.onMessage("这个页面提取不到正文") }
            } else {
                notify { it.onReader(article) }
            }
        }
    }

    // ---------- 广播发送 ----------

    fun broadcast(text: String) {
        val message = text.trim()
        if (message.isEmpty()) return
        val targets = workspace.panes().filter { pane ->
            Urls.isHttp(host.currentUrl(pane.tabId))
        }
        if (targets.isEmpty()) {
            notify { it.onMessage("先打开至少一个网页窗格") }
            return
        }
        cancelAllJobs()
        workspace.resetAllStatus()
        val remaining = intArrayOf(targets.size)
        targets.forEach { pane ->
            workspace.setStatus(pane.tabId, PaneStatus.SENDING)
            val adapter = Sites.find(host.currentUrl(pane.tabId))
            host.eval(pane.tabId, Scripts.collect(adapter)) { raw ->
                baselines[pane.tabId] = ReplyParser.parseCollect(raw).text
                lastSeen.remove(pane.tabId)
                remaining[0]--
                if (remaining[0] <= 0) dispatch(message, targets.map { it.tabId })
            }
        }
        notify { it.onPanesChanged() }
    }

    private fun dispatch(message: String, tabIds: List<String>) {
        if (tabIds.isEmpty()) return
        tabIds.forEach { tabId ->
            val adapter = Sites.find(host.currentUrl(tabId))
            workspace.setStatus(tabId, PaneStatus.SENDING)
            host.eval(tabId, Scripts.send(adapter, message)) { raw ->
                val outcome = ReplyParser.parseSend(raw)
                if (!outcome.ok) {
                    val why = if (outcome.reason == "no-composer") "未找到输入框" else "发送失败"
                    workspace.setStatus(tabId, PaneStatus.FAILED, why)
                    notify { it.onPanesChanged() }
                } else {
                    workspace.setStatus(tabId, PaneStatus.WAITING)
                    notify { it.onPanesChanged() }
                    if (Prefs.autoPoll) schedulePoll(tabId, 0)
                }
            }
        }
        notify { it.onMessage("已广播到 " + tabIds.size + " 个窗格") }
    }

    // ---------- 收取 ----------

    private fun schedulePoll(tabId: String, attempt: Int) {
        val task = Runnable { pollOnce(tabId, attempt) }
        jobs[tabId]?.let { handler.removeCallbacks(it) }
        jobs[tabId] = task
        handler.postDelayed(task, 1500L)
    }

    private fun pollOnce(tabId: String, attempt: Int) {
        if (!host.has(tabId)) return
        val adapter = Sites.find(host.currentUrl(tabId))
        host.eval(tabId, Scripts.collect(adapter)) { raw ->
            val outcome = ReplyParser.parseCollect(raw)
            val base = baselines[tabId] ?: ""
            val changed = outcome.ok && outcome.text.length >= 24 && outcome.text != base
            val stable = changed && outcome.text == lastSeen[tabId]
            when {
                outcome.streaming && attempt < MAX_POLLS -> {
                    workspace.setStatus(tabId, PaneStatus.WAITING, "生成中")
                    notify { it.onPanesChanged() }
                    schedulePoll(tabId, attempt + 1)
                }
                stable -> finishCollect(tabId, outcome.text, outcome.title, outcome.url, outcome.approximate)
                attempt >= MAX_POLLS -> {
                    if (changed) {
                        finishCollect(tabId, outcome.text, outcome.title, outcome.url, outcome.approximate)
                    } else {
                        workspace.setStatus(tabId, PaneStatus.FAILED, "等待超时，可手动收取")
                        notify { it.onPanesChanged() }
                    }
                }
                else -> {
                    if (changed) lastSeen[tabId] = outcome.text
                    if (attempt == 3) {
                        workspace.setStatus(tabId, PaneStatus.WAITING, "等待回复")
                        notify { it.onPanesChanged() }
                    }
                    schedulePoll(tabId, attempt + 1)
                }
            }
        }
    }

    /** 手动收取全部窗格，作为自动识别的兜底。 */
    fun collectAll() {
        val panes = workspace.panes()
        if (panes.isEmpty()) return
        cancelAllJobs()
        val remaining = intArrayOf(panes.size)
        panes.forEach { pane ->
            workspace.setStatus(pane.tabId, PaneStatus.COLLECTING)
            val adapter = Sites.find(host.currentUrl(pane.tabId))
            host.eval(pane.tabId, Scripts.collect(adapter)) { raw ->
                val outcome = ReplyParser.parseCollect(raw)
                if (outcome.ok && outcome.text.length >= 16) {
                    finishCollect(pane.tabId, outcome.text, outcome.title, outcome.url, outcome.approximate)
                } else {
                    workspace.setStatus(pane.tabId, PaneStatus.FAILED, "没读到内容")
                }
                remaining[0]--
                if (remaining[0] <= 0) {
                    notify { it.onPanesChanged() }
                    notify { it.onMessage("已收取，收集箱共 " + CollectStore.count() + " 条") }
                }
            }
        }
        notify { it.onPanesChanged() }
    }

    private fun finishCollect(
        tabId: String,
        text: String,
        title: String,
        url: String,
        approximate: Boolean
    ) {
        if (text.isBlank()) return
        val adapter = Sites.find(url)
        val site = if (adapter.id == "generic") Urls.hostOrTitle(url) else adapter.name
        if (lastCollected[tabId] == text) {
            workspace.setStatus(tabId, PaneStatus.DONE, "已回传")
            notify { it.onPanesChanged() }
            return
        }
        lastCollected[tabId] = text
        CollectStore.add(site = site, title = title, url = url, text = text, approximate = approximate)
        workspace.setStatus(tabId, PaneStatus.DONE, if (approximate) "已回传（近似）" else "已回传")
        notify { it.onPanesChanged() }
        notify { it.onCollectCount(CollectStore.count()) }
    }

    private fun cancelJob(tabId: String) {
        jobs.remove(tabId)?.let { handler.removeCallbacks(it) }
    }

    private fun cancelAllJobs() {
        jobs.values.forEach { handler.removeCallbacks(it) }
        jobs.clear()
    }

    // ---------- WebHost 回调 ----------

    override fun onPageStarted(tabId: String, url: String) {
        updateTab(tabId, url = url)
        if (isFocusedTab(tabId)) notify { it.onAddressChanged(url) }
        notify { it.onTabsChanged() }
    }

    override fun onPageFinished(tabId: String, url: String, title: String) {
        updateTab(tabId, url = url, title = title)
        if (isFocusedTab(tabId)) notify { it.onAddressChanged(url) }
        notify { it.onPanesChanged() }
        notify { it.onTabsChanged() }
    }

    override fun onProgress(tabId: String, progress: Int) {
        if (isFocusedTab(tabId)) notify { it.onProgress(progress) }
    }

    override fun onNewWindowRequest(
        tabId: String,
        transport: WebView.WebViewTransport,
        message: android.os.Message
    ): Boolean {
        val tab = createTab("")
        val web = host.create(tab.id)
        transport.webView = web
        message.sendToTarget()
        notify { it.onMessage("新窗口已在标签条里，点一下即可切换") }
        return true
    }

    override fun onDownloadRequest(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mime: String
    ) {
        when {
            url.startsWith("blob:") -> {
                host.captureBlob(workspace.focusedPane()?.tabId.orEmpty(), url, "", mime)
                notify { it.onMessage("正在解析 blob 文件") }
            }
            url.startsWith("data:") -> {
                val name = DownloadHelper.saveDataUrl(activity, "", mime, url)
                notify { it.onMessage(if (name.isEmpty()) "下载失败" else "已保存到下载/Kushan：$name") }
            }
            else -> {
                val name = DownloadHelper.enqueue(activity, url, userAgent, contentDisposition, mime)
                notify { it.onMessage(if (name.isEmpty()) "下载失败" else "开始下载 $name") }
            }
        }
    }

    override fun onBridgeDownload(tabId: String, name: String, mime: String, dataUrl: String) {
        val saved = DownloadHelper.saveDataUrl(activity, name, mime, dataUrl)
        notify { it.onMessage(if (saved.isEmpty()) "文件保存失败" else "已保存到下载/Kushan：$saved") }
    }

    override fun onLongPress(tabId: String, url: String, imageUrl: String, text: String) {
        if (url.isBlank() && imageUrl.isBlank()) return
        if (!isFocusedTab(tabId)) workspace.show(tabId)
        notify { it.onContextMenu(url, imageUrl, text) }
    }

    override fun onFileChooser(callback: ValueCallback<Array<Uri>>): Boolean =
        fileChooserDelegate?.invoke(callback) ?: false

    override fun onRenderProcessGone(tabId: String) {
        val tab = tabs[tabId]
        host.destroy(tabId)
        if (tab != null && Urls.isHttp(tab.url)) {
            host.load(tabId, tab.url)
        }
        notify { it.onMessage("页面进程崩溃，已重新加载") }
        notify { it.onPanesChanged() }
    }

    override fun onPermissionRequest(origin: String) {
        notify { it.onMessage("已拒绝网页的麦克风/摄像头请求") }
    }

    override fun onBlockedInsecure(url: String) {
        notify { it.onMessage("已拦截不安全的连接") }
    }

    // ---------- 内部 ----------

    private fun updateTab(tabId: String, url: String? = null, title: String? = null) {
        val tab = tabs[tabId] ?: return
        val next = tab.copy(
            url = url ?: tab.url,
            title = if (!title.isNullOrBlank()) title else tab.title
        )
        if (next != tab) {
            tabs[tabId] = next
            if (next.title != tab.title) notify { it.onTabsChanged() }
        }
    }

    private fun isFocusedTab(tabId: String): Boolean = workspace.focusedPane()?.tabId == tabId

    private fun notifyAddress() {
        val tabId = focusedTabId() ?: return
        val url = host.currentUrl(tabId).ifBlank { tabs[tabId]?.url ?: "" }
        notify { it.onAddressChanged(url) }
    }

    private fun notify(block: (Listener) -> Unit) {
        val target = listener ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) block(target)
        else handler.post { block(target) }
    }

    companion object {
        private const val MAX_POLLS = 80
    }
}
