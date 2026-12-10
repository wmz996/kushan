# 枯山 · 多窗格 AI 浏览器

一个自用的安卓 WebView 浏览器。这一版只做一件事，但尽量做扎实：

**一屏开多个 AI 网页，同一段指令一次广播，回复自动收回收集箱。**

1.0.0 是彻底重写。旧版把标签、嗅探、阅读模式、翻译全塞在一个 1500 行的 Activity 里，改一处崩一片，已经删掉重做。

## 它解决什么问题

同时问 ChatGPT、Claude、Gemini、Kimi、DeepSeek，最烦的不是问，是来回切窗口复制粘贴。这里的做法：

1. 选布局：1 / 2 / 4 个窗格，每个窗格放一个站点，各自登录、各自保留对话。
2. 在底部输入一段指令，点「广播」，四个窗格同时填入并发送。
3. 每个窗格标题条显示状态：发送中 / 生成中 / 已回传 / 失败。
4. 生成结束的内容自动进「收集箱」，可以逐条复制，也可以整份导出成 Markdown 发给别人或丢进分析工具。

广播和收取都用注入脚本完成，不依赖站点的开放接口，所以理论上任何有输入框的网页都能用；已知站点有专门的适配表，未知站点走通用兜底。

## 安装

到 [Releases](https://github.com/wmz996/kushan/releases/latest) 下载 `kushan.apk`。debug 签名，自用。

要求 Android 7.0（API 24）以上。

## 用法

- **地址栏**：输入网址或搜索词，回车在当前焦点窗格打开。
- **底部广播条**：输入内容 → 广播。发送对象是所有「已经打开网页」的窗格。
- **收取全部**：不等自动识别，立刻抓一次每个窗格的最后一条回复。
- **收集箱**：全部复制 / 分享 / 逐条查看。存本地文件，退出不丢。
- **标签页**：菜单里可以查看全部标签，点一下放进当前窗格；多余的标签留在后台，网页状态不丢。
- **桌面版**：菜单里切换。改 UA + 把 viewport 拉到 1280，很多站点才会显示完整侧栏。
- **点击窗格标题条**可以切换焦点窗格；地址栏跟随焦点窗格。

## 模块

```
app       界面 + 业务编排（BrowserSession、MainActivity、窗格 UI、弹层）
core      数据模型、设置、会话快照、收集箱存储、URL 解析
web       WebView 托管：创建、生命周期、桌面模式、下载、文件选择、新窗口
ai        站点适配表、注入脚本、结果解析
workspace 窗格布局与状态机（纯逻辑，有单测）
```

依赖方向是单向的：`app → {web, ai, workspace} → core`。`web` / `ai` / `workspace` 之间互不依赖，加功能时按模块改，不需要动别的层。

## 加一个站点

只改 `ai/.../SiteAdapter.kt` 里的 `all` 列表，填四组选择器：

```kotlin
SiteAdapter(
    id = "newsite",
    name = "新站点",
    hosts = listOf("newsite.com"),
    homeUrl = "https://newsite.com/",
    composer = listOf("textarea", "div[contenteditable='true']"),  // 输入框
    send = listOf("button[type='submit']"),                        // 发送按钮
    reply = listOf(".markdown", "[class*='message']"),             // 回复正文
    streaming = listOf("button[aria-label*='Stop']"),              // 生成中标志
    color = 0xFF888888.toInt()
)
```

不用改业务代码，也不用碰 WebView。

## 已知边界

- 站点改版会让选择器失效。表现是「未找到输入框」或收到的内容不对，改适配表即可，不用重装。
- 未知站点只能近似抓取：取页面里最后一块较大的文本，界面上会标「近似」。
- 广播是「模拟人打字 + 点发送」，不是官方 API，个别站点可能因为按钮防抖需要多点一次。
- 自动收取靠轮询（1.5 秒一次，最多约两分钟）。太长或一直流式输出的回答可能超时，用「收取全部」兜底。
- 不含旧版的资源嗅探、阅读模式、翻译。这些是独立能力，后面按模块加回来，不塞进主流程。

## 文档

- [架构](docs/ARCHITECTURE.md)
- [多窗格协作设计](docs/AI_WORKSPACE.md)
- [安全取舍](docs/SECURITY.md)
- [早期需求存档](docs/BROWSER_WORKSPACE_PLAN.md)

## 构建

```bash
gradle testDebugUnitTest
gradle :app:assembleDebug
```

推送到 `main` 后 GitHub Actions 会自动构建并把 APK 发到 `latest` release。
