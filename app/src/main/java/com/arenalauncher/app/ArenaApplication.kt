package com.arenalauncher.app

import android.app.Application

class ArenaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PrefsManager(this).applyTheme()
    }
}
