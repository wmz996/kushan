# 枯山架构说明

## 产品与运行边界

枯山是 Android 原生浏览器，使用 Android System WebView 加载网站。它不是把多个网站塞进跨域 iframe，也不是让 AI 参与浏览器运行。AI 只参与开发阶段；安装后的浏览器由 Android 原生代码和 WebView 自行运行。

## 架构硬性规则

以下规则是后续所有功能的准入条件，不因赶进度而取消：

1. **Activity 不做业务总控。** `BrowserActivity` 只负责 Android 页面生命周期、视图绑定和把用户操作转交给控制器；不得继续加入下载队列、存储扫描、权限策略、标签持久化等业务实现。
2. **模块单一职责。** 一个模块只负责一类业务；不要创建同时处理 UI、网络、数据库和 WebView 生命周期的“万能管理器”。
3. **依赖单向。** UI → Controller / UseCase → Domain；数据实现和 Android 平台适配通过接口接入。底层模块不得反向引用 Activity 或具体界面。
4. **状态只有一个所有者。** 标签列表、当前标签、窗口布局、下载任务、站点权限分别由各自 Repository / Controller 持有；Activity 不再复制一份状态。
5. **WebView 生命周期集中管理。** 创建、挂载、暂停、恢复、内存回收、销毁必须经过 WebViewHost / TabLifecycleManager；业务页面不能随意自行 destroy 其他页面。
6. **模块间传数据，不互相改内部状态。** 使用明确的数据模型和接口；不允许通过读取另一个模块的私有变量、静态全局变量或随意写 SharedPreferences 来跨模块协作。
7. **持久化有边界。** SharedPreferences 只存小型设置；标签元数据、下载任务、书签/历史、米仓索引分别使用合适的数据层；大文件不进数据库或偏好设置。
8. **安全策略集中。** Cookie、网站权限、证书错误、自动填充、下载重定向和 API Key 规则由安全/隐私模块管理；任何功能不得绕过 SSL 校验或 Safe Browsing。
9. **功能必须可验证。** 每个阶段至少通过 Android debug 构建；核心纯逻辑提供单元测试，WebView/权限/文件选择等平台行为提供可重复的手动验收步骤。没有测试结果就标记为未验证。
10. **禁止为了模块化而一次性推倒重写。** 先抽离边界，再迁移调用方；每次改动保持可构建、可回退。

## 目标模块和职责

| 模块 | 唯一职责 | 不应该做的事 |
|---|---|---|
| App / UI | Activity、Fragment、视图和用户交互 | 直接实现下载、存储、权限策略 |
| Workspace | 任务总览、标签组、排序、固定、搜索、并排和浮动窗口状态 | 创建/销毁 WebView、执行网络请求 |
| Tabs | 标签元数据、当前标签、顺序和恢复信息 | 持有 Activity、负责窗口 UI |
| Web Runtime | WebView 创建配置、挂载、暂停/恢复、内存预算和销毁 | 管理书签、下载文件或业务偏好 |
| Navigation | 地址解析、站内导航、外部 Scheme、新窗口和分享输入输出 | 操作标签列表内部集合 |
| Site Security / Privacy | 网站权限、Cookie 策略、TLS 错误、Safe Browsing、站点数据清理 | 处理普通 UI 布局 |
| Downloads | 下载队列、进度、重试、重定向、保存目标 | 扫描 DOM 并假装完成全网抓包 |
| Resource Discovery | DOM 资源发现、动态资源观察、媒体清单解析和来源信息 | 绕过 DRM 或访问控制 |
| Storage | 空间统计、文件目录、导入导出、备份迁移 | 把大文件或网站缓存塞进 SharedPreferences |
| Bookmarks / History | 书签、历史和查询 | 管理 WebView 实例 |
| Reader / Translation | 阅读提取、翻译请求与回填 | 直接修改标签生命周期 |
| Credentials | API Key 等服务凭据加密与迁移 | 保存网站登录密码 |

## 依赖方向

```
Android UI
   ↓
WorkspaceController / NavigationController
   ↓
TabRepository        DownloadUseCase       PrivacyController
   ↓                       ↓                      ↓
WebViewHost             DownloadRepository      Android permission APIs
   ↓                       ↓
Android WebView         Storage / SAF

ResourceDiscovery → 当前页面的受控 WebView 接口
Bookmarks / History → 独立数据接口
Credentials → Android Keystore
```

禁止反向依赖：Repository 不得引用 Activity；WebViewHost 不得引用标签总览 UI；下载模块不得要求 BrowserActivity 直接执行网络请求。

## 目标代码组织

逐步迁移到按职责划分的 package，而不是把所有新类继续堆在 `com.kushan.browser` 根目录：

