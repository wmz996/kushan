package com.kushan.browser

import com.kushan.browser.tabs.Tab
import com.kushan.browser.tabs.TabSessionController
import com.kushan.browser.tabs.TabReleaseResult
import com.kushan.browser.tabs.TabSelectionController
import com.kushan.browser.workspace.WorkspaceController
import com.kushan.browser.ui.workspace.WorkspaceDialogs
import com.kushan.browser.ui.workspace.FloatingWorkspaceView
import com.kushan.browser.ui.workspace.SplitWorkspaceView
import com.kushan.browser.ui.tabs.TabOverviewAdapter
import com.kushan.browser.ui.tabs.TabOverviewItem
import com.kushan.browser.ui.tabs.TabOverviewFilter
import com.kushan.browser.ui.tabs.TabThumbnailScheduler
import com.kushan.browser.ui.tabs.TabFaviconCache
import com.kushan.browser.downloads.BrowserDownloadHandler
import com.kushan.browser.files.FileChooserCoordinator
import com.kushan.browser.navigation.IncomingShareHandler
import com.kushan.browser.navigation.NavigationController
import com.kushan.browser.navigation.AddressInputResolver
import com.kushan.browser.privacy.SitePermissionPromptController
import com.kushan.browser.web.BrowserChromeCallbacks
import com.kushan.browser.web.BrowserPageCoordinator
import com.kushan.browser.web.BrowserPageUi
import com.kushan.browser.web.BrowserWebChromeClient
import com.kushan.browser.web.BrowserWebViewClient

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.provider.Settings
import android.graphics.Bitmap
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.PermissionRequest
import android.webkit.GeolocationPermissions
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.SslErrorHandler
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.kushan.browser.overlay.OverlayBubbleService
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject

class BrowserActivity : AppCompatActivity() {

    private lateinit var container: FrameLayout
    private lateinit var urlEdit: EditText
    private lateinit var progress: ProgressBar
    private lateinit var tabPanel: View
    private lateinit var tabList: RecyclerView
    private lateinit var tabSearch: EditText
    private lateinit var tabEmpty: TextView
    private lateinit var tabAdapter: TabOverviewAdapter
    private lateinit var tabTouchHelper: ItemTouchHelper
    private lateinit var tabThumbnailScheduler: TabThumbnailScheduler
    private val tabFaviconCache = TabFaviconCache()
    private lateinit var btnTabs: TextView
    private lateinit var btnDesktop: TextView
    private lateinit var btnMenu: TextView
    private lateinit var btnExitSplit: TextView
    private lateinit var btnSelectTabs: TextView
    private lateinit var btnCloseSelectedTabs: TextView
    private val tabSelectionController = TabSelectionController()

    private lateinit var tabSessions: TabSessionController
    private val workspaceController = WorkspaceController()
    private lateinit var workspaceDialogs: WorkspaceDialogs
    private lateinit var floatingWorkspace: FloatingWorkspaceView
    private lateinit var splitWorkspaceView: SplitWorkspaceView
    private var isRestoringSession = false
    private val tabs: List<Tab> get() = tabSessions.tabs
    private val current: Tab? get() = tabSessions.current
    private val Tab.web: WebView get() = tabSessions.webView(id)
    private var desktop = true
    private var currentIcon: Bitmap? = null
    private var lastFind: String = ""
    /** 最近关闭的标签，供「重新打开」用，只在内存里，退出即清空 */
    private val closedTabs = ArrayDeque<Pair<String, String>>()

