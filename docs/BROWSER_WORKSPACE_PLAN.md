# 枯山浏览器：完整功能范围与分阶段实施

## 总目标

枯山是 Android 原生浏览器，核心用途是在一台手机上同时运行多个 AI 网页会话，并提供接近桌面浏览器的多任务操作。以下功能全部属于产品范围；分阶段交付，不把“列入范围”说成“已经完成”。

## 功能范围

### 1. 多任务工作区（最高优先级）
- 任务/标签总览：缩略图、标题、域名、favicon、加载状态、搜索。
- 标签组、固定、拖动排序、批量关闭和会话恢复。
- 后台页面保留策略：优先保留近期活跃页面，内存不足时暂停或回收并恢复可恢复信息。
- 并排浏览：在手机屏幕上控制同时活跃的 WebView 数量。
- 浮动网页窗口：拖动、边缘/角点缩放、最小化/还原、边缘吸附；分阶段从轻量面板发展到完整网页窗口。
- 多个 AI 网站并行使用；不承诺系统杀进程后仍能恢复生成中的回答。

### 2. 网站兼容与诊断
- 真实 Android WebView UA 作为默认基线；桌面模式主要通过 viewport / 页面布局实现，不默认伪装成 Mac 或 iPhone。
- 完整处理用户手势触发的新窗口、target=_blank、window.open 和 onCloseWindow。
- 处理文件上传、网站权限、地理位置、摄像头/麦克风请求。
- 记录主框架网络错误、HTTP 状态、TLS 错误、Safe Browsing 命中和控制台诊断。
- 对 Gemini、Pixiv、代理服务等问题进行同网络对照；区分 WebView 限制、网站风控、DNS、线路和地区限制。不得用绕过验证码或忽略证书的方式“修复”。

### 3. 资源发现与下载
- 当前 DOM 图片、视频、音频、CSS 背景和文件直链发现。
- 动态 DOM 变化观察、可访问的网络资源发现、请求来源和媒体类型识别。
- HLS/M3U8 清单识别与可下载分段处理；支持任务队列、进度、取消、重试、批量下载。
- 下载重定向逐跳安全校验；按目标 URL 取 Cookie，避免跨域泄露。
- 研究常见网站媒体播放与下载兼容性；不绕过 DRM、付费墙或访问控制，不承诺所有 B 站视频均可下载。

### 4. 本地文件和存储
- 显示应用数据、WebView 数据、下载文件、用户保存资料的空间占用。
- 支持用户授权 SAF 目录、默认下载目录、文件分类、导出、备份、迁移和清理。
- WebView Cookie / LocalStorage / IndexedDB 与下载文件、米仓文件分别管理。
- 米仓未来使用独立目录和 SQLite/Room 索引，不把大量文件写进 SharedPreferences 或 WebView 缓存。
- 清理前区分缓存、网站数据、登录态和用户文件，明确告知影响。

### 5. PWA 与网站应用化
- 识别 Web App Manifest、名称、图标、启动 URL、显示模式。
- 识别 Service Worker 和安装能力；提供明确的安装/添加到桌面入口。
- 处理已安装网站的启动、更新和卸载入口；遵循 Android/WebView 实际支持范围，不假称与 Chrome 完全等价。

### 6. 分享和系统集成
- 接收 ACTION_VIEW、ACTION_SEND、ACTION_SEND_MULTIPLE 的网址。
- 从枯山分享当前网址、标题和必要的页面信息到其他应用。
- 支持 Android 文件选择器上传和系统下载目录/SAF 保存。

### 7. 安全和隐私
- Android Keystore 保护服务 API Key；网站密码交给 KeePass / Android Autofill。
- 站点权限逐站点管理；Cookie、第三方 Cookie、位置、相机、麦克风有明确策略。
- TLS 错误默认阻断；保留 Safe Browsing；外部 Scheme 经过校验后交给系统。
- 网站数据按站点清理；普通缓存清理不得误删登录态或用户下载文件。

