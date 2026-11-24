package com.arenalauncher.app

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

class LauncherActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        val prefs = PrefsManager(this)
        when (intent?.action) {
            ACTION_OPEN_SETTINGS -> {
                openSetup()
            }
            ACTION_OPEN_BROWSER -> {
                openBrowser()
            }
            ACTION_LAUNCH_ARENA -> {
                ArenaLauncherHelper.launch(this, prefs, urlOverride = "https://arena.ai")
                finish()
            }
            ACTION_LAUNCH_CONFIGURED -> {
                ArenaLauncherHelper.launch(this, prefs)
                finish()
            }
            ACTION_LAUNCH_LEADERBOARD -> {
                ArenaLauncherHelper.launch(
                    this,
                    prefs,
                    urlOverride = "https://arena.ai/leaderboard"
                )
                finish()
            }
            else -> {
                if (prefs.homeScreenMode == PrefsManager.HomeScreenMode.ARENA && prefs.setupCompleted && prefs.autoLaunch) {
                    ArenaLauncherHelper.launch(this, prefs)
                    finish()
                } else {
                    openBrowser()
                }
            }
        }
    }

    private fun openBrowser() {
        startActivity(Intent(this, BrowserActivity::class.java))
        finish()
    }

    private fun openSetup() {
        startActivity(Intent(this, SetupActivity::class.java))
        finish()
    }

    companion object {
        const val ACTION_LAUNCH_ARENA = "com.arenalauncher.app.ACTION_LAUNCH_ARENA"
        const val ACTION_LAUNCH_CONFIGURED = "com.arenalauncher.app.ACTION_LAUNCH_CONFIGURED"
        const val ACTION_LAUNCH_LEADERBOARD = "com.arenalauncher.app.ACTION_LAUNCH_LEADERBOARD"
        const val ACTION_OPEN_SETTINGS = "com.arenalauncher.app.ACTION_OPEN_SETTINGS"
        const val ACTION_OPEN_BROWSER = "com.arenalauncher.app.ACTION_OPEN_BROWSER"
    }
}
