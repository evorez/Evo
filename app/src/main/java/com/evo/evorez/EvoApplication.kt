package com.evo.evorez

import android.app.Activity
import android.app.Application
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.webkit.WebView
import com.evo.evorez.net.SecureDnsEngine
import com.evo.evorez.profiles.ProfileManager
import com.evo.evorez.ui.DisplayRefreshHelper
import com.evo.evorez.ui.EvoToast

class EvoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
        EvoToast.registerLifecycle(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                DisplayRefreshHelper.enableMaxRefreshRate(activity)
            }

            override fun onActivityStarted(activity: Activity) = Unit

            override fun onActivityResumed(activity: Activity) {
                DisplayRefreshHelper.enableMaxRefreshRate(activity)
            }

            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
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
