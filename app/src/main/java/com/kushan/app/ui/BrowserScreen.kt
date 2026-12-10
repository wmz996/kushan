package com.kushan.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.kushan.ai.Reader
import com.kushan.ai.Sites
import com.kushan.app.session.BrowserSession
import com.kushan.core.model.Tab
import com.kushan.core.storage.Prefs
import com.kushan.core.util.Urls
import com.kushan.workspace.LayoutMode

/**
 * 主界面：地址栏 + 标签条 + 窗格 + 广播条。
 * 全部用代码构建，尺寸统一走 dp()，图标统一用矢量。
 */
class BrowserScreen(
    private val activity: AppCompatActivity,
    private val session: BrowserSession
) : BrowserSession.Listener {

    val root: LinearLayout = LinearLayout(activity)

    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private lateinit var grid: PaneGrid
    private lateinit var strip: TabStrip
    private lateinit var broadcastInput: EditText
    private lateinit var collectButton: android.widget.TextView
    private lateinit var backButton: android.widget.ImageView
    private lateinit var forwardButton: android.widget.ImageView
    private val layoutButtons = mutableListOf<android.widget.TextView>()

    init {
        build()
    }

    private fun build() {
        val ctx = activity
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Palette.bg)

        val toolbar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(4), ctx.dp(4), ctx.dp(4), ctx.dp(2))
        }

        backButton = ctx.toolButton(com.kushan.browser.R.drawable.ic_back) { session.goBack() }
        forwardButton = ctx.toolButton(com.kushan.browser.R.drawable.ic_forward) { session.goForward() }

        val addressBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.roundBg(Palette.surface2, 19, Palette.line, 1)
            setPadding(ctx.dp(10), 0, ctx.dp(4), 0)
        }
        addressBox.addView(ctx.iconView(com.kushan.browser.R.drawable.ic_search, 15, Palette.textDim).apply {
            layoutParams = LinearLayout.LayoutParams(ctx.dp(20), ctx.dp(20))
            setPadding(0, 0, 0, 0)
        })

        address = EditText(ctx).apply {
            isSingleLine = true
            maxLines = 1
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(Palette.text)
            setHintTextColor(Palette.textDim)
            hint = "搜索或输入网址"
            background = null
            setPadding(ctx.dp(7), 0, ctx.dp(7), 0)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) {
                    submitAddress()
                    true
                } else false
            }
            setOnFocusChangeListener { _, hasFocus -> if (hasFocus) selectAll() }
        }
        addressBox.addView(address, LinearLayout.LayoutParams(0, ctx.dp(38), 1f))

        val readerButton = ctx.toolButton(com.kushan.browser.R.drawable.ic_reader) { session.openReader() }
        val menuButton = ctx.toolButton(com.kushan.browser.R.drawable.ic_more) { }
        menuButton.setOnClickListener { showMenu(menuButton) }

        toolbar.addView(backButton, LinearLayout.LayoutParams(ctx.dp(36), ctx.dp(40)))
        toolbar.addView(forwardButton, LinearLayout.LayoutParams(ctx.dp(36), ctx.dp(40)))
        toolbar.addView(addressBox, LinearLayout.LayoutParams(0, ctx.dp(38), 1f).apply {
            marginStart = ctx.dp(2)
            marginEnd = ctx.dp(2)
        })
        toolbar.addView(readerButton, LinearLayout.LayoutParams(ctx.dp(34), ctx.dp(40)))
        toolbar.addView(menuButton, LinearLayout.LayoutParams(ctx.dp(34), ctx.dp(40)))
        root.addView(toolbar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        strip = TabStrip(ctx)
        strip.onSelect = { tab -> session.selectTab(tab.id) }
        strip.onClose = { tab -> session.closeTab(tab.id) }
        strip.onNewTab = { Sheets.showSitePicker(activity) { url -> session.openInFocusedPane(url) } }
        strip.onLongPress = { tab, anchor -> showTabMenu(tab, anchor) }
        root.addView(strip, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            ctx.dp(40)
        ))

        progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(Palette.accent)
            backgroundTintList = ColorStateList.valueOf(Palette.line)
            visibility = View.GONE
        }
        root.addView(progress, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ctx.dp(2)))

        grid = PaneGrid(ctx)
        root.addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        root.addView(ctx.hairline(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ctx.dp(1)))

        val bottom = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.surface)
            setPadding(ctx.dp(8), ctx.dp(7), ctx.dp(8), ctx.dp(7))
        }

        val row1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        broadcastInput = EditText(ctx).apply {
            isSingleLine = true
            maxLines = 1
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Palette.text)
            setHintTextColor(Palette.textDim)
            hint = "把同一段指令发给所有窗格"
            background = ctx.roundBg(Palette.bg, 11, Palette.line, 1)
            setPadding(ctx.dp(12), 0, ctx.dp(12), 0)
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    submitBroadcast()
                    true
                } else false
            }
        }
        val sendButton = ctx.textView("广播", 12f, Palette.bg, true).apply {
            gravity = Gravity.CENTER
            background = ctx.roundBg(Palette.accent, 11)
            isClickable = true
            setPadding(ctx.dp(16), 0, ctx.dp(16), 0)
            setOnClickListener { submitBroadcast() }
        }
        row1.addView(broadcastInput, LinearLayout.LayoutParams(0, ctx.dp(38), 1f))
        row1.addView(
            sendButton,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, ctx.dp(38)).apply {
                marginStart = ctx.dp(6)
            }
        )
        bottom.addView(row1)

        val row2 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, ctx.dp(7), 0, 0)
        }
        row2.addView(ctx.pillButton("收取全部") { session.collectAll() })
        collectButton = ctx.pillButton("收集箱 0") { Sheets.showCollect(activity, session) }
        row2.addView(collectButton)
        row2.addView(ctx.pillButton("分享") { session.shareCurrent() })
        row2.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        LayoutMode.counts.forEach { count ->
            val button = ctx.pillButton(count.toString()) {
                session.setLayout(LayoutMode.fromPanes(count))
            }
            button.layoutParams = LinearLayout.LayoutParams(ctx.dp(32), ctx.dp(30)).apply {
                marginStart = ctx.dp(4)
                marginEnd = 0
            }
            layoutButtons.add(button)
            row2.addView(button)
        }
        // 小屏上按钮排不下时横向滚动，不裁切
        val row2Scroll = android.widget.HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            addView(row2, android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        bottom.addView(row2Scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        root.addView(bottom, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }

    private fun submitAddress() {
        val text = address.text?.toString().orEmpty()
        if (text.isBlank()) return
        address.clearFocus()
        hideKeyboard()
        session.loadInFocused(Urls.toUrlOrSearch(text, Prefs.searchEngine))
    }

    private fun submitBroadcast() {
        val text = broadcastInput.text?.toString().orEmpty()
        if (text.isBlank()) {
            toast("先写点内容再广播")
            return
        }
        session.broadcast(text)
        broadcastInput.setText("")
        hideKeyboard()
    }

    private fun hideKeyboard() {
        val manager = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        manager?.hideSoftInputFromWindow(root.windowToken, 0)
    }

    private fun toast(text: String) {
        Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()
    }

    // ---------- 菜单 ----------

    private fun showTabMenu(tab: Tab, anchor: View) {
        val popup = PopupMenu(activity, anchor)
        popup.menu.add(0, TAB_OPEN_PANE, 0, "在新窗格打开")
        popup.menu.add(0, TAB_SELECT, 1, "切到这个标签")
        popup.menu.add(0, TAB_COPY, 2, "复制链接")
        popup.menu.add(0, TAB_SHARE, 3, "分享链接")
        popup.menu.add(0, TAB_CLOSE, 4, "关闭标签")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                TAB_OPEN_PANE -> {
                    if (Urls.isHttp(tab.url)) session.openInNewPane(tab.url)
                    else toast("这个标签还没有地址")
                }
                TAB_SELECT -> session.selectTab(tab.id)
                TAB_COPY -> {
                    val clipboard = activity.getSystemService(android.content.ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("链接", tab.url))
                    toast("链接已复制")
                }
                TAB_SHARE -> session.shareText(if (tab.title.isBlank()) tab.url else "${tab.title}\n${tab.url}")
                TAB_CLOSE -> session.closeTab(tab.id)
            }
            true
        }
        popup.show()
    }

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(activity, anchor)
        popup.menu.add(0, MENU_RELOAD, 0, "刷新")
        popup.menu.add(0, MENU_STOP, 1, "停止加载")
        popup.menu.add(0, MENU_NEW_TAB, 2, "新标签（当前窗格）")
        popup.menu.add(0, MENU_NEW_PANE, 3, "在当前窗格右侧开新窗格")
        popup.menu.add(0, MENU_TABS, 4, "全部标签")
        popup.menu.add(0, MENU_READER, 5, "阅读模式")
        popup.menu.add(0, MENU_DOWNLOAD, 6, "下载此页")
        popup.menu.add(0, MENU_SHARE, 7, "分享此页")
        popup.menu.add(0, MENU_DESKTOP, 8, "桌面版").apply {
            isCheckable = true
            isChecked = Prefs.desktopMode
        }
        popup.menu.add(0, MENU_COLLECT, 9, "收集箱")
        popup.menu.add(0, MENU_SETTINGS, 10, "设置")
        popup.menu.add(0, MENU_ABOUT, 11, "关于枯山")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_RELOAD -> session.reload()
                MENU_STOP -> session.stop()
                MENU_NEW_TAB -> session.newBlankTabInFocusedPane()
                MENU_NEW_PANE -> session.openInNewPane("")
                MENU_TABS -> Sheets.showTabs(activity, session)
                MENU_READER -> session.openReader()
                MENU_DOWNLOAD -> session.downloadUrl(session.currentUrl(), "text/html")
                MENU_SHARE -> session.shareCurrent()
                MENU_DESKTOP -> session.setDesktopMode(!Prefs.desktopMode)
                MENU_COLLECT -> Sheets.showCollect(activity, session)
                MENU_SETTINGS -> Sheets.showSettings(activity, session)
                MENU_ABOUT -> Sheets.showAbout(activity)
            }
            true
        }
        popup.show()
    }

    // ---------- 同步视图 ----------

    fun syncPanes() {
        val panes = session.workspace.panes()
        grid.setPaneCount(panes.size)
        val maximized = grid.maximizedIndex()
        panes.forEachIndexed { index, pane ->
            val cell = grid.cell(index) ?: return@forEachIndexed
            val attached = cell.content.getTag(com.kushan.browser.R.id.tag_pane_tab) as? String
            if (attached != pane.tabId) {
                // 旧 WebView 挪进隐藏层保活，不能直接 removeAllViews 变成无父页
                if (attached != null && attached != pane.tabId) session.host.detach(attached)
                cell.content.removeAllViews()
                session.host.attach(pane.tabId, cell.content)
                cell.content.setTag(com.kushan.browser.R.id.tag_pane_tab, pane.tabId)
            }
            val tab = session.tab(pane.tabId)
            val url = tab?.url.orEmpty()
            val adapter = Sites.find(url)
            cell.index = index
            cell.onFocusRequest = { session.focusPane(it) }
            cell.onClose = { session.closeTab(panes[it].tabId) }
            cell.onMaximize = { target ->
                grid.setMaximized(if (grid.maximizedIndex() == target) -1 else target)
                session.focusPane(target)
            }
            cell.onStartSearch = { i, text ->
                session.openInPane(i, Urls.toUrlOrSearch(text, Prefs.searchEngine))
            }
            cell.onStartPick = { i, target -> session.openInPane(i, target) }
            cell.onStartMore = { i ->
                Sheets.showSitePicker(activity) { picked -> session.openInPane(i, picked) }
            }
            cell.bind(
                title = tab?.title.orEmpty(),
                url = url,
                status = pane.status,
                detail = pane.detail,
                siteColor = adapter.color,
                siteName = adapter.name,
                focused = index == session.workspace.focusedIndex,
                empty = url.isBlank(),
                maximized = maximized == index
            )
        }
        updateLayoutButtons()
        updateAddress(session.host.currentUrl(session.focusedTabId().orEmpty()))
        syncStrip()
    }

    private fun syncStrip() {
        val focused = session.focusedTabId().orEmpty()
        strip.render(session.tabs(), session.workspace.tabIdsInUse(), focused)
    }

    private fun updateLayoutButtons() {
        layoutButtons.forEachIndexed { index, button ->
            val selected = session.workspace.size() == LayoutMode.counts[index]
            button.background = activity.roundBg(
                if (selected) Palette.accent else Palette.surface2,
                9,
                if (selected) null else Palette.line,
                1
            )
            button.setTextColor(if (selected) Palette.bg else Palette.text)
        }
    }

    private fun updateAddress(url: String) {
        if (!address.hasFocus()) {
            address.setText(url)
            address.setSelection(address.text?.length ?: 0)
        }
        backButton.alpha = if (session.canGoBack()) 1f else 0.3f
        forwardButton.alpha = if (session.canGoForward()) 1f else 0.3f
    }

    // ---------- Listener ----------

    override fun onPanesChanged() {
        syncPanes()
    }

    override fun onTabsChanged() {
        syncStrip()
    }

    override fun onAddressChanged(url: String) {
        updateAddress(url)
    }

    override fun onProgress(progressValue: Int) {
        progress.progress = progressValue
        progress.visibility = if (progressValue in 1..99) View.VISIBLE else View.GONE
    }

    override fun onCollectCount(count: Int) {
        collectButton.text = "收集箱 $count"
    }

    override fun onMessage(text: String) {
        toast(text)
    }

    override fun onContextMenu(url: String, imageUrl: String, text: String) {
        Sheets.showLinkMenu(activity, session, url, imageUrl, text)
    }

    override fun onReader(article: Reader.Article) {
        Sheets.showReader(activity, article)
    }

    companion object {
        private const val MENU_RELOAD = 1
        private const val MENU_STOP = 2
        private const val MENU_NEW_TAB = 3
        private const val MENU_NEW_PANE = 4
        private const val MENU_TABS = 5
        private const val MENU_READER = 6
        private const val MENU_DOWNLOAD = 7
        private const val MENU_SHARE = 12
        private const val MENU_DESKTOP = 8
        private const val MENU_COLLECT = 9
        private const val MENU_SETTINGS = 10
        private const val MENU_ABOUT = 11

        private const val TAB_OPEN_PANE = 21
        private const val TAB_SELECT = 22
        private const val TAB_COPY = 23
        private const val TAB_SHARE = 24
        private const val TAB_CLOSE = 25
    }
}
