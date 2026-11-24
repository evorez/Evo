package com.evo.evorez

import android.app.Application

class EvoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PrefsManager(this).applyTheme()
    }
}