- `app`：应用入口、依赖组装
- `ui`：Activity、Fragment、Adapter、View
- `tabs`：Tab 模型、TabRepository、TabSessionController、会话恢复
- `workspace`：WorkspaceController、标签组成员关系、工作区呈现模式和浮动窗口布局状态
- `web`：WebViewFactory、WebViewHost、WebViewPool、客户端回调适配
- `navigation`：URL 解析、Intent 分享、新窗口和外部 Scheme
- `downloads`：任务队列、下载执行和保存
- `resources`：DOM / 网络资源发现、HLS 清单解析
- `storage`：空间统计、文件管理、迁移
- `privacy`：站点权限、Cookie 策略、数据清理
- `security`：SecretStore、凭据和安全策略
- `bookmarks`、`reader`、`translation`：现有独立功能

迁移按模块逐步进行；包名调整不能与大规模业务改写混在同一个 PR。

## 当前已实现的拆分

本阶段已从 `BrowserActivity` 抽出：
- `TabRepository`：只管理标签元数据、顺序、选中、删除和版本化会话序列化/恢复，不持有 WebView；会话版本 4 保存稳定标签 ID、标题、网址、当前标签 ID、后台释放状态和固定状态，并兼容版本 2/3 与旧版网址数组。固定标签始终位于未固定标签之前，切换固定状态时保持各分区内部相对顺序；拖动排序只允许在同一固定分区内交换。
- `TabSelectionController`：持有不跨重启保存的多选标签 ID 与选择模式；不操作 WebView，也不负责关闭标签。
- `SiteOriginPolicy`：统一规范化和验证站点来源；只允许 HTTPS 和回环开发地址的 HTTP 来源。
- `SiteMediaPermissionPolicy`：纯逻辑验证媒体请求资源；只允许摄像头/麦克风，不接受未识别的 WebView 权限资源。
- `SiteMediaPermissionCoordinator`：关联单个标签的 WebView PermissionRequest 与 Android 运行时权限结果；当前请求未完成时拒绝第二个并发请求，标签关闭或 Activity 销毁时撤销待处理请求。
- `SiteGeolocationPermissionCoordinator`：为 WebChromeClient 地理位置请求提供独立站点确认和 Android 粗略/精确位置运行时授权；每次网站请求都不保留 origin 授权，不申请后台位置权限。
- `SitePermissionPromptController`：统一持有网站权限提示 UI、媒体/位置请求互斥、Android 运行时权限启动回调、标签关闭/Activity 销毁清理；BrowserActivity 只注册系统权限 Launcher 并转交结果。
- `WebViewFactory`：统一创建 WebView 并应用基础配置。
- `WebViewHost`：按 tab ID 管理 WebView 实例，统一创建、挂载、移除和销毁。
- `TabSessionController`：协调 TabRepository 与 WebViewHost，统一处理标签创建、选择、关闭、会话恢复，以及所有 WebView 随 Activity 进入后台时的暂停、返回前台时的恢复和整体销毁；不依赖 Activity 或具体界面。会话恢复最多读取 32 个标签元数据；进程重启后只立即创建当前标签的 WebView，其他后台标签延迟到用户选择或工作区需要显示时才创建，避免启动时批量重载全部 AI 网站。
- `IncomingShareHandler`：独立解析 ACTION_VIEW、ACTION_SEND、ACTION_SEND_MULTIPLE 等输入并校验 HTTP(S) URL。
- `BrowserWebViewClient`：集中实现 WebViewClient 平台回调，并把事件交给回调接口。
- `BrowserWebChromeClient`：集中实现 WebChromeClient 平台回调，文件选择、新窗口等操作通过接口交给上层。
- `BrowserPageCoordinator`：管理页面开始/完成、标题/URL、加载进度、错误提示、夜间/桌面样式和历史记录事件；界面更新通过 `BrowserPageUi` 接口回调。
- `AddressInputResolver`：纯逻辑将地址栏文本解析为 URL 或选定搜索引擎的搜索 URL；不依赖 Activity 或 WebView。
- `NavigationController`：集中处理 HTTP(S) 和应用内置 asset 导航；拒绝任意设备 `file://` 路径，其他外部 Scheme 经 Android Intent 分流。
- `BrowserDownloadHandler`：把 WebView 下载事件转换成下载请求，不负责下载 UI 或文件保存。
- `FileChooserCoordinator`：持有待处理的网页文件选择回调，生成系统选择器 Intent 并把返回 URI 交回 WebView；Activity 只负责启动 Android Activity Result Launcher。

