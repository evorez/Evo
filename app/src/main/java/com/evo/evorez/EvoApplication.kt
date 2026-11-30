package com.evo.evorez

import android.app.Application
import android.content.pm.ApplicationInfo
import android.webkit.WebView
import com.evo.evorez.net.SecureDnsEngine
import com.evo.evorez.profiles.ProfileManager
import com.evo.evorez.ui.EvoToast

class EvoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
        EvoToast.registerLifecycle(this)
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true)
        }
        ProfileManager.prunePendingWebViewProfiles(this)
        DebugPerfMonitor.init(this)
        val prefs = PrefsManager(this)
        prefs.runStartupMigrations(this)
        prefs.applyTheme()
        SecureDnsEngine.init(this)
        FastDownloadEngine.scheduleStartupCacheCleanup(this)
    }
}
