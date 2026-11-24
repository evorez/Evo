package com.evorez.evoweb

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

class LauncherActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        when (intent?.action) {
            ACTION_OPEN_SETTINGS -> openAppearance()
            ACTION_OPEN_BROWSER -> openBrowser()
            else -> openBrowser()
        }
    }

    private fun openBrowser() {
        startActivity(Intent(this, BrowserActivity::class.java))
        finish()
    }

    private fun openAppearance() {
        startActivity(Intent(this, SetupActivity::class.java))
        finish()
    }

    companion object {
        const val ACTION_OPEN_SETTINGS = "com.evorez.evoweb.ACTION_OPEN_SETTINGS"
        const val ACTION_OPEN_BROWSER = "com.evorez.evoweb.ACTION_OPEN_BROWSER"
    }
}
