package com.evo.evorez

import android.app.Application

class EvoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val prefs = PrefsManager(this)
        prefs.runStartupMigrations(this)
        prefs.applyTheme()
    }
}
