# 枯山架构说明

## 当前架构

枯山是 Android 原生应用，使用 Android WebView 加载第三方网站。它不是把网站放进跨域 iframe 的 PWA。

主要模块：

| 文件 | 当前职责 |
|---|---|
| `BrowserActivity.kt` | 浏览器主界面、标签生命周期、导航、WebView 回调、菜单 |
| `Web.kt` | WebView 配置、UA、桌面布局注入、夜间模式 |
| `Prefs.kt` | 普通设置和标签恢复数据 |
| `SecretStore.kt` | 使用 Android Keystore 加密服务凭据 |
| `Downloader.kt` | 网络下载、资源探测、SAF / MediaStore 保存 |
| `SnifferActivity.kt` | 嗅探结果展示和批量下载交互 |
| `ReaderActivity.kt` | 阅读模式 |
| `BookmarksActivity.kt` | 书签、历史、导入导出 |
| `SettingsActivity.kt` | 设置界面 |
| `Translation.kt` | Google 免费翻译与 OpenAI 兼容接口 |
| `Js.kt` | 内置脚本加载和受控 evaluateJavascript 调用 |
| `assets/sniff.js` | 当前页面 DOM 资源扫描、正文提取 |
| `assets/translate.js` | 网页文本收集和翻译回填 |
| `assets/home.html` | 内置首页 |

## 数据位置

- WebView 的 Cookie、Local Storage、IndexedDB、缓存等属于应用自己的 WebView 数据目录。
- 普通偏好设置使用 SharedPreferences。
- 翻译 API Key 单独存入 `kushan_secrets`，密文由 Android Keystore 密钥保护。
- 下载文件通过用户授权的 SAF 目录保存；未指定时使用系统下载目录下的 Kushan 子目录。
- 书签和历史由独立模块管理。

WebView 的网站存储配额由 WebView / Android 实现和设备可用空间共同决定。不能把 `largeHeap` 或应用缓存当成无限存储配额。米仓后续应使用独立文件目录 + 数据库索引，不应把大量内容塞进 WebView 缓存或 SharedPreferences。

## 当前已知耦合

`BrowserActivity.kt` 仍承担过多职责：标签数据、WebView 创建销毁、UI 刷新、导航、弹窗、新窗口、文件选择、下载入口和页面回调集中在一个 Activity。其他功能已有独立文件，但主控制器尚未完成解耦。

## 目标模块边界

后续按可独立测试的职责拆分，不一次性推翻现有代码：

1. `TabRepository`：标签元数据、排序、分组、恢复数据。
2. `WebViewPool` / `WebViewHost`：WebView 创建、复用、销毁、内存压力回收。
3. `WorkspaceController`：任务总览、浮动窗口、并排布局、拖动缩放。
4. `NavigationController`：地址输入、分享 Intent、外部 Scheme、新窗口。
5. `DownloadManager`：任务队列、重试、进度、保存目标。
6. `ResourceSniffer`：DOM 发现与网络资源发现分开，避免把页面扫描误称为完整抓包。
7. `StorageManager`：空间统计、文件目录、备份与导出。
8. `PrivacyController`：站点权限、Cookie / 第三方 Cookie 策略、自动填充与站点数据清理。

## 多任务性能原则

- 标签元数据与 WebView 实例分开管理。
- 页面可见性、加载状态、最近使用时间和内存状态必须独立记录。
- 不承诺所有隐藏 WebView 永远存活；Android 内存压力可能回收渲染进程。
- 页面被系统回收后，应保留 URL 和可恢复的导航信息；不能伪称能恢复正在生成的 AI 回复。
- 优先保证当前页面流畅，再按内存预算保留最近使用的后台页面。
- WebView 必须有明确的销毁路径，关闭标签时释放实例。

## 构建

仓库的 GitHub Actions 工作流 `.github/workflows/build.yml` 使用 JDK 17 和 Gradle 8.9 执行：

```bash
gradle :app:assembleDebug --no-daemon --stacktrace
```

构建产物由 Actions 上传为 Artifact。只有 main 分支的工作流会更新 rolling release。工作分支构建不会覆盖正式下载入口。
