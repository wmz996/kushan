package com.kushan.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.kushan.ai.Reader
import com.kushan.ai.Sites
import com.kushan.app.session.BrowserSession
import com.kushan.core.model.CollectedReply
import com.kushan.core.storage.CollectStore
import com.kushan.core.storage.Prefs
import com.kushan.core.storage.SessionStore
import com.kushan.core.util.Time
import com.kushan.core.util.Urls

/** 所有弹层集中在这里，避免各页面各写一套样式。 */
object Sheets {

    private fun titleView(ctx: Context, text: String): TextView =
        ctx.textView(text, 15f, Palette.text, true).apply {
            setPadding(0, ctx.dp(4), 0, ctx.dp(2))
        }

    private fun hintView(ctx: Context, text: String): TextView =
        ctx.textView(text, 11f, Palette.textDim).apply {
            setPadding(0, 0, 0, ctx.dp(10))
        }

    private fun row(
        ctx: Context,
        title: String,
        subtitle: String,
        dotColor: Int?,
        trailing: String? = null,
        onClick: () -> Unit
    ): LinearLayout {
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, ctx.dp(10), 0, ctx.dp(10))
            isClickable = true
            setOnClickListener { onClick() }
        }
        if (dotColor != null) {
            container.addView(View(ctx).apply { background = ctx.roundBg(dotColor, 5) },
                LinearLayout.LayoutParams(ctx.dp(8), ctx.dp(8)).apply { marginEnd = ctx.dp(10) })
        }
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(ctx.textView(title, 13f, Palette.text, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (subtitle.isNotBlank()) {
            texts.addView(ctx.textView(subtitle, 10f, Palette.textDim).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, ctx.dp(2), 0, 0)
            })
        }
        container.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (trailing != null) {
            container.addView(ctx.textView(trailing, 16f, Palette.textDim).apply {
                gravity = Gravity.CENTER
                setPadding(ctx.dp(10), 0, ctx.dp(4), 0)
            })
        }
        return container
    }

    private fun content(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ctx.dp(18), ctx.dp(10), ctx.dp(18), ctx.dp(18))
    }

    private fun show(ctx: AppCompatActivity, view: View): BottomSheetDialog {
        val dialog = BottomSheetDialog(ctx)
        dialog.setContentView(view)
        dialog.setOnShowListener {
            dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                ?.setBackgroundColor(Palette.surface)
        }
        dialog.show()
        return dialog
    }

    // ---------- 站点选择 ----------

    fun showSitePicker(activity: AppCompatActivity, onPick: (String) -> Unit) {
        val ctx = activity
        val view = content(ctx)
        view.addView(titleView(ctx, "打开站点"))
        view.addView(hintView(ctx, "一个窗格放一个 AI，登录状态互不干扰"))
        var dialog: BottomSheetDialog? = null
        Sites.homePages().forEach { site ->
            view.addView(
                row(ctx, site.name, site.homeUrl, site.color) {
                    dialog?.dismiss()
                    onPick(site.homeUrl)
                }
            )
        }
        view.addView(ctx.hairline(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ctx.dp(1)))
        view.addView(row(ctx, "自定义网址", "输入任意地址或搜索词", Palette.textDim) {
            dialog?.dismiss()
            promptCustomUrl(activity, onPick)
        })
        dialog = show(activity, ScrollView(ctx).apply { addView(view) })
    }

    private fun promptCustomUrl(activity: AppCompatActivity, onPick: (String) -> Unit) {
        val input = EditText(activity).apply {
            hint = "例如 claude.ai 或 某个关键词"
            setTextColor(Palette.text)
            setHintTextColor(Palette.textDim)
            setSingleLine()
            setPadding(activity.dp(16), activity.dp(8), activity.dp(16), activity.dp(8))
        }
        AlertDialog.Builder(activity)
            .setTitle("打开网址")
            .setView(input)
            .setPositiveButton("打开") { _, _ ->
                val text = input.text?.toString().orEmpty()
                if (text.isNotBlank()) onPick(Urls.toUrlOrSearch(text, Prefs.searchEngine))
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- 标签页 ----------

    fun showTabs(activity: AppCompatActivity, session: BrowserSession) {
        val ctx = activity
        val view = content(ctx)
        val tabs = session.tabs()
        var dialog: BottomSheetDialog? = null
        view.addView(titleView(ctx, "标签页 · " + tabs.size))
        view.addView(hintView(ctx, "点一下放进当前窗格；右侧 × 关闭"))
        view.addView(row(ctx, "新标签", "选择一个站点", Palette.accent) {
            dialog?.dismiss()
            showSitePicker(activity) { url -> session.openInFocusedPane(url) }
        })
        tabs.forEach { tab ->
            val host = Urls.hostOrTitle(tab.url)
            val label = tab.title.ifBlank { host }.ifBlank { "空白标签" }
            val adapter = Sites.find(tab.url)
            val item = row(ctx, label, host, adapter.color) {
                session.selectTab(tab.id)
                dialog?.dismiss()
            }
            item.addView(ctx.textView("×", 15f, Palette.textDim).apply {
                gravity = Gravity.CENTER
                setPadding(ctx.dp(12), ctx.dp(6), ctx.dp(6), ctx.dp(6))
                setOnClickListener {
                    session.closeTab(tab.id)
                    dialog?.dismiss()
                }
            })
            view.addView(item)
        }
        dialog = show(activity, ScrollView(ctx).apply { addView(view) })
    }

    // ---------- 收集箱 ----------

    fun showCollect(activity: AppCompatActivity, session: BrowserSession) {
        val ctx = activity
        val items = CollectStore.all()
        val view = content(ctx)
        var dialog: BottomSheetDialog? = null
        view.addView(titleView(ctx, "收集箱 · " + items.size))
        view.addView(hintView(ctx, "各窗格收回来的回复，按时间倒序"))

        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, ctx.dp(8))
        }
        actions.addView(ctx.pillButton("全部复制") {
            copyToClipboard(ctx, CollectStore.toMarkdown(), "已复制全部回复")
        })
        actions.addView(ctx.pillButton("分享") { shareText(ctx, CollectStore.toMarkdown()) })
        actions.addView(ctx.pillButton("清空") {
            if (items.isNotEmpty()) {
                AlertDialog.Builder(ctx)
                    .setMessage("清空收集箱？此操作不可撤销。")
                    .setPositiveButton("清空") { _, _ ->
                        CollectStore.clear()
                        session.listener?.onCollectCount(0)
                        dialog?.dismiss()
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
        })
        view.addView(actions)

        if (items.isEmpty()) {
            view.addView(ctx.textView("还没有内容。广播后会自动回传，也可以用「收取全部」手动抓一次。", 12f, Palette.textDim).apply {
                setPadding(0, ctx.dp(8), 0, ctx.dp(8))
            })
        }
        items.forEach { item ->
            val preview = item.text.replace("\n", " ").take(90)
            view.addView(row(ctx, item.site + " · " + Time.stamp(item.createdAt), preview, null) {
                showReplyDetail(activity, session, item)
            })
        }
        dialog = show(activity, ScrollView(ctx).apply { addView(view) })
    }

    private fun showReplyDetail(
        activity: AppCompatActivity,
        session: BrowserSession,
        item: CollectedReply
    ) {
        val ctx = activity
        val text = TextView(ctx).apply {
            this.text = item.text
            setTextColor(Palette.text)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextIsSelectable(true)
            setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(16), ctx.dp(8))
        }
        AlertDialog.Builder(ctx)
            .setTitle(item.site + " · " + Time.stamp(item.createdAt))
            .setView(ScrollView(ctx).apply { addView(text) })
            .setPositiveButton("复制") { _, _ ->
                copyToClipboard(ctx, item.text, "已复制")
            }
            .setNeutralButton("广播给所有窗格") { _, _ ->
                session.broadcast(item.text)
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    // ---------- 设置 ----------

    fun showSettings(activity: AppCompatActivity, session: BrowserSession) {
        val ctx = activity
        val view = content(ctx)
        view.addView(titleView(ctx, "设置"))
        view.addView(hintView(ctx, "改动立即生效"))

        view.addView(switchRow(ctx, "桌面版网页", "很多 AI 站点在桌面版才显示完整侧栏", Prefs.desktopMode) { checked ->
            session.setDesktopMode(checked)
        })
        view.addView(switchRow(ctx, "自动收取", "发出后轮询页面，识别回复结束就收进收集箱", Prefs.autoPoll) { checked ->
            Prefs.autoPoll = checked
        })
        view.addView(switchRow(ctx, "屏幕常亮", "多窗口等待回复时不熄屏", Prefs.keepScreenOn) { checked ->
            Prefs.keepScreenOn = checked
            applyKeepScreenOn(activity)
        })

        val engineRow = row(ctx, "搜索引擎", engineLabel(Prefs.searchEngine), null) {
            val labels = arrayOf("Bing", "Google", "百度", "DuckDuckGo")
            val values = arrayOf("bing", "google", "baidu", "duckduckgo")
            val index = values.indexOf(Prefs.searchEngine).coerceAtLeast(0)
            AlertDialog.Builder(ctx)
                .setTitle("搜索引擎")
                .setSingleChoiceItems(labels, index) { dialog, which ->
                    Prefs.searchEngine = values[which]
                    dialog.dismiss()
                }
                .show()
        }
        view.addView(engineRow)

        view.addView(ctx.hairline(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ctx.dp(1)))
        view.addView(row(ctx, "清除 Cookie", "会让所有站点退出登录", Palette.bad) {
            AlertDialog.Builder(ctx)
                .setMessage("清除所有站点的登录状态？")
                .setPositiveButton("清除") { _, _ -> session.clearCookies() }
                .setNegativeButton("取消", null)
                .show()
        })
        view.addView(row(ctx, "清除会话记录", "下次启动不再恢复标签与窗格", Palette.bad) {
            SessionStore.clear()
            toast(ctx, "已清除，下次启动为空白工作区")
        })
        show(activity, ScrollView(ctx).apply { addView(view) })
    }

    private fun engineLabel(engine: String): String = when (engine) {
        "google" -> "Google"
        "baidu" -> "百度"
        "duckduckgo" -> "DuckDuckGo"
        else -> "Bing"
    }

    fun applyKeepScreenOn(activity: AppCompatActivity) {
        if (Prefs.keepScreenOn) {
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun switchRow(
        ctx: Context,
        title: String,
        subtitle: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit
    ): LinearLayout {
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, ctx.dp(8), 0, ctx.dp(8))
        }
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(ctx.textView(title, 13f, Palette.text, true))
        texts.addView(ctx.textView(subtitle, 10f, Palette.textDim).apply { setPadding(0, ctx.dp(2), 0, 0) })
        container.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val toggle = SwitchCompat(ctx).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        container.addView(toggle)
        return container
    }

    // ---------- 长按链接 / 图片 ----------

    fun showLinkMenu(
        activity: AppCompatActivity,
        session: BrowserSession,
        url: String,
        imageUrl: String,
        text: String
    ) {
        val ctx = activity
        val content = content(ctx)
        var dialog: BottomSheetDialog? = null
        content.addView(titleView(ctx, if (imageUrl.isNotBlank()) "图片" else "链接"))
        if (text.isNotBlank()) content.addView(hintView(ctx, text))
        if (url.isNotBlank()) {
            content.addView(row(ctx, "在当前窗格打开", Urls.host(url), Palette.accent) {
                dialog?.dismiss()
                session.loadInFocused(url)
            })
            content.addView(row(ctx, "在新窗格打开", "扩到 4 / 6 窗格", Palette.accent) {
                dialog?.dismiss()
                session.openInNewPane(url)
            })
            content.addView(row(ctx, "复制链接", url, null) {
                dialog?.dismiss()
                copyToClipboard(ctx, url, "链接已复制")
            })
            content.addView(row(ctx, "分享链接", "", null) {
                dialog?.dismiss()
                shareText(ctx, url)
            })
            content.addView(row(ctx, "下载链接", "http / data / blob 都支持", null) {
                dialog?.dismiss()
                session.downloadUrl(url)
            })
        }
        if (imageUrl.isNotBlank()) {
            content.addView(row(ctx, "保存图片", imageUrl.take(60), null) {
                dialog?.dismiss()
                session.downloadUrl(imageUrl, "image/*")
            })
            content.addView(row(ctx, "复制图片地址", "", null) {
                dialog?.dismiss()
                copyToClipboard(ctx, imageUrl, "图片地址已复制")
            })
        }
        dialog = show(activity, ScrollView(ctx).apply { addView(content) })
    }

    // ---------- 阅读模式 ----------

    fun showReader(activity: AppCompatActivity, article: Reader.Article) {
        val ctx = activity
        val content = content(ctx)
        var dialog: BottomSheetDialog? = null
        content.addView(titleView(ctx, article.title.ifBlank { "阅读模式" }))
        content.addView(hintView(ctx, article.site.ifBlank { Urls.hostOrTitle(article.url) }))

        val body = ctx.textView(article.text, 13f, Palette.text).apply {
            setTextIsSelectable(true)
            setLineSpacing(ctx.dp(6).toFloat(), 1.15f)
            setPadding(0, ctx.dp(4), 0, ctx.dp(12))
        }
        val scroller = ScrollView(ctx).apply {
            addView(body)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ctx.dp(420)
            )
        }
        content.addView(scroller)

        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actions.addView(ctx.pillButton("复制正文") {
            copyToClipboard(ctx, article.text, "正文已复制")
        })
        actions.addView(ctx.pillButton("分享") {
            shareText(ctx, article.text)
        })
        actions.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        actions.addView(ctx.pillButton("关闭") { dialog?.dismiss() })
        content.addView(actions)

        dialog = show(activity, ScrollView(ctx).apply { isFillViewport = true; addView(content) })
    }

    // ---------- 关于 ----------

    fun showAbout(activity: AppCompatActivity) {
        val ctx = activity
        val message = buildString {
            append("枯山 1.1.0\n\n")
            append("多窗格 AI 浏览器：一屏开多个 AI 网页，同一段指令一次广播，回复自动收回收集箱。\n\n")
            append("模块划分\n")
            append("· core 数据模型与存储\n")
            append("· web WebView 托管\n")
            append("· ai 站点适配与脚本\n")
            append("· workspace 窗格布局\n")
            append("· app 界面与业务编排\n\n")
            append("边界\n")
            append("· 站点改版可能导致输入框/回复选择器失效，可在 ai 模块的适配表里单独修\n")
            append("· 未知站点的回复为近似抓取，会标注提示\n")
            append("· 阅读模式是启发式正文提取，复杂版式可能漏段落\n")
            append("· blob 下载靠页面自己转 base64，超大文件（>48MB）会被拒")
        }
        AlertDialog.Builder(ctx)
            .setTitle("关于")
            .setMessage(message)
            .setPositiveButton("知道了", null)
            .show()
    }

    // ---------- 工具 ----------

    private fun copyToClipboard(ctx: Context, text: String, toastText: String) {
        if (text.isBlank()) {
            toast(ctx, "没有可复制的内容")
            return
        }
        val manager = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        manager?.setPrimaryClip(ClipData.newPlainText("kushan", text))
        toast(ctx, toastText)
    }

    private fun shareText(ctx: Context, text: String) {
        if (text.isBlank()) {
            toast(ctx, "没有可分享的内容")
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            ctx.startActivity(Intent.createChooser(intent, "分享收集箱"))
        } catch (e: Exception) {
            toast(ctx, "没有可用的分享应用")
        }
    }

    private fun toast(ctx: Context, text: String) {
        Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
    }
}
