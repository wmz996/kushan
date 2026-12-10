# 枯山 · 手机上的迷你桌面浏览器

一个自己用的安卓 WebView 浏览器外壳。核心只有一件事：**在手机上舒服地开桌面版网页**，外加够用的资源嗅探、阅读模式和整页翻译。不做插件、不做账号体系、不追求替代 Chrome。

## 为什么不是 PWA

先说清楚，因为这个决定了整个技术路线：

| 需求 | PWA 能不能做 | 原因 |
|---|---|---|
| 打开任意第三方网站 | ❌ | 只能塞 iframe，绝大多数站点用 `X-Frame-Options` / `frame-ancestors` 拒绝被嵌 |
| 嗅探跨域资源、读真实文件大小 | ❌ | 拿不到别的域名的网络层，`Resource Timing` 跨域还返回 0 |
| 往第三方页面注入阅读模式 / 翻译 | ❌ | 跨域 iframe 拿不到 DOM |
| 指定任意目录保存 | ⚠️ | 移动端 File System Access API 支持残缺 |
| 桌面版排版控制（viewport 改写） | ❌ | 同上，碰不到对方文档 |

狐猴、Quetta、Via 这些本质上都是**原生 WebView 壳**，不是网页。所以这里也是原生安卓应用。PWA 那条路在这几件事上是死的，不是"麻烦一点"。

## 已经有了什么

**浏览**
- 多标签，会话恢复（杀进程再进来标签还在）
- 桌面版 / 手机版一键切换：改 UA + 把页面 viewport 改写成 1280px 宽再按屏幕缩放，接近桌面排版骨架
- 字号缩放 90%–150%，可关字体自动放大
- 夜间模式（页面反色，图片二次反色）
- 长按底部 ▭ 的提示、地址栏输入自动判断网址还是搜索词

**资源嗅探**（对标 Quetta 的那部分）
- 抓图片（含 `srcset`、CSS `background-image`）、音视频、页面里的直链文件（pdf/zip/apk/mp4…）
- 每一项**实测真实大小**：先用 HEAD，服务器不给 `Content-Length` 就发 `Range` 请求读 `Content-Range`，所以显示的是字节数而不是猜的
- 按类型筛选、全选、勾选下载
- 下载走应用自己的网络栈，**带当前网站的 Cookie**，登录后才有的图也能拿到
- 保存位置用系统目录授权（SAF），选一次以后都存那儿；不选就落 `下载/Kushan`

**阅读模式**
- 自己写的正文提取：去导航/页脚/广告/侧栏，按段落密度和链接密度给候选块打分，取最高分那块
- 顺手做了正文清洗，输出干净的 HTML，带字数统计
- 可以一键存成 `.md`

**翻译**
- 整页翻译：抽取文本节点 → 翻译 → 原地回填，不跳页面，保留排版
- 默认走 Google 免费接口，不需要 key
- 也可以填任意 OpenAI 兼容接口（自建 one-api、DeepSeek、本地模型都行），带 key 和模型名
- 可还原

**其他**
- 书签、历史（各 300 条上限），JSON 导入导出，兼容 Chrome 的 Bookmarks 文件
- 首页快捷方式、自定义背景图（带毛玻璃遮罩）
- 自定义 User-Agent

## 装

