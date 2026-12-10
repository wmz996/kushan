# 安全取舍

## 不做的事

- 不注入 `addJavascriptInterface`。页面脚本无法调用原生方法，这是 WebView 里最容易出洞的地方。
- 不忽略证书错误。`onReceivedSslError` 直接 `cancel()`，没有「仍然继续」。
- 不允许混合内容（https 页面里的 http 资源）。
- 不允许 `file://` 与 `content://` 访问。
- 麦克风、摄像头请求默认拒绝并提示。
- 不申请悬浮窗权限，不做系统级覆盖层。

## 有意的放宽

- **允许明文 http**：`usesCleartextTraffic="true"`。国内仍有大量站点只有 http，全禁等于不能用。要收紧就改清单这一行。
- **第三方 Cookie 允许**：多窗口同时登录多个站点需要它，否则切窗格就掉登录。
- **下载走系统下载器**：不自己实现网络栈，不额外带 Cookie 去请求（旧版为了嗅探资源会带 Cookie，这一版没有该能力）。

## 权限

| 权限 | 用途 |
|---|---|
| INTERNET | 浏览 |
| ACCESS_NETWORK_STATE | 判断网络状态 |
| WRITE_EXTERNAL_STORAGE（maxSdk 28） | 旧系统下载落盘 |

没有通知、没有悬浮窗、没有后台服务。

## 数据

- 会话快照、设置：应用私有 SharedPreferences。
- 收集箱：应用私有文件目录。
- 没有账号、没有云同步、没有埋点。卸载即清空。

## 页面 JS 桥（1.1 起）

1.1 为了长按菜单和 blob 下载，给每个 WebView 挂了一个只暴露两个方法的桥（名字 `kushan`）：

- `longPress(url, image, text)`：上报长按目标的地址，原生弹菜单
- `download(name, mime, dataUrl)`：页面把文件转成 data URL 交过来落盘

约束：

- 没有反射入口、没有 `getClass`、不接受任意命令，方法参数只当字符串处理
- 落盘前过滤文件名（去路径分隔符与控制字符），单文件上限 48MB，只写进「下载/Kushan」和应用自己的下载目录
- 桥只在页面上下文可用（targetSdk 34 默认只对安全来源注入），`file://` 与 `content://` 仍禁止访问
- 这意味着页面理论上能诱导写文件，所以不接受来自不可信站点的批量下载；如需更严格，可把 `download` 改成只在长按菜单确认后启用
