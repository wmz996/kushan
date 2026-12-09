# 枯山浏览器：工作区升级方案

## 产品目标
在一个 Android 浏览器中同时运行多个 AI 网页会话；用任务总览、标签分组、并排浏览和可移动缩放面板快速切换；接收系统分享的网页链接；提升网站兼容性并提供错误诊断；保留现有书签、历史、下载、阅读、翻译和资源嗅探；为未来接入米仓预留可靠的数据存储与迁移能力。

## 参考产品
### Lemur（狐猴）
官网展示桌面模式、侧边栏、并排浏览，以及可拖动和调整大小的弹出面板。用户提到的收放交互应拆为拖动、边缘/角点缩放、最小化/还原、边缘吸附。先用于轻量工具面板和任务预览；不要一开始叠加大量完整 WebView，避免内存与触摸冲突。
### Vivaldi
Android 版提供标签总览、桌面式标签栏、标签组、标签搜索、后台标签和分组管理。借鉴缩略图总览、分组和快速切换。

## 当前代码审计（main）
- Kotlin + Android WebView。
- BrowserActivity 同时管理 UI、标签、导航、WebView 回调、菜单、文件选择、下载、翻译/阅读/嗅探调度，是主要耦合点。
- 书签、设置、阅读、嗅探、下载、翻译、偏好已有独立类，因此不是所有代码都混成一个文件；但浏览器核心控制器过度集中。
- 每个标签创建独立 WebView，隐藏标签只改变可见性。没有任务缩略图、分组、拖动、并排窗口和后台内存策略。
- saveTabs 只保存 URL；进程重启后重新加载，不能恢复完整 DOM/JS 运行状态，也不能保证 AI 正在生成的回答继续。
- onDestroy 目前只 stopLoading，没有统一 removeView/destroy 清理流程。
- WebChromeClient 未实现 onCreateWindow；target=_blank / window.open 链路可能失败。
- 默认 UA 伪装 Mac Chrome 124 或 iPhone Safari 17.4，实际是 Android System WebView；默认应优先真实 UA，桌面模式只调整页面布局并提供可选兼容 UA。
- Manifest 仅声明 http/https ACTION_VIEW，没有 ACTION_SEND；Activity 未完整读取 Intent.data / EXTRA_TEXT。
- GitHub Actions 已自动构建 debug APK 并更新 latest Release。

## 模块边界
逐步拆分，不一次性大重构：
- TabRepository：标签模型、顺序、分组、固定、持久化。
- WebViewFactory：创建与统一配置。
- BrowserWebViewClient / BrowserChromeClient：导航、错误、窗口、文件选择、权限、下载回调。
- TabLifecycleManager：后台暂停/恢复、低内存回收、关闭时 stopLoading/removeView/destroy。
- WorkspaceController：任务选择、切换、分组、并排和浮动面板状态。
- IncomingShareHandler：ACTION_VIEW / ACTION_SEND / ACTION_SEND_MULTIPLE 输入解析。
- StorageManager：WebView 数据占用、下载/快照空间、清理与导出。
- 现有 Bookmarks、Downloader、Translation、Reader、Sniffer 保持独立，通过清晰接口调用。

## 多任务原则
- 标签 WebView 默认共享本应用 WebView profile 的 Cookie/网站数据；独立 WebView 不等于独立账号容器。
- 任务总览显示标题、域名、favicon/缩略图、加载状态和关闭按钮；支持搜索、分组、固定、拖动排序。
- 后台页面优先保留 WebView；内存压力时冻结或回收非活跃页面，并保留 URL、标题、滚动位置和可恢复状态。系统杀进程或网站刷新时，生成状态无法保证。
- 并排视图限制同时活跃的 WebView 数量；浮动面板先做轻量窗口，完整多 WebView 浮窗后续实验。
- 手机竖屏优先，横屏/平板提供更宽布局。

## 网站兼容与诊断
- 补齐 onCreateWindow / onCloseWindow，仅接受用户手势触发的新窗口并映射为新标签。
- 增加 onReceivedError、onReceivedHttpError、onReceivedSslError、onSafeBrowsingHit、onConsoleMessage。
- SSL 错误默认取消，不忽略证书错误；不关闭 Safe Browsing，不注入规避验证码脚本。
- 区分主框架和子资源错误，显示失败 URL、错误码、HTTP 状态及可复制诊断。
- 网站权限逐项向用户询问，并遵守 Android 运行时权限。
- 用同网络下 Brave/狐猴/枯山对照 Gemini、Pixiv、普通新闻站、登录站、弹窗站、文件上传站和代理服务站，分辨 WebView、DNS、网络线路和地区限制。

## 本地存储与米仓
- Prefs 使用应用私有 SharedPreferences；下载可使用 SAF 授权目录。WebView Cookie、缓存、LocalStorage、IndexedDB 等位于本应用自己的 WebView 数据目录，不与 Chrome/狐猴共享。
- Android 应用沙盒不能被浏览器任意扩大到整个手机，也不能让 WebView 突破 Chromium/系统配额。可做的是：大文件/快照/米仓数据放应用专属外部目录或 SAF 授权目录；显示已用空间；支持导出、备份、清理和迁移。
- 米仓未来应作为独立 Web 应用/模块接入；大量资料不应塞进 SharedPreferences 或 WebView Cache。
- 在实现并测试前，不承诺浏览器能给米仓任意扩大的可用空间。

## 验收矩阵
1. 5–8 个 AI 网站登录后轮流切换，观察是否重载、Cookie 是否保留、生成是否中断。
2. 连续打开 20 个标签，切换、关闭、重排、恢复，监测内存、ANR 和崩溃。
3. 任务卡片拖动、分组、搜索、固定；并排布局在小屏可操作。
4. 从 Chrome、狐猴、Vivaldi、微信等分享 URL 到枯山；枯山可把链接分享出去。
5. 测试 target=_blank、window.open、上传、下载和网站权限。
6. Gemini、Pixiv 等失败时显示诊断，与同网络 Brave 对照。
7. 普通升级/清理缓存不应意外清除 Cookie、IndexedDB；清除数据前明确告知。
8. 每个 PR 运行 Android debug 构建；合并 main 后自动发布 APK。

## 交付阶段
第一阶段：建立独立工作分支并补齐系统分享链接接收。
第二阶段：模块边界、生命周期管理和网站错误诊断。
第三阶段：任务总览、标签分组、搜索、固定和拖动排序。
第四阶段：可移动/缩放面板、并排模式和桌面式工作区。
第五阶段：存储统计、备份迁移与米仓接入预留。
