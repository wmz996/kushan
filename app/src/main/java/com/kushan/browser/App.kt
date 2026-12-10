package com.kushan.browser

import android.app.Application
import android.os.Build
import android.webkit.WebView

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 28 && Application.getProcessName().endsWith(":incognito")) {
            // The private Activity runs in a dedicated process and therefore a separate
            // Chromium data directory, including isolated cookies and web storage.
            WebView.setDataDirectorySuffix("kushan_incognito")
        }
        Prefs.init(this)
        com.kushan.browser.web.LocalAssets.init(this)
    }
}
