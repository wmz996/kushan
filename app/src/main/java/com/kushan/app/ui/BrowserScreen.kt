package com.kushan.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.kushan.ai.Sites
import com.kushan.app.session.BrowserSession
import com.kushan.core.storage.Prefs
import com.kushan.core.util.Urls
import com.kushan.workspace.LayoutMode

/**
 * 主界面：地址栏 + 窗格 + 广播条。
 * 全部用代码构建，避免 XML 与业务耦合；布局尺寸都走 dp()。
 */
class BrowserScreen(
    private val activity: AppCompatActivity,
    private val session: BrowserSession
) : BrowserSession.Listener {

    val root: LinearLayout = LinearLayout(activity)

    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private lateinit var grid: PaneGrid
    private lateinit var broadcastInput: EditText
    private lateinit var collectButton: TextView
    private lateinit var backButton: TextView
    private lateinit var forwardButton: TextView
    private val layoutButtons = mutableListOf<TextView>()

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

        backButton = ctx.iconButton("‹") { session.goBack() }
        forwardButton = ctx.iconButton("›") { session.goForward() }

        address = EditText(ctx).apply {
            isSingleLine = true
            maxLines = 1
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(Palette.text)
            setHintTextColor(Palette.textDim)
            hint = "搜索或输入网址"
            background = ctx.roundBg(Palette.surface2, 18, Palette.line, 1)
            setPadding(ctx.dp(14), 0, ctx.dp(14), 0)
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

        val menuButton = ctx.iconButton("⋮") { }
        menuButton.setOnClickListener { showMenu(menuButton) }

        toolbar.addView(backButton)
        toolbar.addView(forwardButton)
        toolbar.addView(
            address,
            LinearLayout.LayoutParams(0, ctx.dp(36), 1f).apply {
                marginStart = ctx.dp(2)
                marginEnd = ctx.dp(2)
            }
        )
        toolbar.addView(menuButton)
        root.addView(toolbar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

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
            setPadding(ctx.dp(6), ctx.dp(6), ctx.dp(6), ctx.dp(6))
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
            background = ctx.roundBg(Palette.bg, 10, Palette.line, 1)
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
            background = ctx.roundBg(Palette.accent, 10)
            isClickable = true
            setPadding(ctx.dp(16), 0, ctx.dp(16), 0)
            setOnClickListener { submitBroadcast() }
        }
        row1.addView(broadcastInput, LinearLayout.LayoutParams(0, ctx.dp(38), 1f))
        row1.addView(
            sendButton,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, ctx.dp(38)).apply { marginStart = ctx.dp(6) }
        )
        bottom.addView(row1)

        val row2 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, ctx.dp(6), 0, 0)
        }
        val collectAll = ctx.pillButton("收取全部") { session.collectAll() }
        collectButton = ctx.pillButton("收集箱 0") { Sheets.showCollect(activity, session) }
        row2.addView(collectAll)
        row2.addView(collectButton)
        row2.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        listOf(1, 2, 4).forEach { count ->
            val button = ctx.pillButton(count.toString()) {
                session.setLayout(LayoutMode.fromPanes(count))
            }
            button.layoutParams = LinearLayout.LayoutParams(ctx.dp(34), ctx.dp(34)).apply { marginStart = ctx.dp(4) }
            layoutButtons.add(button)
            row2.addView(button)
        }
        bottom.addView(row2)

        root.addView(bottom, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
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

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(activity, anchor)
        popup.menu.add(0, MENU_RELOAD, 0, "刷新")
        popup.menu.add(0, MENU_NEW_TAB, 1, "新标签")
        popup.menu.add(0, MENU_TABS, 2, "标签页")
        popup.menu.add(0, MENU_DESKTOP, 3, "桌面版").apply {
            isCheckable = true
            isChecked = Prefs.desktopMode
        }
        popup.menu.add(0, MENU_COLLECT, 4, "收集箱")
        popup.menu.add(0, MENU_SETTINGS, 5, "设置")
        popup.menu.add(0, MENU_ABOUT, 6, "关于枯山")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_RELOAD -> session.reload()
                MENU_NEW_TAB -> Sheets.showSitePicker(activity) { url -> session.openInFocusedPane(url) }
                MENU_TABS -> Sheets.showTabs(activity, session)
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
            cell.onEmptyClick = {
                Sheets.showSitePicker(activity) { picked -> session.openInPane(index, picked) }
            }
            cell.bind(
                title = tab?.title.orEmpty(),
                url = url,
                status = pane.status,
                detail = pane.detail,
                siteColor = adapter.color,
                siteName = adapter.name,
                focused = index == session.workspace.focusedIndex,
                empty = url.isBlank()
            )
        }
        updateLayoutButtons()
        updateAddress(session.host.currentUrl(session.focusedTabId().orEmpty()))
    }

    private fun updateLayoutButtons() {
        val modes = listOf(1, 2, 4)
        layoutButtons.forEachIndexed { index, button ->
            val selected = session.workspace.size() == modes[index]
            button.background = activity.roundBg(
                if (selected) Palette.accent else Palette.surface2,
                8,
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
        // 标签列表按需刷新，这里不重建界面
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

    companion object {
        private const val MENU_RELOAD = 1
        private const val MENU_NEW_TAB = 2
        private const val MENU_TABS = 3
        private const val MENU_DESKTOP = 4
        private const val MENU_COLLECT = 5
        private const val MENU_SETTINGS = 6
        private const val MENU_ABOUT = 7
    }
}
