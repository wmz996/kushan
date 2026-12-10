package com.kushan.browser

import android.content.Context
import android.content.SharedPreferences

object Prefs {

    /** 内置页面放在 https 源上，而不是 file://，这样 WebView 可以彻底关掉文件访问 */
    const val HOME = "https://appassets.androidplatform.net/assets/home.html"
    const val LEGACY_HOME = "file:///android_asset/home.html"

    private lateinit var sp: SharedPreferences
    private lateinit var secretSp: SharedPreferences

    fun init(c: Context) {
        if (!::sp.isInitialized) {
            sp = c.applicationContext.getSharedPreferences("kushan", Context.MODE_PRIVATE)
            secretSp = c.applicationContext.getSharedPreferences("kushan_secrets", Context.MODE_PRIVATE)
            migrateLegacyHome()
        }
    }

    /** 老版本把首页存成 file://，换成 https 的本地资产源 */
    private fun migrateLegacyHome() {
        val last = sp.getString("last_url", "") ?: ""
        if (last.startsWith("file:///android_asset")) {
            sp.edit().putString("last_url", HOME).apply()
        }
        val tabs = sp.getString("tabs", "") ?: ""
        if (tabs.contains("file:///android_asset")) {
            sp.edit().putString("tabs", tabs.replace(LEGACY_HOME, HOME)).apply()
        }
    }

    private fun edit(block: SharedPreferences.Editor.() -> Unit) {
        sp.edit().apply(block).apply()
    }

    var desktop: Boolean
        get() = sp.getBoolean("desktop", true)
        set(v) = edit { putBoolean("desktop", v) }

    /** 自定义 UA，空则用内置桌面 UA */
    var ua: String
        get() = sp.getString("ua", "") ?: ""
        set(v) = edit { putString("ua", v) }

    var textZoom: Int
        get() = sp.getInt("text_zoom", 100)
        set(v) = edit { putInt("text_zoom", v) }

    var bgUri: String
        get() = sp.getString("bg", "") ?: ""
        set(v) = edit { putString("bg", v) }

    var saveTree: String
        get() = sp.getString("save_tree", "") ?: ""
        set(v) = edit { putString("save_tree", v) }

    var lastUrl: String
        get() = sp.getString("last_url", "") ?: ""
        set(v) = edit { putString("last_url", v) }

    var tabsJson: String
        get() = sp.getString("tabs", "") ?: ""
        set(v) = edit { putString("tabs", v) }

    var workspaceJson: String
        get() = sp.getString("workspace", "") ?: ""
        set(v) = edit { putString("workspace", v) }

    var night: Boolean
        get() = sp.getBoolean("night", false)
        set(v) = edit { putBoolean("night", v) }

    /** google / openai / off */
    var provider: String
        get() = sp.getString("provider", "google") ?: "google"
        set(v) = edit { putString("provider", v) }

    var targetLang: String
        get() = sp.getString("target_lang", "zh-CN") ?: "zh-CN"
        set(v) = edit { putString("target_lang", v) }

    var apiBase: String
        get() = sp.getString("api_base", "") ?: ""
        set(v) = edit { putString("api_base", v) }

    /**
     * API keys are encrypted with an Android Keystore AES-GCM key.
     * Migrate the previous plaintext preference once, then remove it.
     */
    var apiKey: String
        get() {
            val encrypted = SecretStore.read(secretSp, "api_key_enc")
            if (encrypted.isNotEmpty()) return encrypted
            val legacy = sp.getString("api_key", "") ?: ""
            if (legacy.isNotEmpty()) {
                SecretStore.write(secretSp, "api_key_enc", legacy)
                sp.edit().remove("api_key").apply()
            }
            return legacy
        }
        set(v) {
            SecretStore.write(secretSp, "api_key_enc", v)
            sp.edit().remove("api_key").apply()
        }

    var apiModel: String
        get() = sp.getString("api_model", "") ?: ""
        set(v) = edit { putString("api_model", v) }

    var quick: String
        get() = sp.getString("quick", "") ?: ""
        set(v) = edit { putString("quick", v) }

    /**
     * 默认禁止 HTTPS 页面里的 HTTP 资源。个别老站点会因此缺图，可在设置里手动放开。
     */
    var allowMixed: Boolean
        get() = sp.getBoolean("allow_mixed", false)
        set(v) = edit { putBoolean("allow_mixed", v) }

    var searchEngine: String
        get() = sp.getString("engine", "bing") ?: "bing"
        set(v) = edit { putString("engine", v) }

    /** 全站默认页面缩放（百分比） */
    var zoom: Int
        get() = sp.getInt("zoom", 100)
        set(v) = edit { putInt("zoom", v) }

    /** 按域名记住的缩放，JSON: {"example.com":130} */
    var siteZoom: String
        get() = sp.getString("site_zoom", "") ?: ""
        set(v) = edit { putString("site_zoom", v) }

    fun zoomFor(host: String): Int {
        if (host.isBlank()) return zoom
        return try {
            val o = org.json.JSONObject(siteZoom)
            if (o.has(host)) o.optInt(host, zoom) else zoom
        } catch (e: Exception) {
            zoom
        }
    }

    fun setZoomFor(host: String, value: Int) {
        try {
            val o = try {
                org.json.JSONObject(siteZoom)
            } catch (e: Exception) {
                org.json.JSONObject()
            }
            if (host.isBlank()) {
                zoom = value
                return
            }
            if (value == zoom) o.remove(host) else o.put(host, value)
            siteZoom = o.toString()
        } catch (e: Exception) {
        }
    }

    /** 兼容 UA：把 WebView 的 "; wv" 标识去掉，减少部分站点的「不安全浏览器」判定 */
    var compatUa: Boolean
        get() = sp.getBoolean("compat_ua", true)
        set(v) = edit { putBoolean("compat_ua", v) }
}
