package com.kushan.app

import android.app.Application
import com.kushan.core.storage.CollectStore
import com.kushan.core.storage.Prefs

class KushanApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        CollectStore.init(this)
    }
}