1. 打开 [Releases](https://github.com/wmz996/kushan/releases/latest)，下载 `kushan.apk`
2. 系统里允许「安装未知来源应用」，装上

或者自己编：

```bash
gradle :app:assembleDebug
# 产物在 app/build/outputs/apk/debug/app-debug.apk
```

推代码到 `main` 会自动构建并更新 `latest` 这个 release，也可以直接下固定地址：
`https://github.com/wmz996/kushan/releases/latest/download/kushan.apk`


## 安全模型（说人话版）

你要的那种「登录着 AI 账号，别被随便打开个网页把东西薅走」，在这个壳里靠这几条兜住：

- **不存网站密码**。`saveFormData` 和旧版 `savePassword` 全部关掉，登录框里填的东西不会被我们自己写盘。密码要么你每次手输，要么交给系统的自动填充/密码管理器（KeePass、Google 密码管理器都行）。枯山不做自己的密码库，这样少一个被拖库的靶子。
- **不给网页任何 JS 桥**。全程没有 `addJavascriptInterface`，网页只能待在 WebView 自己的沙箱里，摸不到应用的文件、SharedPreferences，也摸不到密钥。
- **首页不再是 `file://`**。内置页面通过 `https://appassets.androidplatform.net` 由 `WebViewAssetLoader` 供给，于是 `allowFileAccess` / `allowContentAccess` / `file` 与 `content` 的跨源访问全部可以关死。以前用 `file://` 的时候，这条路是留着缝的。
- **混合内容默认禁止**。HTTPS 页面里的 HTTP 资源会被拦掉（老站点可能缺图，设置里可以手动放开，但会明确标记风险）。
- **TLS 错误一律阻断**，不提供"继续访问"按钮；Safe Browsing 保持开启。
- **下载重定向逐跳校验**：每一跳都重新解析，禁止 HTTPS 降级到 HTTP，并且按目标域名重新取 Cookie，绝不把源站 Cookie 带到别的域。
- **服务密钥进 Keystore**：翻译用的 API Key 用 Android Keystore 的 AES-GCM 加密后再落盘，明文键会被迁移并删除。
- **下载默认私有**：没选目录时文件落在应用私有目录（`Android/data/.../files/downloads`），别的应用和文件管理器看不到，卸载即清。要放到公共位置就显式选一个 SAF 目录。

边界也得说清楚：WebView 的所有站点共用一个进程和一个存储分区，这不是 Chrome 那种按站点隔离的沙箱。所以**别拿它登主账号**这条建议不变——不是因为实现偷懒，是这套运行时的账。

内存方面：`largeHeap` 已开；后台标签按「保留近期活跃、内存紧张时先释放较早的后台页面」的策略回收，释放前会保留 URL 和标题以便恢复，正在生成的回答会丢——这点不做虚假承诺。

## 已知的坑

- **桌面版在重排的站点上会被打回去**。有些站点的 JS 会自己重设 viewport，脚本里做了三次延迟补丁（`DOMContentLoaded` / `load` / 1.6s），但拦不住所有情况。真遇到，点一下地址栏刷新通常就好。
- **手势拖拽的卡顿**主要来自两个地方：桌面版页面本身布局巨大，以及 WebView 在缩放状态下的合成开销。这个在壳这一层能优化的空间有限，属于 WebView 本身的账。
- **登录态与凭据**：枯山不保存网站密码；网站 Cookie / 会话数据保存在 WebView 独立配置目录。网站密码建议交给 KeePass / Android 自动填充管理。WebView 与完整 Chrome 的指纹和能力存在差异，部分网站可能触发额外验证或登录异常。安全边界和备份排除规则见 [安全说明](docs/SECURITY.md)。
- 翻译走的是公开接口，量大可能被限流；长期用建议在设置里换成自己的 OpenAI 兼容服务。
- 只做了安卓。iOS 上这套东西（任意 UA、任意 viewport 注入、文件落盘）系统层面就不允许，别想了。

## 0.3.0 有什么新的

- **悬浮窗搜索**：菜单里开「悬浮窗搜索」后，别的应用上面会浮一个「枯」小球，点开就是一个不占屏的搜索条，输完直接开页面。走前台服务 + `TYPE_APPLICATION_OVERLAY`，可拖动，能关。
- **下载管理器**：每次下载都会记一条（文件名、落到哪个目录、时间）。菜单「下载内容」里能看列表、点开用系统应用打开、清空记录。
- **恢复关闭的标签**：关掉的标签留在内存栈里（最多 12 个），菜单「重新打开关闭的标签」逐条捞回来。
- **长按链接 / 图片**：长按链接给「新标签打开 / 复制链接 / 分享链接」，长按图片给「保存图片 / 新标签打开 / 复制图片地址」。长按正文仍然走系统的选词。
- 书签页重做：文件夹（新建 / 改名 / 解散 / 连内容删）、面包屑路径、搜索、收藏时可指定文件夹、Chrome 导出文件导入带目录结构；历史记录第一次有了完整界面（按天分组、删除、清空）。
- 阅读模式修了「正文只挤在左半边一列」的老问题；页面缩放 50%–200% 全局 + 按站点记忆；首页按钮回到起始页；PWA 可以「添加到桌面」。
- 版本号 0.3.0。

其中悬浮窗这一项是实验性质的，先做出来攒经验。

## 后面可以加的

- 长按图片直接进嗅探、图片预览
- 嗅探结果里按域名/尺寸过滤，批量重命名
- 网页快照存到本地（离线读）
- 广告规则（hosts 级别，配合 `shouldInterceptRequest`）
- 双指手势切标签
- 阅读模式里调字号/行距

## 结构

```
app/src/main/
  java/com/kushan/browser/
    BrowserActivity.kt   主界面、标签、菜单、注入调度
    SnifferActivity.kt   嗅探结果、大小测算、下载
    SnifferStore.kt      跨 Activity 传数据（避免 Intent 塞大 JSON）
    ReaderActivity.kt    阅读模式渲染与导出
    BookmarksActivity.kt 书签 / 导入导出
    SettingsActivity.kt  设置
    Web.kt               WebSettings、桌面版注入、夜间
    Translation.kt       翻译后端（Google / OpenAI 兼容）
    Downloader.kt        HEAD 探测大小、SAF 落盘、带 Cookie 下载
    DownloadStore.kt     下载记录（本地 json）
    Pwa.kt               读 manifest、快捷方式安装
    overlay/OverlayBubbleService.kt  悬浮球与悬浮搜索条
  assets/
    sniff.js             嗅探 + 阅读模式提取
    translate.js         文本节点收集与回填
    home.html            首页
```
