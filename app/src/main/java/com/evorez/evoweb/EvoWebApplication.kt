package com.evorez.evoweb

import android.app.Application

class EvoWebApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PrefsManager(this).applyTheme()
    }
}