    private val fileChooserCoordinator = FileChooserCoordinator()
    private val addressInputResolver = AddressInputResolver(
        searchEngine = { Prefs.searchEngine },
        encodeQuery = { Uri.encode(it) }
    )
    private lateinit var sitePermissionPromptController: SitePermissionPromptController
    private val filePicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        fileChooserCoordinator.onPickerResult(result.resultCode, result.data)
    }

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (::sitePermissionPromptController.isInitialized) {
            sitePermissionPromptController.completeMediaRuntimePermissions(
                result.filterValues { granted -> granted }.keys
            )
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (::sitePermissionPromptController.isInitialized) {
            sitePermissionPromptController.completeLocationRuntimePermissions(
                result.filterValues { granted -> granted }.keys
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        desktop = Prefs.desktop
        setContentView(R.layout.activity_browser)
        sitePermissionPromptController = SitePermissionPromptController(
            activity = this,
            launchMediaPermissions = { permissions -> mediaPermissionLauncher.launch(permissions) },
            launchLocationPermissions = { permissions -> locationPermissionLauncher.launch(permissions) }
        )

        container = findViewById(R.id.web_container)
        tabSessions = TabSessionController(this, container, { desktop }, ::hook)
        splitWorkspaceView = SplitWorkspaceView(this, container, tabSessions, ::focusSplitTab)
        workspaceDialogs = WorkspaceDialogs(this, workspaceController) { refreshTabs() }
        urlEdit = findViewById(R.id.url_edit)
        progress = findViewById(R.id.progress)
        tabPanel = findViewById(R.id.tab_panel)
        tabList = findViewById(R.id.tab_list)
        tabSearch = findViewById(R.id.tab_search)
        tabEmpty = findViewById(R.id.tab_empty)
        btnTabs = findViewById(R.id.btn_tabs)
        btnDesktop = findViewById(R.id.btn_desktop)
        btnMenu = findViewById(R.id.btn_menu)
        btnExitSplit = findViewById(R.id.btn_exit_split)
        btnSelectTabs = findViewById(R.id.btn_select_tabs)
        btnCloseSelectedTabs = findViewById(R.id.btn_close_selected)
        floatingWorkspace = FloatingWorkspaceView(
            context = this,
            container = container,
            sessions = tabSessions,
            state = workspaceController.floatingWindows,
            onFocused = { tab ->
                urlEdit.setText(displayUrl(tab.url))
                updateNav()
            },
            onEmpty = {
                workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.TABS)
                tabSessions.setVisibleTabs(current?.let { setOf(it.id) }.orEmpty())
            },
            onChanged = ::saveTabs
        )

        tabList.layoutManager = LinearLayoutManager(this)
        tabAdapter = TabOverviewAdapter(
            onSelect = { tab -> select(tab); hideTabs() },
            onGroup = { tab -> workspaceDialogs.showTabGroupPicker(tab.id) },
            onSplit = ::chooseSplitPartner,
            onFloat = ::openFloating,
            onClose = ::closeTab,
            onRelease = ::confirmReleaseTab,
            onTogglePin = ::togglePinnedTab,
            onSwapTabs = tabSessions::swapTabs,
            canReorder = { tabSearch.text.isNullOrBlank() },
            onStartDrag = { holder -> tabTouchHelper.startDrag(holder) },
            onDragFinished = ::refreshTabs,
            onToggleSelection = ::toggleTabSelection,
            isSelectionMode = { tabSelectionController.isActive },
            displayUrl = ::displayUrl
        )
        tabList.adapter = tabAdapter
        tabTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun isLongPressDragEnabled(): Boolean = false

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                return tabAdapter.moveItem(
                    viewHolder.bindingAdapterPosition,
                    target.bindingAdapterPosition
                )
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

            override fun clearView(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ) {
                super.clearView(recyclerView, viewHolder)
                if (recyclerView === tabList && ::tabAdapter.isInitialized) {
                    tabAdapter.finishDrag()
                }
            }
        })
        tabTouchHelper.attachToRecyclerView(tabList)
        tabThumbnailScheduler = TabThumbnailScheduler(
            recyclerView = tabList,
            adapter = { tabAdapter },
            filteredTabs = ::filteredTabsForOverview,
            currentQuery = { tabSearch.text?.toString().orEmpty() },
            getLiveWebView = { tab -> tabSessions.peekWebView(tab.id) },
            canCapture = {
                !isFinishing && !isDestroyed &&
                    tabPanel.visibility == View.VISIBLE && hasWindowFocus()
            },
            onCaptured = ::refreshTabOverview
        )
        tabList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE && tabPanel.visibility == View.VISIBLE) {
                    tabThumbnailScheduler.schedule()
                }
            }
        })
        tabSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshTabOverview()
                if (tabPanel.visibility == View.VISIBLE) {
                    tabThumbnailScheduler.schedule()
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        findViewById<TextView>(R.id.btn_back).setOnClickListener { goBack() }
        findViewById<TextView>(R.id.btn_forward).setOnClickListener {
            current?.web?.let { if (it.canGoForward()) it.goForward() }
        }
        findViewById<TextView>(R.id.btn_reload).setOnClickListener { reload() }
        btnTabs.setOnClickListener { showTabs() }
        btnDesktop.setOnClickListener { toggleDesktop() }
        findViewById<TextView>(R.id.btn_home).setOnClickListener { goHome() }
        findViewById<TextView>(R.id.btn_sniff).setOnClickListener { doSniff() }
        findViewById<TextView>(R.id.btn_more).setOnClickListener { showMenu(anchorMore = true) }
        findViewById<TextView>(R.id.btn_close_tabs).setOnClickListener { hideTabs() }
        btnSelectTabs.setOnClickListener { setTabSelectionMode(!tabSelectionController.isActive) }
        btnCloseSelectedTabs.setOnClickListener { confirmCloseSelectedTabs() }
        findViewById<TextView>(R.id.btn_new_tab).setOnClickListener { newTab(Prefs.HOME, select = true); hideTabs() }
        findViewById<TextView>(R.id.btn_manage_groups).setOnClickListener { workspaceDialogs.showGroupManager() }
        btnExitSplit.setOnClickListener { exitSplitWorkspace() }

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

        // Consume the launch/share URL only on a fresh launch. Activity recreation
        // restores the complete saved tab session instead of reopening one URL.
        val startUrl = if (savedInstanceState == null) {
            IncomingShareHandler.extractUrl(intent)
        } else {
            null
        }
        isRestoringSession = true
        val restoredSession = try {
            restoreTabs(startUrl)
        } finally {
            isRestoringSession = false
        }
        if (restoredSession) {
            workspaceController.restore(Prefs.workspaceJson, tabs.map { it.id }.toSet())
        } else {
            workspaceController.clear()
        }
        applyWorkspaceLayout()
        refreshTabs()
    }

    // ---------------- 标签 ----------------

    private fun newTab(url: String, select: Boolean = true): Tab {
        when (workspaceController.mode) {
            com.kushan.browser.workspace.WorkspaceMode.SPLIT -> {
                clearSplitLayout()
                workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.TABS)
            }
            com.kushan.browser.workspace.WorkspaceMode.FLOATING -> {
                floatingWorkspace.exit()
                workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.TABS)
            }
            else -> Unit
        }
        val tab = tabSessions.create(url, select)
        refreshTabs()
        return tab
    }

    private fun select(tab: Tab, preserveSplit: Boolean = false) {
        if (!preserveSplit) {
            when (workspaceController.mode) {
                com.kushan.browser.workspace.WorkspaceMode.SPLIT -> {
                    clearSplitLayout()
                    workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.TABS)
                }
                com.kushan.browser.workspace.WorkspaceMode.FLOATING -> {
                    floatingWorkspace.exit()
                    workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.TABS)
                }
                else -> Unit
            }
        }
        tabSessions.select(tab, preserveVisible = preserveSplit)
        urlEdit.setText(displayUrl(tab.url))
        urlEdit.clearFocus()
        updateNav()
        refreshTabs()
    }

    private fun closeTab(tab: Tab) {
        if (Util.isHttp(tab.url) && !com.kushan.browser.web.LocalAssets.isLocal(tab.url)) {
            closedTabs.addLast(tab.title to tab.url)
            while (closedTabs.size > 12) closedTabs.removeFirst()
        }
        tabSelectionController.removeTab(tab.id)
        sitePermissionPromptController.cancelForTab(tab.id)
        val wasCurrent = current === tab
        val wasFloating = workspaceController.mode == com.kushan.browser.workspace.WorkspaceMode.FLOATING
        if (::tabThumbnailScheduler.isInitialized) tabThumbnailScheduler.remove(tab.id)
        tabFaviconCache.remove(tab.id)
        floatingWorkspace.removeTab(tab.id)
        val selected = tabSessions.close(tab, Prefs.HOME)
        if (tabs.none { it.id == tab.id }) workspaceController.removeTab(tab.id)
        if (workspaceController.mode != com.kushan.browser.workspace.WorkspaceMode.SPLIT && splitWorkspaceView.isShowing) {
            clearSplitLayout()
        }
        if (wasCurrent && selected != null) {
            if (wasFloating && workspaceController.mode == com.kushan.browser.workspace.WorkspaceMode.FLOATING) {
                floatingWorkspace.open(selected)
            } else {
                select(selected)
            }
        }
        refreshTabs()
    }

    private fun confirmReleaseTab(tab: Tab) {
        if (tab.id == current?.id ||
            tab.id in workspaceController.splitTabIds() ||
            workspaceController.floatingWindows.findByTab(tab.id) != null
        ) {
            toast("当前或工作区正在使用的网页不能释放")
            return
        }
        if (tab.isDiscarded) return

        AlertDialog.Builder(this)
            .setTitle("释放后台网页")
            .setMessage(
                "这会销毁该网页当前的运行实例，并中断正在进行的 AI 生成、页面加载、媒体播放和其他网页内任务。" +
                    "\n\n已经交给枯山下载器执行的下载任务独立运行，通常不会因释放网页而取消；网页自身管理的请求会中断。" +
                    "\n\n标签、标题和网址会保留。下次选择该标签时，会从当前网址重新加载。" +
                    "\n\n未提交的表单、页面内临时状态和网页历史回退记录不会保留。" +
                    "\n不会主动清除该网站的 Cookie 或本地存储数据。"
            )
            .setNegativeButton("取消", null)
            .setPositiveButton("释放网页") { _, _ ->
                when (tabSessions.releaseBackground(tab.id)) {
                    TabReleaseResult.RELEASED -> {
                        saveTabs()
                        refreshTabs()
                        toast("网页已释放；选择标签可重新加载")
                    }
                    TabReleaseResult.ALREADY_RELEASED -> {
                        refreshTabs()
                    }
                    TabReleaseResult.CURRENT_OR_VISIBLE -> {
                        toast("当前或正在显示的网页不能释放")
                    }
                    TabReleaseResult.NOT_FOUND -> {
                        refreshTabs()
                    }
                }
            }
            .show()
    }

    private fun togglePinnedTab(tab: Tab) {
        if (tabSessions.setPinned(tab.id, !tab.isPinned)) {
            refreshTabs()
            toast(if (tab.isPinned) "已固定到标签列表顶部" else "已取消固定")
        }
    }

    private fun toggleTabSelection(tab: Tab) {
        val validIds = tabs.map { it.id }.toSet()
        if (!tabSelectionController.toggle(tab.id, validIds)) return
        refreshTabOverview()
        updateTabSelectionControls()
    }

    private fun setTabSelectionMode(enabled: Boolean) {
        if (enabled) tabSelectionController.activate() else tabSelectionController.deactivate()
        updateTabSelectionControls()
        refreshTabOverview()
    }

    private fun updateTabSelectionControls() {
        if (!::btnSelectTabs.isInitialized || !::btnCloseSelectedTabs.isInitialized) return
        val selectionActive = tabSelectionController.isActive
        btnSelectTabs.text = if (selectionActive) "取消" else "多选"
        btnCloseSelectedTabs.visibility = if (selectionActive) View.VISIBLE else View.GONE
        btnCloseSelectedTabs.text = "关闭(${tabSelectionController.selectedTabIds.size})"
        btnCloseSelectedTabs.isEnabled = tabSelectionController.selectedTabIds.isNotEmpty()
        findViewById<TextView>(R.id.btn_manage_groups).visibility =
            if (selectionActive) View.GONE else View.VISIBLE
        findViewById<TextView>(R.id.btn_new_tab).visibility =
            if (selectionActive) View.GONE else View.VISIBLE
    }

    private fun confirmCloseSelectedTabs() {
        val selected = tabSelectionController.selectedTabs(tabs)
        if (selected.isEmpty()) {
            toast("请先选择要关闭的标签")
            updateTabSelectionControls()
            return
        }

        val count = selected.size
        AlertDialog.Builder(this)
            .setTitle("关闭所选标签")
            .setMessage(
                "将关闭所选的 $count 个标签。网页内正在进行的 AI 生成、表单操作和其他页面任务会中断。" +
                    "\n\n固定标签如果被选中，也会一并关闭。" +
                    "\n\n至少保留一个标签；如果所选标签包含最后一个标签，它会重置为枯山首页。"
            )
            .setNegativeButton("取消", null)
            .setPositiveButton("关闭所选") { _, _ ->
                val targetIds = selected.map { it.id }
                val activeId = current?.id
                // Close background targets first and the active target last, so selection
                // never accidentally switches to another tab that is about to be closed.
                targetIds.filter { it != activeId }.forEach { id ->
                    tabs.firstOrNull { it.id == id }?.let(::closeTab)
                }
                targetIds.filter { it == activeId }.forEach { id ->
                    tabs.firstOrNull { it.id == id }?.let(::closeTab)
                }
                setTabSelectionMode(false)
                refreshTabs()
            }
            .show()
    }

    private fun openFloating(tab: Tab) {
        if (workspaceController.mode == com.kushan.browser.workspace.WorkspaceMode.SPLIT) {
            exitSplitWorkspace()
        }
        workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.FLOATING)
        floatingWorkspace.open(tab)
        hideTabs()
        refreshTabs()
    }

    private fun refreshTabs() {
        btnTabs.text = tabs.size.toString()
        refreshTabOverview()
        updateNav()
        saveTabs()
    }

    private fun groupNamesByTabId(): Map<Int, String> =
        tabs.mapNotNull { tab ->
            workspaceController.groupForTab(tab.id)?.let { groupId ->
                workspaceController.groups.firstOrNull { it.id == groupId }?.name?.let { tab.id to it }
            }
        }.toMap()

    private fun filteredTabsForOverview(): List<Tab> =
        TabOverviewFilter.apply(
            tabs,
            groupNamesByTabId(),
            if (::tabSearch.isInitialized) tabSearch.text?.toString().orEmpty() else ""
        )

    private fun refreshTabOverview() {
        if (!::tabAdapter.isInitialized) return
        val groupNames = groupNamesByTabId()
        val filtered = TabOverviewFilter.apply(
            tabs,
            groupNames,
            if (::tabSearch.isInitialized) tabSearch.text?.toString().orEmpty() else ""
        )
        tabAdapter.submitItems(
            filtered.map { tab ->
                TabOverviewItem(
                    tab = tab,
                    groupName = groupNames[tab.id],
                    isCurrent = tab.id == current?.id,
                    isSplitPane = workspaceController.mode == com.kushan.browser.workspace.WorkspaceMode.SPLIT &&
                        tab.id in workspaceController.splitTabIds(),
                    isFloating = workspaceController.floatingWindows.findByTab(tab.id) != null,
                    isDiscarded = tab.isDiscarded,
                    isPinned = tab.isPinned,
                    isSelected = tab.id in tabSelectionController.selectedTabIds,
                    selectionMode = tabSelectionController.isActive,
                    favicon = tabFaviconCache[tab.id],
                    thumbnail = if (::tabThumbnailScheduler.isInitialized) tabThumbnailScheduler[tab.id] else null
                )
            }
        )
        updateTabSelectionControls()
        if (::tabEmpty.isInitialized) {
            val isEmpty = filtered.isEmpty()
            tabList.visibility = if (isEmpty) View.GONE else View.VISIBLE
            tabEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        }
    }

    private fun updateNav() {
        val t = current ?: return
        (findViewById<TextView>(R.id.btn_back)).alpha = if (t.web.canGoBack()) 1f else 0.3f
        (findViewById<TextView>(R.id.btn_forward)).alpha = if (t.web.canGoForward()) 1f else 0.3f
        btnDesktop.alpha = if (desktop) 1f else 0.35f
    }

    private fun saveTabs() {
        if (isRestoringSession) return
        try {
            Prefs.tabsJson = tabSessions.serializeSession()
            Prefs.workspaceJson = workspaceController.serialize()
        } catch (e: Exception) {
            // A transient serialization failure must not interrupt browser interaction.
        }
    }

    private fun restoreTabs(extra: String?): Boolean {
        if (extra != null) {
            newTab(extra, true)
            return false
        }
        val restored = try {
            tabSessions.restoreSession(Prefs.tabsJson)
        } catch (e: Exception) {
            false
        }
        if (!restored) newTab(Prefs.HOME, true)
        return restored
    }

    private fun showTabs() {
        refreshTabOverview()
        tabPanel.visibility = View.VISIBLE
        tabThumbnailScheduler.schedule()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::tabPanel.isInitialized && tabPanel.visibility == View.VISIBLE &&
            ::tabThumbnailScheduler.isInitialized
        ) {
            tabThumbnailScheduler.schedule()
        } else if (!hasFocus && ::tabThumbnailScheduler.isInitialized) {
            tabThumbnailScheduler.cancel()
        }
    }

    private fun chooseSplitPartner(primary: Tab) {
        if (workspaceController.mode == com.kushan.browser.workspace.WorkspaceMode.FLOATING) {
            floatingWorkspace.exit()
            workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.TABS)
        }
        if (tabs.size < 2) {
            toast("至少需要两个标签才能分屏")
            return
        }
        workspaceDialogs.showSplitPartnerPicker(primary.id, tabs) { secondaryId ->
            if (!workspaceController.activateSplit(primary.id, secondaryId)) {
                toast("无法建立分屏")
                return@showSplitPartnerPicker
            }
            tabs.firstOrNull { it.id == primary.id }?.let { tabSessions.select(it) }
            showSplitWorkspace()
            hideTabs()
            refreshTabs()
        }
    }

    private fun applyWorkspaceLayout() {
        when (workspaceController.mode) {
            com.kushan.browser.workspace.WorkspaceMode.SPLIT -> {
                val splitIds = workspaceController.splitTabIds()
                val splitIsValid = splitIds.size == 2 &&
                    splitIds.all { id -> tabs.any { it.id == id } }
                if (splitIsValid) {
                    showSplitWorkspace()
                } else {
                    workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.TABS)
                    clearSplitLayout()
                    tabSessions.setVisibleTabs(current?.let { setOf(it.id) }.orEmpty())
                }
            }
            com.kushan.browser.workspace.WorkspaceMode.FLOATING -> {
                clearSplitLayout()
                if (workspaceController.floatingWindows.all.isEmpty()) {
                    workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.TABS)
                    tabSessions.setVisibleTabs(current?.let { setOf(it.id) }.orEmpty())
                } else {
                    floatingWorkspace.restore(tabs)
                }
            }
            com.kushan.browser.workspace.WorkspaceMode.TABS -> {
                clearSplitLayout()
                tabSessions.setVisibleTabs(current?.let { setOf(it.id) }.orEmpty())
            }
        }
    }

    private fun showSplitWorkspace() {
        val ids = workspaceController.splitTabIds()
        if (ids.size != 2 || ids.any { id -> tabs.none { it.id == id } }) {
            workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.TABS)
            clearSplitLayout()
            return
        }

        if (splitWorkspaceView.show(ids, current?.id) == null) {
            workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.TABS)
            clearSplitLayout()
            return
        }
        btnExitSplit.visibility = View.VISIBLE
        current?.let { urlEdit.setText(displayUrl(it.url)) }
        updateNav()
    }

    private fun focusSplitTab(tabId: Int) {
        if (current?.id == tabId) return
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        if (!tabSessions.select(tab, preserveVisible = true)) return
        urlEdit.setText(displayUrl(tab.url))
        updateNav()
        refreshTabOverview()
        saveTabs()
    }

    private fun exitSplitWorkspace() {
        if (workspaceController.mode == com.kushan.browser.workspace.WorkspaceMode.SPLIT) {
            workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.TABS)
        }
        clearSplitLayout()
        tabSessions.setVisibleTabs(current?.let { setOf(it.id) }.orEmpty())
        refreshTabs()
    }

    private fun clearSplitLayout() {
        splitWorkspaceView.clear(current?.id)
        btnExitSplit.visibility = View.GONE
    }

    private fun hideTabs() {
        if (tabSelectionController.isActive) setTabSelectionMode(false)
        if (::tabThumbnailScheduler.isInitialized) tabThumbnailScheduler.cancel()
        tabPanel.visibility = View.GONE
    }


    // ---------------- WebView 钩子 ----------------

    @SuppressLint("SetJavaScriptEnabled")
    private fun hook(tab: Tab, w: WebView) {
        val pageCoordinator = BrowserPageCoordinator(
            ui = object : BrowserPageUi {
                override fun setLoading(progressValue: Int, visible: Boolean) {
                    progress.progress = progressValue
                    progress.visibility = if (visible) View.VISIBLE else View.GONE
                }

                override fun isAddressFocused(): Boolean = urlEdit.hasFocus()

                override fun setAddress(value: String) {
                    urlEdit.setText(value)
                }

                override fun updateNavigation() = this@BrowserActivity.updateNav()

                override fun refreshTabs() {
                    refreshTabOverview()
                }

                override fun showMessage(message: String) = toast(message)
            },
            isCurrent = { candidate -> candidate === current },
            desktopMode = { desktop },
            nightMode = { Prefs.night },
            displayUrl = ::displayUrl,
            isAsset = ::isAsset,
            afterLoad = { view, url ->
                afterLoad(view, url)
                // Mark previews stale after navigation; draw only for visible search results.
                tabThumbnailScheduler.remove(tab.id)
                if (tabPanel.visibility == View.VISIBLE) {
                    tabList.post { tabThumbnailScheduler.schedule() }
                    refreshTabOverview()
                }
            },
            saveHistory = { title, url -> Bookmarks.pushHistory(this, title, url) },
            shouldOverrideUrl = navigationController::shouldOverride
        )
        w.webViewClient = BrowserWebViewClient(tab, pageCoordinator)

        w.webChromeClient = BrowserWebChromeClient(tab, object : BrowserChromeCallbacks {
            override fun onCreateWindow(
                tab: Tab,
                isUserGesture: Boolean,
                resultMessage: Message?
            ): Boolean {
                if (!isUserGesture || resultMessage == null) return false
                val child = newTab("about:blank", select = true)
                val transport = resultMessage.obj as? WebView.WebViewTransport ?: run {
                    closeTab(child)
                    return false
                }
                transport.webView = child.web
                resultMessage.sendToTarget()
                hideTabs()
                return true
            }

            override fun onCloseWindow(window: WebView?) {
                val child = tabs.firstOrNull { tabSessions.peekWebView(it.id) === window } ?: return
                closeTab(child)
            }

            override fun onProgressChanged(tab: Tab, progressValue: Int) {
                if (tab === current) {
                    progress.progress = progressValue
                    progress.visibility = if (progressValue >= 100) View.GONE else View.VISIBLE
                }
            }

            override fun onReceivedTitle(tab: Tab, title: String?) {
                tab.title = title ?: ""
                floatingWorkspace.refreshTitle(tab)
                refreshTabOverview()
            }

            override fun onReceivedIcon(tab: Tab, icon: Bitmap?) {
                if (tabs.any { it.id == tab.id } && tabFaviconCache.put(tab.id, icon)) {
                    if (tab.id == current?.id) currentIcon = icon
                    refreshTabOverview()
                }
            }

            override fun onPermissionRequest(tab: Tab, request: PermissionRequest) {
                sitePermissionPromptController.requestMedia(tab.id, request)
            }

            override fun onGeolocationPermissionsShowPrompt(
                tab: Tab,
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                if (origin.isNullOrBlank() || callback == null) {
                    callback?.invoke(origin.orEmpty(), false, false)
                    return
                }
                sitePermissionPromptController.requestGeolocation(tab.id, origin, callback)
            }

            override fun onGeolocationPermissionsHidePrompt() {
                sitePermissionPromptController.hideGeolocationPrompt()
            }

            override fun onPermissionRequestCanceled(tab: Tab, request: PermissionRequest) {
                sitePermissionPromptController.cancelMediaRequest(request)
            }

            override fun onShowFileChooser(
                tab: Tab,
                callback: ValueCallback<Array<Uri>>?,
                params: WebChromeClient.FileChooserParams?
            ): Boolean {
                return try {
                    filePicker.launch(
                        fileChooserCoordinator.createChooserIntent(callback, params)
                    )
                    true
                } catch (e: Exception) {
                    fileChooserCoordinator.cancelPending()
                    false
                }
            }
        })

        w.setOnLongClickListener { v ->
            val hit = (v as? WebView)?.hitTestResult
            when (hit?.type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE,
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                    val link = hit.extra ?: return@setOnLongClickListener false
                    showLinkMenu(link)
                    true
                }
                WebView.HitTestResult.IMAGE_TYPE -> {
                    val img = hit.extra ?: return@setOnLongClickListener false
                    showImageMenu(img)
                    true
                }
                else -> false
            }
        }

        BrowserDownloadHandler { url, name ->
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
        }.attach(w)
    }

    private val navigationController by lazy {
        NavigationController { externalIntent -> startActivity(externalIntent) }
    }

    private fun afterLoad(view: WebView, url: String) {
        // 每个站点自己的缩放要在页面加载完后重新注入，CSS 注入不会跨导航保留
        try {
            val pct = Prefs.zoomFor(Util.host(url))
            if (pct != 100) Web.applyZoom(view, pct)
        } catch (e: Exception) {
        }
        if (url.startsWith(Prefs.HOME)) {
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
        u.startsWith(Prefs.HOME) || com.kushan.browser.web.LocalAssets.isLocal(u)

    private fun displayUrl(u: String): String = if (isAsset(u)) "" else u

    private fun navigate(input: String) {
        val target = addressInputResolver.resolve(input) ?: return
        val tab = current ?: newTab(Prefs.HOME)
        tab.web.loadUrl(target)
        urlEdit.clearFocus()
    }

    private fun reload() {
        current?.web?.reload()
    }

    private fun goBack() {
        val t = current ?: return
        if (t.web.canGoBack()) t.web.goBack()
        else if (tabs.size > 1) closeTab(t)
        else if (!isAsset(t.url)) t.web.loadUrl(Prefs.HOME)
    }

    private fun goHome() {
        val t = current ?: run {
            newTab(Prefs.HOME, true)
            return
        }
        tabSessions.select(t)
        t.web.loadUrl(Prefs.HOME)
        urlEdit.setText("")
        urlEdit.clearFocus()
        updateNav()
    }

    private fun closeCurrent() {
        val t = current ?: return
        closeTab(t)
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
        val pop = PopupMenu(this, btnMenu)
        val t = current
        pop.menu.add(0, 1, 0, if (desktop) "切换到手机版" else "切换到桌面版")
        pop.menu.add(0, 2, 1, if (Prefs.night) "关闭夜间模式" else "夜间模式")
        pop.menu.add(0, 3, 2, "页面缩放")
        pop.menu.add(0, 4, 3, "页内查找")
        pop.menu.add(0, 5, 4, "回到主页")
        pop.menu.add(0, 6, 5, "添加到桌面")
        pop.menu.add(0, 7, 6, "新建标签页")
        pop.menu.add(0, 8, 7, "收藏本页")
        pop.menu.add(0, 9, 8, "关闭当前标签")
        pop.menu.add(0, 10, 9, "书签 / 历史")
        val sub = pop.menu.addSubMenu(0, 20, 10, "工具")
        sub.add(0, 11, 0, "资源嗅探")
        sub.add(0, 12, 1, "阅读模式")
        sub.add(0, 13, 2, "翻译此页")
        sub.add(0, 14, 3, "还原翻译")
        sub.add(0, 15, 4, "加入首页快捷")
        pop.menu.add(0, 16, 11, "复制链接")
        pop.menu.add(0, 17, 12, "分享")
        pop.menu.add(0, 19, 13, "悬浮窗搜索")
        pop.menu.add(0, 20, 14, "下载内容")
        if (closedTabs.isNotEmpty()) pop.menu.add(0, 21, 15, "重新打开关闭的标签")
        pop.menu.add(0, 18, 16, "设置")

        pop.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> toggleDesktop()
                2 -> {
                    Prefs.night = !Prefs.night
                    t?.web?.let { Web.applyNight(it, Prefs.night) }
                }
                3 -> showZoom()
                4 -> showFind()
                5 -> goHome()
                6 -> addToHome()
                7 -> newTab(Prefs.HOME, true)
                8 -> bookmarkCurrent()
                9 -> closeCurrent()
                10 -> startActivity(Intent(this, BookmarksActivity::class.java))
                11 -> doSniff()
                12 -> doReader()
                13 -> doTranslate()
                14 -> doRestoreTranslate()
                15 -> addQuick()
                16 -> copy(t?.url ?: "")
                17 -> share(t?.url ?: "")
                18 -> startActivity(Intent(this, SettingsActivity::class.java))
                19 -> toggleOverlay()
                20 -> showDownloads()
                21 -> reopenClosed()
            }
            true
        }
        pop.show()
    }

    // ---------------- 缩放 / 查找 / 收藏 / 桌面快捷方式 ----------------

    private fun showZoom() {
        val t = current ?: return
        val host = Util.host(t.url)
        val current = Prefs.zoomFor(host)
        val sb = SeekBar(this)
        sb.max = 15
        sb.progress = ((current - 50) / 10).coerceIn(0, 15)
        val label = TextView(this)
        label.text = "$current%"
        label.setTextColor(android.graphics.Color.parseColor("#E8EDEA"))
        label.textSize = 14f
        label.setPadding(Util.dp(this, 20f), Util.dp(this, 8f), Util.dp(this, 20f), 0)
        val hint = TextView(this)
        hint.text = if (host.isBlank()) "对所有网站生效" else "仅对 $host 生效"
        hint.setTextColor(android.graphics.Color.parseColor("#6C7773"))
        hint.textSize = 12f
        hint.setPadding(Util.dp(this, 20f), Util.dp(this, 2f), Util.dp(this, 20f), 0)
        sb.setPadding(Util.dp(this, 16f), Util.dp(this, 6f), Util.dp(this, 16f), 0)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                label.text = "${50 + progress * 10}%"
            }

            override fun onStartTrackingTouch(s: SeekBar?) = Unit
            override fun onStopTrackingTouch(s: SeekBar?) = Unit
        })
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.addView(label)
        box.addView(hint)
        box.addView(sb)
        AlertDialog.Builder(this)
            .setTitle("页面缩放")
            .setView(box)
            .setNegativeButton("取消", null)
            .setNeutralButton("恢复 100%") { _, _ ->
                Prefs.setZoomFor(host, 100)
                Web.applyZoom(t.web, 100)
                toast("已恢复 100%")
            }
            .setPositiveButton("应用") { _, _ ->
                val pct = 50 + sb.progress * 10
                Prefs.setZoomFor(host, pct)
                Web.applyZoom(t.web, pct)
                toast("缩放 $pct%")
            }
            .show()
    }

    private fun showFind() {
        val t = current ?: return
        val et = EditText(this)
        et.hint = "要查找的文字"
        et.setText(lastFind)
        et.setTextColor(android.graphics.Color.parseColor("#E8EDEA"))
        et.setPadding(Util.dp(this, 20f), Util.dp(this, 8f), Util.dp(this, 20f), Util.dp(this, 8f))
        val wrap = LinearLayout(this)
        wrap.setPadding(Util.dp(this, 8f), Util.dp(this, 6f), Util.dp(this, 8f), 0)
        wrap.addView(et)
        val dlg = AlertDialog.Builder(this)
            .setTitle("页内查找")
            .setView(wrap)
            .setNegativeButton("关闭", null)
            .setNeutralButton("上一个", null)
            .setPositiveButton("下一个", null)
            .create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                lastFind = et.text.toString()
                findStep(t.web, lastFind, false)
            }
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                lastFind = et.text.toString()
                findStep(t.web, lastFind, true)
            }
        }
        dlg.show()
    }

    /** Blink 支持 window.find，够用且不用自己实现高亮 */
    private fun findStep(w: WebView, q: String, back: Boolean) {
        if (q.isBlank()) return
        val js = "(function(){try{return window.find(" +
                JSONObject.quote(q) + ",false," + back + ",true,false,true,false)?'1':'0';}catch(e){return '0';}})()"
        Js.eval(w, js) { r ->
            if (r == null || r != "1") toast("没有找到「$q」")
        }
    }

    private fun bookmarkCurrent() {
        val t = current ?: return
        val url = t.url
        if (!Util.isHttp(url) || com.kushan.browser.web.LocalAssets.isLocal(url)) {
            toast("这个页面不能收藏")
            return
        }
        val existing = Bookmarks.find(this, url)
        if (existing != null) {
            val where = if (existing.folder.isBlank()) "未分类" else existing.folder
            AlertDialog.Builder(this)
                .setTitle("已经收藏过了")
                .setMessage("当前在「$where」")
                .setNegativeButton("取消", null)
                .setNeutralButton("取消收藏") { _, _ ->
                    Bookmarks.remove(this, url)
                    toast("已取消收藏")
                }
                .setPositiveButton("换个文件夹") { _, _ -> pickFolderFor(t.title, url) }
                .show()
            return
        }
        pickFolderFor(t.title, url)
    }

    private fun pickFolderFor(title: String, url: String) {
        val folders = Bookmarks.folders(this)
        val names = ArrayList<String>()
        names.add("未分类（根目录）")
        names.addAll(folders)
        names.add("＋ 新建文件夹…")
        AlertDialog.Builder(this)
            .setTitle("收藏到")
            .setItems(names.toTypedArray()) { _, i ->
                when {
                    i == 0 -> {
                        if (Bookmarks.add(this, title, url, Bookmarks.ROOT)) toast("已收藏")
                        else toast("收藏失败")
                    }
                    i == names.size - 1 -> {
                        val et = EditText(this)
                        et.hint = "文件夹名称"
                        et.setTextColor(android.graphics.Color.parseColor("#E8EDEA"))
                        AlertDialog.Builder(this)
                            .setTitle("新建文件夹")
                            .setView(et)
                            .setNegativeButton("取消", null)
                            .setPositiveButton("创建") { _, _ ->
                                val name = et.text.toString().trim().replace("/", "-")
                                if (name.isNotBlank()) {
                                    Bookmarks.createFolder(this, name)
                                    if (Bookmarks.add(this, title, url, name)) toast("已收藏到「$name」")
                                    else toast("收藏失败")
                                }
                            }
                            .show()
                    }
                    else -> {
                        if (Bookmarks.add(this, title, url, names[i])) toast("已收藏到「${names[i]}」")
                        else toast("收藏失败")
                    }
                }
            }
            .show()
    }

    private fun addToHome() {
        val t = current ?: return
        if (!Util.isHttp(t.url) || com.kushan.browser.web.LocalAssets.isLocal(t.url)) {
            toast("内置页面不需要添加")
            return
        }
        toast("正在读取站点信息…")
        Pwa.probe(t.web) { info ->
            if (info == null) {
                toast("读不到这个页面")
                return@probe
            }
            Pwa.install(this, info, currentIcon) { ok, msg ->
                toast(msg)
                if (!ok) return@install
            }
        }
    }

    // ---------------- 悬浮窗 / 下载记录 / 关闭的标签 ----------------

    private fun toggleOverlay() {
        if (OverlayBubbleService.running) {
            stopService(Intent(this, OverlayBubbleService::class.java))
            toast("悬浮窗已关闭")
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            toast("先允许「显示在其他应用上层」，再回来点一次")
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (e: Exception) {
            }
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, "android.permission.POST_NOTIFICATIONS") !=
            PackageManager.PERMISSION_GRANTED
        ) {
            try {
                requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 901)
            } catch (e: Exception) {
            }
        }
        try {
            ContextCompat.startForegroundService(
                this,
                Intent(this, OverlayBubbleService::class.java)
                    .setAction(OverlayBubbleService.ACTION_START)
            )
            toast("悬浮球已开启，切到别的应用也能看到")
        } catch (e: Exception) {
            toast("启动失败：${e.message}")
        }
    }

    private fun reopenClosed() {
        val last = closedTabs.removeLastOrNull()
        if (last == null) {
            toast("没有可恢复的标签")
            return
        }
        newTab(last.second, true)
        if (last.first.isNotBlank()) current?.title = last.first
        refreshTabs()
    }

    private fun showDownloads() {
        val items = DownloadStore.list(this)
        if (items.isEmpty()) {
            toast("还没有下载记录")
            return
        }
        val labels = items.map { r ->
            val when_ = android.text.format.DateFormat.format("MM-dd HH:mm", r.time)
            "${r.name}\n$when_ · ${r.where}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("下载内容")
            .setItems(labels) { _, i -> openDownload(items[i]) }
            .setNeutralButton("清空记录") { _, _ ->
                DownloadStore.clear(this)
                toast("已清空")
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun openDownload(r: DownloadRecord) {
        if (r.uri.isNotBlank()) {
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(r.uri), Util.mimeOf(r.name))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                return
            } catch (e: Exception) {
            }
        }
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("path", r.where + "/" + r.name))
        toast("已复制文件路径，去文件管理器里粘贴定位")
    }

    private fun showLinkMenu(link: String) {
        AlertDialog.Builder(this)
            .setTitle(link.take(60))
            .setItems(arrayOf("在新标签打开", "复制链接", "分享链接")) { _, i ->
                when (i) {
                    0 -> newTab(link, true)
                    1 -> copy(link)
                    2 -> share(link)
                }
            }
            .show()
    }

    private fun showImageMenu(img: String) {
        AlertDialog.Builder(this)
            .setTitle(img.take(60))
            .setItems(arrayOf("保存图片", "在新标签打开", "复制图片地址")) { _, i ->
                when (i) {
                    0 -> Downloader.download(this, img, Util.fileName(img, "jpg")) { saved ->
                        if (saved == null) toast("保存失败") else toast("已保存 ${saved.name} → ${saved.where}")
                    }
                    1 -> newTab(img, true)
                    2 -> copy(img)
                }
            }
            .show()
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
        current?.let { Prefs.lastUrl = it.url }
        tabSessions.pauseAll()
        saveTabs()
    }

    override fun onResume() {
        super.onResume()
        tabSessions.resumeAll()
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
        IncomingShareHandler.extractUrl(intent)?.let { newTab(it, true) }
    }


    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        when (workspaceController.mode) {
            com.kushan.browser.workspace.WorkspaceMode.SPLIT -> {
                // Rebuild pane arrangement while reusing the same WebView instances.
                showSplitWorkspace()
            }
            com.kushan.browser.workspace.WorkspaceMode.FLOATING -> container.post {
                // Wait until Android has applied the new content bounds after rotation.
                floatingWorkspace.onViewportChanged()
            }
            else -> Unit
        }
    }

    override fun onBackPressed() {
        if (tabPanel.visibility == View.VISIBLE) {
            hideTabs()
            return
        }
        if (workspaceController.mode == com.kushan.browser.workspace.WorkspaceMode.SPLIT) {
            exitSplitWorkspace()
            return
        }
        if (workspaceController.mode == com.kushan.browser.workspace.WorkspaceMode.FLOATING) {
            floatingWorkspace.exit()
            workspaceController.setMode(com.kushan.browser.workspace.WorkspaceMode.TABS)
            refreshTabs()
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
        floatingWorkspace.destroy()
        if (::tabThumbnailScheduler.isInitialized) tabThumbnailScheduler.clear()
        tabFaviconCache.clear()
        fileChooserCoordinator.cancelPending()
        sitePermissionPromptController.destroy()
        tabSessions.destroy()
        super.onDestroy()
    }
}
