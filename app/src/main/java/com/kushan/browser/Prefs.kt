package com.kushan.browser

import android.content.Context
import android.content.SharedPreferences

object Prefs {

    const val HOME = "file:///android_asset/home.html"

    private lateinit var sp: SharedPreferences
    private lateinit var secretSp: SharedPreferences

    fun init(c: Context) {
        if (!::sp.isInitialized) {
            sp = c.applicationContext.getSharedPreferences("kushan", Context.MODE_PRIVATE)
            secretSp = c.applicationContext.getSharedPreferences("kushan_secrets", Context.MODE_PRIVATE)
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

    var searchEngine: String
        get() = sp.getString("engine", "bing") ?: "bing"
        set(v) = edit { putString("engine", v) }
}
