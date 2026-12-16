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
        instance = this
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
            val shown = showCrashDialog(
                crashAnchorActivity,
                "Crash — ye screenshot karo",
                report,
                killOnClose = true
            )
            if (!shown) {
                previous?.uncaughtException(thread, throwable) ?: exitProcess(1)
            }
        }
    }

    /**
     * Shows [report] in a dialog anchored to [activity]. Returns false when no dialog
     * could be shown. [killOnClose] = true for uncaught crashes (process must die),
     * false for caught failures (app continues after the screenshot).
     */
    private fun showCrashDialog(
        activity: Activity?,
        title: String,
        report: String,
        killOnClose: Boolean
    ): Boolean {
        if (activity == null || activity.isFinishing || activity.isDestroyed) return false
        return runCatching {
            AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(report.take(6000))
                .setCancelable(false)
                .setPositiveButton(if (killOnClose) "App band karo" else "Theek hai, band karo") { _, _ ->
                    if (killOnClose) {
                        activity.finishAffinity()
                        Process.killProcess(Process.myPid())
                    } else {
                        runCatching { activity.window.decorView.rootView.requestLayout() }
                    }
                }
                .show()
        }.isSuccess
    }

    companion object {
        @Volatile
        private var instance: EvoApplication? = null

        /**
         * M35/M36: append a failure report to filesDir/crash_report.txt so guarded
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

        /**
         * M36: one call for every caught failure — save the stack, show it on screen
         * (dismissable, so the app keeps running after the screenshot), and only fall
         * back to a toast when no activity can host the dialog. Never throws.
         */
        fun reportCaught(context: Context, tag: String, t: Throwable) {
            runCatching {
                saveCrashReport(context, tag, t)
                val activity = instance?.crashAnchorActivity
                val report = buildString {
                    appendLine("=== CAUGHT: $tag ===")
                    appendLine("Thread: ${Thread.currentThread().name}")
                    appendLine(t.toString())
                    append(t.stackTraceToString())
                }
                val shown = instance?.showCrashDialog(
                    activity,
                    "Crash pakdi gayi — ye screenshot karo",
                    report,
                    killOnClose = false
                ) == true
                if (!shown) {
                    android.widget.Toast.makeText(
                        context.applicationContext,
                        "Failed: ${t.javaClass.simpleName}",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }
}
