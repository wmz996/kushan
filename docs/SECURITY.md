# 枯山安全边界

## 目标

枯山是一个可打开任意网站的 Android WebView 浏览器。它会接触网站登录态，因此不能把“自制”理解成天然安全。安全性来自明确的隔离边界、最小权限、可信凭据管理和可审计的代码。

## 网站密码与登录态

- 枯山不实现网站密码库，不把 Google、AI 网站或其他网站的用户名/密码写入自己的 SharedPreferences、数据库或日志。
- 网站登录态由 WebView 的 Cookie / 网站存储机制维持。登录态不是网站密码；Cookie 或会话令牌泄露后，攻击者仍可能在有效期内冒用登录状态。
- 网站密码应由用户自己的 KeePass 和 Android 自动填充服务管理。是否弹出自动填充由系统服务决定，枯山不复制密码到应用自己的存储。
- 网页不能因为在枯山里打开，就直接读取其他网站的 Cookie、DOM 或 IndexedDB；浏览器的同源隔离仍然生效。但钓鱼页面可以诱导用户主动输入密码，浏览器漏洞或被攻陷的设备也可能突破隔离。

## 应用侧保护

- 不向任意网页注册 JavaScript 原生桥接接口（例如 `addJavascriptInterface`）。网页脚本只能操作当前网页自己的 DOM；枯山内部功能通过受控的 WebView 回调执行。
- 翻译服务 API Key 使用 Android Keystore 生成的 AES-GCM 密钥加密，密文单独保存在 `kushan_secrets` 偏好文件。旧版本明文 API Key 在首次读取时迁移并删除。
- Android 云备份和设备迁移排除 WebView 配置文件（包括 Cookie / 登录态）以及加密密钥密文文件。普通设置和书签仍可按系统备份规则处理。
- 下载器不让 OkHttp 自动跨站转发手工设置的 Cookie。重定向逐跳处理，每一跳按目标 URL 重新从 CookieManager 取 Cookie；HTTPS 下载不允许降级跳转到 HTTP。
- SSL 证书错误必须拒绝，不能提供“忽略证书继续访问”的默认路径。

## 仍需注意的风险

- 为了兼容普通 HTTP 网站，浏览器允许用户导航到 HTTP 页面。HTTP 页面本身没有传输加密；不要在 HTTP 页面登录或输入敏感信息。
- 当前 WebView 为兼容网站启用了 JavaScript 和第三方 Cookie。这有助于部分站点运行，但会扩大跟踪面；后续应按站点或工作区提供更细的隐私控制，而不是全局粗暴关闭。
- 混合内容默认为 `MIXED_CONTENT_NEVER_ALLOW`：HTTPS 页面里的 HTTP 子资源会被拦截。设置里可以手动放宽为兼容模式（会明确标注中间人风险），个别老站点缺图时才会用到。
- Android WebView 与 Chrome 的自动填充体验并不完全相同。用户应确认 KeePass 的自动填充目标域名与当前登录网站一致，不要在陌生域名上手动填入主账号密码。
- 设备解锁、系统级恶意软件、Root、调试构建或操作系统漏洞不在应用自身隔离能力可完全防御的范围内。

## 应用内资源与本地存储边界

- 内置页面（首页，以及后续可能接入的 PWA 外壳）通过 `WebViewAssetLoader` 以 `https://appassets.androidplatform.net/assets/...` 提供，不再使用 `file:///android_asset`。首页 URL 在首次启动时自动迁移。
- 因为不再需要 `file://`，WebView 统一设置 `allowFileAccess=false`、`allowContentAccess=false`、`setAllowFileAccessFromFileURLs(false)`、`setAllowUniversalAccessFromFileURLs(false)`；任何网页都无法通过 file/content 方案读到应用私有文件或用户文档。
- `saveFormData=false`，并且关闭旧版 `savePassword`：登录框内容不会被枯山自己持久化，网站密码只存在于系统自动填充/密码管理器的管辖范围。
- Android 10+ 未指定 SAF 目录时，下载通过 MediaStore 写入 `Download/Kushan`。应用只对自己创建的下载记录进行写入，不申请 `WRITE_EXTERNAL_STORAGE` 或全盘文件访问权限；下载完成后文件对用户和文件管理器可见。Android 9 及更早版本回退到应用私有目录。用户指定 SAF 目录时，只使用用户明确授权的目录 URI。
- 已移除 `WRITE_EXTERNAL_STORAGE` 权限；写公共目录只经由用户授权的 SAF URI。
- `largeHeap` 已开启，供多 WebView 并行使用；后台页面按策略释放并保留 URL/标题用于恢复，不承诺恢复正在生成的网页内容。

## 安全回归检查

1. 搜索代码，确认没有新增 `addJavascriptInterface`。
2. 确认 API Key 不以明文出现在 SharedPreferences、日志或 Git 历史的新提交中。
3. 用两个不同域名测试下载重定向，确认源站 Cookie 不会发送到跳转目标域名。
4. 确认 HTTPS 下载重定向到 HTTP 时被拒绝。
5. 确认 SSL 错误仍然取消连接。
6. 确认备份规则排除 `app_webview/` 和 `kushan_secrets.xml`。
7. 确认 `WebSettings.allowFileAccess` 与 `allowContentAccess` 仍为 false，首页仍从 `appassets.androidplatform.net` 加载。
8. Android 10+ 确认未选择保存目录时，下载文件落在 `Download/Kushan`，且没有申请全盘存储权限；Android 9 及更早版本确认回退到应用私有目录。