当前 package 已按职责开始落位：`workspace` 包含 `WorkspaceController`，管理标签组、工作区呈现模式、分屏主/副标签 ID 和浮动窗口状态，不创建或销毁标签/WebView；`ui.workspace` 包含 `WorkspaceDialogs`、`FloatingWorkspaceView` 和 `SplitWorkspaceView`，前者负责分组/分屏选择对话框，浮动窗口视图负责浏览器内容区域内的网页窗口拖动/缩放/最小化，分屏视图负责两个 WebView 窗格的创建、重挂载和焦点事件；`tabs` 包含 `Tab`、`TabRepository`、`TabSessionController`；`web` 包含 `WebViewFactory`、`WebViewHost`、`BrowserWebViewClient`、`BrowserWebChromeClient`、`BrowserPageCoordinator`；`navigation` 包含 `AddressInputResolver`、`NavigationController`、`IncomingShareHandler`；`downloads` 包含 `BrowserDownloadHandler`；`files` 包含 `FileChooserCoordinator`；`ui.tabs` 包含 `TabOverviewAdapter`、`TabOverviewFilter`、`TabThumbnailCache`、`TabThumbnailScheduler` 和 `TabFaviconCache`，分别负责标签卡片渲染、标题/网址/分组搜索、有限容量的内存网页预览图缓存、只针对屏幕可见卡片的截图调度/取消，以及小尺寸网站图标缓存。截图调度不创建或导航 WebView，由 `TabThumbnailScheduler` 接收已存在页面的只读查找回调。`BrowserActivity` 负责传递标签及工作区状态和操作回调，不再持有标签 RecyclerView Adapter。标签总览已显示分组标记，并提供分组、分屏和浮窗入口。分屏阶段将两个真实 WebView 挂载到两个独立 FrameLayout；`TabSessionController` 管理可见标签集合和 WebView 重新挂载，UI 层负责窗格布局与焦点反馈。`SPLIT` 已有实际双 WebView 布局。浮动窗口首轮 UI 已接入：每个浮窗复用原标签 WebView；标题栏可拖动，右下角手柄可缩放，支持最小化/恢复；关闭浮窗只将网页移回普通容器，不关闭标签。拖动靠近网页内容区域的四条边时会自动吸附；最小窗口尺寸和吸附阈值按屏幕密度换算。工作区会话版本 3 保存窗口关联标签、位置、尺寸、层级和最小化状态，并在恢复时过滤已关闭标签；旧版本仅保存 FLOATING 模式而没有窗口几何数据时，仍保留旧数据读取兼容性，由 UI 安全回退到普通标签模式。聚焦、还原和关闭当前窗口时会同步维护当前标签、地址栏和其他未最小化窗口的可见状态。分屏视图将两个已管理 WebView 放入独立窗格，按屏幕方向自动选择上下/左右布局；焦点由触摸窗格传回 Activity。该浮窗仅覆盖枯山应用内的网页区域，不是覆盖其他 Android 应用的系统悬浮窗；完整内存预算、后台 WebView 自动回收和真实设备操作验收仍未完成。以上 UI 仍需最新 CI 构建验证，不代表已完成全部模块化。

## 数据与存储边界

- WebView Cookie、Local Storage、IndexedDB 和缓存属于应用自己的 WebView 数据目录。
- 普通设置使用 SharedPreferences；API Key 存在独立的 `kushan_secrets`，由 Android Keystore AES-GCM 密钥保护。
- 下载文件通过 SAF 或系统下载目录保存。
- 米仓未来使用独立文件目录 + SQLite/Room 索引；大文件不存 SharedPreferences、数据库 BLOB 或 WebView Cache。
- WebView 网站存储配额受 Android / WebView 和设备空间限制，不承诺无限容量。

## 多任务与内存原则

- 标签元数据与 WebView 实例最终必须分离。
- 标签记录标题、URL、分组、固定状态、顺序、最后访问时间、加载状态和可恢复信息。
- WebViewHost 统一管理实例创建、挂载、暂停、恢复和销毁；按内存预算自动回收仍待实现。
- 应用进入后台时暂停所有 WebView，回到前台时恢复；应用处于前台时，不因为页面被切到后台就自动暂停该页面，避免破坏用户希望并行运行的 AI 会话。
- 当前已提供用户确认后的后台标签手动释放：`TabReleasePolicy` 会拒绝当前标签和所有可见标签；释放时销毁 WebView，但保留标签 ID、标题、URL 和网站数据。标签的“未加载”状态也用于进程恢复时延迟创建后台 WebView；这不等同于清除网站数据。再次选择标签时创建新 WebView 并从保存的 URL 重新加载；不会保留页面 DOM、表单临时状态、网页后退历史、滚动位置或正在生成的 AI 回复。已交给独立 `Downloader` 执行的下载任务不由该 WebView 生命周期控制。自动内存压力回收和滚动位置恢复仍未实现。
- Android 可终止渲染进程或整个应用；不能保证隐藏页面永不重载，也不能保证恢复 AI 正在生成的回复。
- 关闭标签必须 stopLoading、从父容器移除并 destroy；Activity 销毁时也必须释放其持有的实例。

## 安全原则

- 网站密码不由枯山保存；使用 KeePass / Android 自动填充。
- 不忽略 TLS 证书错误，不关闭 Safe Browsing，不注入绕过验证码或访问控制的脚本。
- 下载重定向逐跳校验目标并按目标 URL 重新取 Cookie，禁止把源站 Cookie 直接转发给其他域名。
- API Key 只发送到明确配置且符合传输安全要求的接口；公网 HTTP 不得接收密钥。

## 构建与交付

GitHub Actions 使用 JDK 17 和 Gradle 构建 Android debug APK。每个阶段独立 PR、独立构建；依赖前序 PR 的阶段以该 PR 分支为 base，避免把未审核代码提前合并到 main。构建通过不等于真实设备验收通过，APK 只有在设备测试后才能标记为功能已验证。
