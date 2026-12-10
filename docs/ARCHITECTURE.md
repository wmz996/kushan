# 架构

## 一句话

Activity 只装配界面，WebView 只由 `:web` 托管，业务逻辑只写在 `BrowserSession`，窗格布局只由 `:workspace` 计算。

## 模块与依赖

```
:app
  ├─ :web        WebView 托管
  ├─ :ai         站点适配 / 脚本 / 解析
  ├─ :workspace  窗格布局状态机
  └─ :core       模型 / 存储 / 工具
```

`web`、`ai`、`workspace` 都只依赖 `core`，彼此零依赖。这样加功能时改动范围是可控的：

| 想做的事 | 改哪里 |
|---|---|
| 支持新 AI 站点 | `ai/SiteAdapter.kt` |
| 改广播/收取流程 | `app/session/BrowserSession.kt` |
| 加 6 窗格、画中画 | `workspace` + `PaneGrid` |
| 改 WebView 行为（UA、下载、权限） | `web/WebHost`、`web/WebConfig` |
| 加新存储（历史、书签） | `core/storage` |

## 关键决定

### WebView 跟着标签走，不跟着窗格走

窗格切换标签时，是把同一个 WebView 从旧容器挪到新容器，不是新建。所以登录态、对话历史、滚动位置都不会丢。`WebHost` 用 `tabId → WebView` 的 Map 做唯一托管。

1 / 2 / 4 布局切换只是改变容器的位置和大小，WebView 实例不变。缩窗格时被腾空的 WebView 会挪进一个 1×1 的隐藏容器（仍然挂在窗口上），避免被系统当作不可见页面节流。

### 状态只有一个所有者

`WorkspaceState` 持有窗格列表、每个窗格绑定的 `tabId`、焦点窗格、每个窗格的状态。UI 不自己记这些；`BrowserSession` 也不记。所有变更都走 `WorkspaceState` 的方法，方法返回「被腾空的 tabId」，由 session 决定销毁还是留后台。

### 广播与收取

```
用户输入
  → 对每个窗格先跑一次 collect，记下基线文本
  → 对每个窗格注入 send 脚本（填输入框 + 点发送）
  → 每 1.5s 注入 collect
  → 判断：还在流式输出？（stop 按钮存在）
  → 文本变了且与基线不同 → 等待稳定
  → 连续两次相同 → 判定结束，写入收集箱
```

基线很重要：否则发完立刻读，读到的是上一轮的回答。

### 注入脚本

- 文本用 `JSONObject.quote` 转义，避免引号、换行、中文标点把脚本打断。
- 选择器以 JSON 数组传给页面，页面里逐个尝试并检查可见性（宽高 > 2、非 hidden），取最后一个可见元素（通常是底部最新一条）。
- 输入框分两类处理：`textarea/input` 走原生 value setter + input 事件；`contenteditable` 走 selection + `execCommand('insertText')`，失败再退回 `textContent` + `InputEvent`。
- `evaluateJavascript` 的回调经常是「JSON 字符串的字面量」，所以解析器会剥一层。

### 安全

- 不开 `addJavascriptInterface`，页面拿不到原生对象。
- 证书错误一律 `handler.cancel()`，不给「继续访问」。
- 混合内容 `MIXED_CONTENT_NEVER_ALLOW`。
- 麦克风/摄像头请求默认拒绝。
- 不开 `file://` 访问、不开 `allowContentAccess`。
- 明文 http 允许（清单里 `usesCleartextTraffic="true"`），否则国内大量站点打不开；要更严格就改成 false。

## 生命周期

- `onPause` 存会话快照（标签、布局、窗格绑定、焦点），`start()` 时恢复并重新加载有地址的标签。
- 屏转由 `configChanges` 吞掉，不重建 Activity，WebView 不会重载。
- `onRenderProcessGone` 时销毁该 WebView 并按原地址重建，避免整个应用被系统杀掉。
- 退出时统一 `destroyAll()`。

## 测试

`workspace` 的布局状态机、`core` 的 URL 解析、`ai` 的解析与脚本转义都有单元测试，CI 每次跑全模块 `testDebugUnitTest`。
