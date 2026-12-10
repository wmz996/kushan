package com.kushan.browser

import com.kushan.browser.tabs.Tab
import com.kushan.browser.tabs.TabSessionController
import com.kushan.browser.tabs.TabReleaseResult
import com.kushan.browser.tabs.TabSelectionController
import com.kushan.browser.workspace.WorkspaceController
import com.kushan.browser.ui.workspace.WorkspaceDialogs
import com.kushan.browser.ui.workspace.FloatingWorkspaceView
import com.kushan.browser.ui.tabs.TabOverviewAdapter
import com.kushan.browser.ui.tabs.TabOverviewItem
import com.kushan.browser.ui.tabs.TabOverviewFilter
import com.kushan.browser.ui.tabs.TabThumbnailCache
import com.kushan.browser.ui.tabs.TabFaviconCache
import com.kushan.browser.downloads.BrowserDownloadHandler
import com.kushan.browser.files.FileChooserCoordinator
import com.kushan.browser.navigation.IncomingShareHandler
import com.kushan.browser.navigation.NavigationController
import com.kushan.browser.privacy.SiteMediaPermissionCoordinator
import com.kushan.browser.privacy.SiteGeolocationPermissionCoordinator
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
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.text.Editable
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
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
    private val tabThumbnailCache = TabThumbnailCache()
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
    private var splitRoot: LinearLayout? = null
    private var renderedSplitIds: List<Int>? = null
    private var isRestoringSession = false
    private val tabs: List<Tab> get() = tabSessions.tabs
    private val current: Tab? get() = tabSessions.current
    private val Tab.web: WebView get() = tabSessions.webView(id)
    private var desktop = true

    private val fileChooserCoordinator = FileChooserCoordinator()
    private val siteMediaPermissionCoordinator = SiteMediaPermissionCoordinator()
    private val siteGeolocationPermissionCoordinator = SiteGeolocationPermissionCoordinator()
    private var pendingSiteGeolocationPermissionDialog: AlertDialog? = null
    private var pendingSiteGeolocationPermissionTabId: Int? = null
    private var pendingSiteGeolocationPermissionOrigin: String? = null
    private var pendingSiteMediaPermissionRequest: PermissionRequest? = null
    private var pendingSiteMediaPermissionDialog: AlertDialog? = null
    private var pendingSiteMediaPermissionTabId: Int? = null
    private val filePicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        fileChooserCoordinator.onPickerResult(result.resultCode, result.data)
    }

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        siteMediaPermissionCoordinator.complete(
            result.filterValues { granted -> granted }.keys
        )
        pendingSiteMediaPermissionRequest = null
        pendingSiteMediaPermissionTabId = null
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        siteGeolocationPermissionCoordinator.complete(
            result.filterValues { granted -> granted }.keys
        )
        pendingSiteGeolocationPermissionTabId = null
        pendingSiteGeolocationPermissionOrigin = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        desktop = Prefs.desktop
        setContentView(R.layout.activity_browser)

        container = findViewById(R.id.web_container)
        tabSessions = TabSessionController(this, container, { desktop }, ::hook)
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
        tabList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE && tabPanel.visibility == View.VISIBLE) {
                    recyclerView.post { captureMissingTabThumbnails() }
                }
            }
        })
        tabSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshTabOverview()
                if (tabPanel.visibility == View.VISIBLE) {
                    tabList.post { captureMissingTabThumbnails() }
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
        tabSelectionController.removeTab(tab.id)
        siteMediaPermissionCoordinator.cancelForTab(tab.id)
        siteGeolocationPermissionCoordinator.cancelForTab(tab.id)
        if (pendingSiteGeolocationPermissionTabId == tab.id) {
            pendingSiteGeolocationPermissionDialog?.dismiss()
            pendingSiteGeolocationPermissionDialog = null
            pendingSiteGeolocationPermissionTabId = null
            pendingSiteGeolocationPermissionOrigin = null
        }
        if (pendingSiteMediaPermissionTabId == tab.id) {
            pendingSiteMediaPermissionDialog?.dismiss()
            pendingSiteMediaPermissionDialog = null
            pendingSiteMediaPermissionRequest = null
            pendingSiteMediaPermissionTabId = null
        }
        val wasCurrent = current === tab
        val wasFloating = workspaceController.mode == com.kushan.browser.workspace.WorkspaceMode.FLOATING
        tabThumbnailCache.remove(tab.id)
        tabFaviconCache.remove(tab.id)
        floatingWorkspace.removeTab(tab.id)
        val selected = tabSessions.close(tab, Prefs.HOME)
        if (tabs.none { it.id == tab.id }) workspaceController.removeTab(tab.id)
        if (workspaceController.mode != com.kushan.browser.workspace.WorkspaceMode.SPLIT && splitRoot != null) {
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
                    thumbnail = tabThumbnailCache[tab.id]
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

    private fun visibleTabsForPreviews(): List<Tab> {
        val layout = tabList.layoutManager as? LinearLayoutManager
            ?: return filteredTabsForOverview().take(3)
        val first = layout.findFirstVisibleItemPosition()
        val last = layout.findLastVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION || last == RecyclerView.NO_POSITION) {
            return filteredTabsForOverview().take(3)
        }
        return tabAdapter.tabsBetweenPositions(first, last)
    }

    /** Capture only on-screen cards, one WebView per UI turn. */
    private fun captureMissingTabThumbnails(
        index: Int = 0,
        snapshot: List<Tab> = visibleTabsForPreviews(),
        expectedQuery: String = if (::tabSearch.isInitialized) tabSearch.text?.toString().orEmpty() else ""
    ) {
        if (
            !::tabSearch.isInitialized ||
            isFinishing || isDestroyed ||
            tabPanel.visibility != View.VISIBLE ||
            !hasWindowFocus() ||
            expectedQuery != tabSearch.text?.toString().orEmpty() ||
            index >= snapshot.size
        ) return

        val tab = snapshot[index]
        if (tab.isDiscarded || tabThumbnailCache[tab.id] != null) {
            container.post { captureMissingTabThumbnails(index + 1, snapshot, expectedQuery) }
            return
        }
        val webView = runCatching { tab.web }.getOrNull()
        if (webView == null) {
            container.post { captureMissingTabThumbnails(index + 1, snapshot, expectedQuery) }
            return
        }
        webView.post {
            if (
                ::tabSearch.isInitialized &&
                !isFinishing && !isDestroyed &&
                hasWindowFocus() &&
                tabPanel.visibility == View.VISIBLE &&
                expectedQuery == tabSearch.text?.toString().orEmpty() &&
                tabs.any { it.id == tab.id } &&
                tabThumbnailCache[tab.id] == null
            ) {
                tabThumbnailCache.capture(tab.id, webView)
                refreshTabOverview()
            }
            container.post { captureMissingTabThumbnails(index + 1, snapshot, expectedQuery) }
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
        tabList.post { captureMissingTabThumbnails() }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::tabPanel.isInitialized && tabPanel.visibility == View.VISIBLE) {
            tabList.post { captureMissingTabThumbnails() }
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

        clearSplitLayout()
        val active = tabs.firstOrNull { it.id == current?.id && it.id in ids }
            ?: tabs.first { it.id == ids.first() }
        tabSessions.select(active)

        val split = LinearLayout(this).apply {
            orientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                LinearLayout.HORIZONTAL
            } else {
                LinearLayout.VERTICAL
            }
        }
        val primaryPane = FrameLayout(this)
        val secondaryPane = FrameLayout(this)
        val primaryParams: LinearLayout.LayoutParams
        val secondaryParams: LinearLayout.LayoutParams
        if (split.orientation == LinearLayout.HORIZONTAL) {
            primaryParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            secondaryParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            primaryParams.marginEnd = dp(1)
            secondaryParams.marginStart = dp(1)
        } else {
            primaryParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            secondaryParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            primaryParams.bottomMargin = dp(1)
            secondaryParams.topMargin = dp(1)
        }
        split.addView(primaryPane, primaryParams)
        split.addView(secondaryPane, secondaryParams)
        split.setBackgroundColor(Color.parseColor("#2A3034"))
        container.addView(
            split,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val primaryId = ids[0]
        val secondaryId = ids[1]
        tabSessions.attachTo(primaryId, primaryPane)
        tabSessions.attachTo(secondaryId, secondaryPane)
        tabSessions.webView(primaryId).setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) focusSplitTab(primaryId)
            false
        }
        tabSessions.webView(secondaryId).setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) focusSplitTab(secondaryId)
            false
        }
        tabSessions.setVisibleTabs(ids.toSet())
        splitRoot = split
        renderedSplitIds = ids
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
        val ids = renderedSplitIds.orEmpty()
        ids.forEach { id ->
            if (tabs.any { it.id == id }) {
                tabSessions.webView(id).setOnTouchListener(null)
                tabSessions.attachTo(id, container)
            }
        }
        splitRoot?.let { container.removeView(it) }
        splitRoot = null
        renderedSplitIds = null
        btnExitSplit.visibility = View.GONE
        tabSessions.setVisibleTabs(current?.let { setOf(it.id) }.orEmpty())
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun hideTabs() {
        if (tabSelectionController.isActive) setTabSelectionMode(false)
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
                tabThumbnailCache.remove(tab.id)
                val isVisibleResult = tabPanel.visibility == View.VISIBLE &&
                    visibleTabsForPreviews().any { it.id == tab.id }
                if (isVisibleResult) {
                    view.post {
                        if (
                            !isFinishing && !isDestroyed &&
                            hasWindowFocus() &&
                            tabPanel.visibility == View.VISIBLE &&
                            filteredTabsForOverview().any { it.id == tab.id } &&
                            tabs.any { it.id == tab.id }
                        ) {
                            tabThumbnailCache.capture(tab.id, view)
                            refreshTabOverview()
                        }
                    }
                } else if (tabPanel.visibility == View.VISIBLE) {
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

            override fun onReceivedIcon(tab: Tab, icon: android.graphics.Bitmap?) {
                if (tabs.any { it.id == tab.id } && tabFaviconCache.put(tab.id, icon)) {
                    refreshTabOverview()
                }
            }

            override fun onPermissionRequest(tab: Tab, request: PermissionRequest) {
                handleSiteMediaPermission(tab, request)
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
                handleSiteGeolocationPermission(tab, origin, callback)
            }

            override fun onGeolocationPermissionsHidePrompt(tab: Tab, origin: String?) {
                siteGeolocationPermissionCoordinator.cancel(tab.id, origin)
                if (pendingSiteGeolocationPermissionTabId == tab.id &&
                    (origin.isNullOrBlank() || origin == pendingSiteGeolocationPermissionOrigin)
                ) {
                    pendingSiteGeolocationPermissionDialog?.dismiss()
                    pendingSiteGeolocationPermissionDialog = null
                    pendingSiteGeolocationPermissionTabId = null
                    pendingSiteGeolocationPermissionOrigin = null
                }
            }

            override fun onPermissionRequestCanceled(tab: Tab, request: PermissionRequest) {
                siteMediaPermissionCoordinator.cancel(request)
                if (pendingSiteMediaPermissionRequest === request) {
                    pendingSiteMediaPermissionDialog?.dismiss()
                    pendingSiteMediaPermissionDialog = null
                    pendingSiteMediaPermissionRequest = null
                    pendingSiteMediaPermissionTabId = null
                }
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

    private fun handleSiteMediaPermission(tab: Tab, request: PermissionRequest) {
        if (siteGeolocationPermissionCoordinator.hasPending) {
            runCatching { request.deny() }
            toast("另一个网站权限请求尚未处理")
            return
        }
        val prompt = siteMediaPermissionCoordinator.begin(tab.id, request) { permission ->
            checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        } ?: run {
            toast("来源不安全、资源不支持，或已有权限请求正在处理")
            return
        }

        pendingSiteMediaPermissionRequest = request
        pendingSiteMediaPermissionTabId = tab.id
        val dialog = AlertDialog.Builder(this)
            .setTitle("网站权限请求")
            .setMessage(
                "${prompt.origin} 请求使用：${prompt.labels.joinToString("、")}。" +
                    "\n\n只有此请求列出的资源会被授权；Android 系统权限也必须允许。" +
                    "\n\n枯山不会自动允许其他网站访问摄像头或麦克风。"
            )
            .setNegativeButton("拒绝") { _, _ ->
                siteMediaPermissionCoordinator.deny()
                pendingSiteMediaPermissionRequest = null
                pendingSiteMediaPermissionTabId = null
            }
            .setPositiveButton("继续") { _, _ ->
                if (prompt.androidPermissionsToRequest.isEmpty()) {
                    siteMediaPermissionCoordinator.complete(emptySet())
                    pendingSiteMediaPermissionRequest = null
                    pendingSiteMediaPermissionTabId = null
                } else {
                    try {
                        mediaPermissionLauncher.launch(prompt.androidPermissionsToRequest)
                    } catch (_: Exception) {
                        siteMediaPermissionCoordinator.deny()
                        pendingSiteMediaPermissionRequest = null
                        pendingSiteMediaPermissionTabId = null
                        toast("无法请求 Android 系统权限")
                    }
                }
            }
            .setOnCancelListener {
                siteMediaPermissionCoordinator.deny()
                pendingSiteMediaPermissionRequest = null
                pendingSiteMediaPermissionTabId = null
            }
            .create()
        pendingSiteMediaPermissionDialog = dialog
        dialog.setOnDismissListener {
            if (pendingSiteMediaPermissionDialog === dialog) {
                pendingSiteMediaPermissionDialog = null
            }
        }
        dialog.show()
    }

    private fun handleSiteGeolocationPermission(
        tab: Tab,
        origin: String,
        callback: GeolocationPermissions.Callback
    ) {
        if (pendingSiteMediaPermissionRequest != null) {
            runCatching { callback.invoke(origin, false, false) }
            toast("另一个网站权限请求尚未处理")
            return
        }

        val prompt = siteGeolocationPermissionCoordinator.begin(
            tabId = tab.id,
            origin = origin,
            callback = callback,
            hasAndroidPermission = { permission ->
                checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
            }
        ) ?: run {
            toast("位置请求来源不安全，或另一个位置请求尚未处理")
            return
        }

        pendingSiteGeolocationPermissionTabId = tab.id
        pendingSiteGeolocationPermissionOrigin = origin
        val dialog = AlertDialog.Builder(this)
            .setTitle("网站位置权限")
            .setMessage(
                "${prompt.origin} 请求获取当前位置。" +
                    "\n\n你可以在 Android 系统权限弹窗中选择大致位置或精确位置。" +
                    "\n\n本次网站授权不会被记住；下一次请求仍需要你确认。枯山不会申请后台位置权限。"
            )
            .setNegativeButton("拒绝") { _, _ ->
                siteGeolocationPermissionCoordinator.deny()
                pendingSiteGeolocationPermissionTabId = null
                pendingSiteGeolocationPermissionOrigin = null
            }
            .setPositiveButton("继续") { _, _ ->
                if (prompt.androidPermissionsToRequest.isEmpty()) {
                    siteGeolocationPermissionCoordinator.complete(emptySet())
                    pendingSiteGeolocationPermissionTabId = null
                    pendingSiteGeolocationPermissionOrigin = null
                } else {
                    try {
                        locationPermissionLauncher.launch(prompt.androidPermissionsToRequest)
                    } catch (_: Exception) {
                        siteGeolocationPermissionCoordinator.deny()
                        pendingSiteGeolocationPermissionTabId = null
                        pendingSiteGeolocationPermissionOrigin = null
                        toast("无法请求 Android 位置权限")
                    }
                }
            }
            .setOnCancelListener {
                siteGeolocationPermissionCoordinator.deny()
                pendingSiteGeolocationPermissionTabId = null
                pendingSiteGeolocationPermissionOrigin = null
            }
            .create()
        pendingSiteGeolocationPermissionDialog = dialog
        dialog.setOnDismissListener {
            if (pendingSiteGeolocationPermissionDialog === dialog) {
                pendingSiteGeolocationPermissionDialog = null
            }
        }
        dialog.show()
    }

    private val navigationController by lazy {
        NavigationController { externalIntent -> startActivity(externalIntent) }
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
        tabThumbnailCache.clear()
        tabFaviconCache.clear()
        fileChooserCoordinator.cancelPending()
        siteMediaPermissionCoordinator.deny()
        siteGeolocationPermissionCoordinator.deny()
        pendingSiteGeolocationPermissionDialog?.dismiss()
        pendingSiteGeolocationPermissionDialog = null
        pendingSiteGeolocationPermissionTabId = null
        pendingSiteGeolocationPermissionOrigin = null
        pendingSiteMediaPermissionDialog = null
        pendingSiteMediaPermissionRequest = null
        pendingSiteMediaPermissionTabId = null
        tabSessions.destroy()
        super.onDestroy()
    }
}
