package com.evo.evorez

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.Process
import android.webkit.WebView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess
import com.evo.evorez.net.SecureDnsEngine
import com.evo.evorez.profiles.ProfileManager
import com.evo.evorez.ui.DisplayRefreshHelper
import com.evo.evorez.ui.EvoToast

class EvoApplication : Application() {

    /** M31: most recent resumed activity — anchor for the crash-report dialog. */
    @Volatile
    private var crashAnchorActivity: Activity? = null

    override fun onCreate() {
        super.onCreate()
        installCrashReporter()
        EvoToast.registerLifecycle(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                DisplayRefreshHelper.enableMaxRefreshRate(activity)
            }

            override fun onActivityStarted(activity: Activity) = Unit

            override fun onActivityResumed(activity: Activity) {
                DisplayRefreshHelper.enableMaxRefreshRate(activity)
                crashAnchorActivity = activity
            }

            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) {
                if (crashAnchorActivity === activity) {
                    crashAnchorActivity = null
                }
            }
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

    /**
     * M31: any uncaught crash shows its full stack on-screen (screenshot it to the dev)
     * and saves it to filesDir/crash_report.txt — turns "Crash" reports into root causes.
     * If no activity is available to host the dialog, the system handler takes over.
     */
    private fun installCrashReporter() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val report = buildString {
                appendLine("=== Evo crash $stamp ===")
                appendLine("Thread: ${thread.name}")
                appendLine(throwable.toString())
                append(throwable.stackTraceToString())
                appendLine()
            }
            runCatching {
                File(filesDir, "crash_report.txt").appendText(report)
            }
            var shown = false
            val activity = crashAnchorActivity
            if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
                shown = runCatching {
                    AlertDialog.Builder(activity)
                        .setTitle("Crash — ye screenshot karo")
                        .setMessage(report.take(6000))
                        .setCancelable(false)
                        .setPositiveButton("App band karo") { _, _ ->
                            activity.finishAffinity()
                            Process.killProcess(Process.myPid())
                        }
                        .show()
                }.isSuccess
            }
            if (!shown) {
                previous?.uncaughtException(thread, throwable) ?: exitProcess(1)
            }
        }
    }

    companion object {
        /**
         * M35: append a caught-failure report to filesDir/crash_report.txt so guarded
         * paths (which no longer die) still leave a full stack behind for diagnosis.
         */
        fun saveCrashReport(context: Context, tag: String, t: Throwable) {
            runCatching {
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                File(context.applicationContext.filesDir, "crash_report.txt").appendText(
                    "=== $tag @ $stamp ===\n$t\n${t.stackTraceToString()}\n\n"
                )
            }
        }
    }
}
