package com.evo.evorez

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
            ACTION_OPEN_SETTINGS -> openAppearance()
            ACTION_OPEN_BROWSER -> if (!prefs.onboardingDone) openOnboarding() else openBrowser()
            else -> if (!prefs.onboardingDone) openOnboarding() else openBrowser()
        }
    }

    private fun openBrowser() {
        startActivity(Intent(this, BrowserActivity::class.java))
        finish()
    }

    private fun openOnboarding() {
        startActivity(
            Intent(this, SetupActivity::class.java).putExtra(
                SetupActivity.EXTRA_ONBOARDING,
                true
            )
        )
        finish()
    }

    private fun openAppearance() {
        startActivity(Intent(this, SetupActivity::class.java))
        finish()
    }

    companion object {
        const val ACTION_OPEN_SETTINGS = "com.evo.evorez.ACTION_OPEN_SETTINGS"
        const val ACTION_OPEN_BROWSER = "com.evo.evorez.ACTION_OPEN_BROWSER"
    }
}
