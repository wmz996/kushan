package com.kushan.core.storage

import android.content.Context
import android.content.SharedPreferences

/** 全局设置。只有这里读写 SharedPreferences，其它模块通过它取值。 */
object Prefs {
    private const val FILE = "kushan_settings"
    private const val KEY_DESKTOP = "desktop_mode"
    private const val KEY_ENGINE = "search_engine"
    private const val KEY_LAYOUT = "layout_panes"
    private const val KEY_JSON = "setting_json"
    private const val KEY_AUTOPOLL = "auto_poll"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"

    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }

    private fun ready(): Boolean = ::sp.isInitialized

    var desktopMode: Boolean
        get() = ready() && sp.getBoolean(KEY_DESKTOP, false)
        set(value) = sp.edit().putBoolean(KEY_DESKTOP, value).apply()

    var searchEngine: String
        get() = if (ready()) sp.getString(KEY_ENGINE, "bing") ?: "bing" else "bing"
        set(value) = sp.edit().putString(KEY_ENGINE, value).apply()

    var layoutPanes: Int
        get() = if (ready()) sp.getInt(KEY_LAYOUT, 2) else 2
        set(value) = sp.edit().putInt(KEY_LAYOUT, value).apply()

    var autoPoll: Boolean
        get() = !ready() || sp.getBoolean(KEY_AUTOPOLL, true)
        set(value) = sp.edit().putBoolean(KEY_AUTOPOLL, value).apply()

    var keepScreenOn: Boolean
        get() = ready() && sp.getBoolean(KEY_KEEP_SCREEN_ON, false)
        set(value) = sp.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()

    fun getRaw(key: String): String? = if (ready()) sp.getString(key, null) else null

    fun putRaw(key: String, value: String?) {
        if (!ready()) return
        sp.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }
}