## 架构约束（不可降低）

- BrowserActivity 只做界面和生命周期协调，不得继续成为业务代码集中点。
- 每个模块单一职责，模块间通过接口和数据模型通信。
- 标签元数据与 WebView 实例分开；WebView 创建、挂载、暂停、回收和销毁由独立生命周期模块负责。
- Repository 不得依赖 Activity 或 View；底层模块不得反向依赖 UI。
- 下载、资源发现、存储、隐私、凭据、PWA、工作区分别独立。
- SharedPreferences 只保存小型设置；大文件和索引进入独立存储层。
- 每个阶段必须构建；核心逻辑要有自动化测试，设备相关功能有明确手动验收步骤。
- 每个 PR 只完成一组可审核的模块变更；不一次性推倒重写。

## 交付阶段

1. **安全与基础接入**：凭据加密、会话备份隔离、下载重定向安全、外部分享接收、新窗口基础处理。
2. **架构拆分**：TabRepository、WebViewFactory、IncomingShareHandler；随后拆出 WebViewHost、TabLifecycleManager、BrowserWebViewClient / BrowserChromeClient、NavigationController，消除 BrowserActivity 的业务耦合。
3. **多任务工作区**：任务总览、搜索、分组、固定、拖动排序、后台内存策略。
4. **窗口化操作**：并排浏览、浮动网页窗口、拖动缩放、最小化/还原、边缘吸附。
5. **兼容和隐私**：真实 UA 基线、网站权限、TLS/Safe Browsing 诊断、Gemini/Pixiv 等对照测试。
6. **下载和资源发现**：动态资源发现、M3U8/HLS、下载队列、批量任务、下载安全。
7. **文件存储与米仓准备**：空间统计、SAF 目录、导入导出、备份迁移、独立索引。
8. **PWA 与站点应用**：Manifest、Service Worker 能力识别、安装/桌面入口。
9. **设备验收和发布**：多 AI 长时间切换、20 标签压力、上传/下载、分享、权限、站点兼容和低内存恢复。

## 当前实际进度

- PR #1：分享链接接收、新窗口处理、错误提示和构建流程。
- PR #2：凭据加密、会话备份隔离、下载重定向保护。
- 本分支：`Tab`、`TabRepository`、`TabSessionController` 已迁入 `tabs` package；`WebViewHost`、`WebViewFactory`、WebViewClient/WebChromeClient 适配器和页面状态协调已迁入 `web` package；分享解析和外部 Scheme 导航已迁入 `navigation` package；WebView 下载事件入口已迁入 `downloads` package；网页文件选择协调器已迁入 `files` package。TabSessionController 协调标签元数据与 WebView 生命周期，WebViewHost 统一管理实例。应用切入后台时暂停全部 WebView，返回前台时恢复；前台切换标签不自动暂停后台 AI 页面。
- 工作区第一层 UI 已接入：标签列表显示分组标记；可从单个标签选择所属分组或取消分组；可新建、重命名、删除分组；删除分组不会关闭网页。标签 ID、标题、网址、当前标签和工作区分组状态会跨重启保存，兼容旧版只保存网址的会话数据。
- 双 WebView 分屏已在独立 PR #4 实现：从标签总览选择一个标签后，再选择另一个已打开标签；两个真实 WebView 被挂载到独立窗格中，同时可交互。竖屏上下分屏，横屏左右分屏；触摸窗格会切换当前操作标签。退出分屏、关闭分屏标签或新建标签时会重新挂回普通单页布局。分屏主、副标签 ID 会跨重启保存；如果对应标签已不存在则恢复为普通标签模式。
- 卡片缩略图 / favicon、任务搜索、拖动排序、固定标签、批量操作、可拖动缩放的浮动网页窗口、最小化 / 吸附、后台实例内存回收、动态资源发现、HLS、存储统计和 PWA 仍未实现。FLOATING 目前仍只是状态枚举，不作为已可用的界面功能。
