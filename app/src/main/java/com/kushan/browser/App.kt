package com.kushan.browser

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        com.kushan.browser.web.LocalAssets.init(this)
    }
}
