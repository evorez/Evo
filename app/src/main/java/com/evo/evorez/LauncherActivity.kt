package com.evo.evorez

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.evo.evorez.profiles.ProfileManager

class LauncherActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        val prefs = PrefsManager(this)
        when (intent?.action) {
            ProfileManager.ACTION_OPEN_PROFILE -> {
                if (!prefs.onboardingDone) {
                    openOnboarding()
                } else {
                    val reqProfileId = intent?.getStringExtra(ProfileManager.EXTRA_PROFILE_ID)
                    startActivity(
                        Intent(this, BrowserActivity::class.java).apply {
                            action = ProfileManager.ACTION_OPEN_PROFILE
                            if (!reqProfileId.isNullOrBlank()) {
                                putExtra(ProfileManager.EXTRA_PROFILE_ID, reqProfileId)
                            }
                            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                    )
                    finish()
                }
            }
            ACTION_OPEN_SETTINGS -> openAppearance()
            ACTION_TOGGLE_THEME -> {
                val isCurrentlyDark = when (prefs.themeMode) {
                    PrefsManager.ThemeMode.DARK -> true
                    PrefsManager.ThemeMode.LIGHT -> false
                    PrefsManager.ThemeMode.SYSTEM ->
                        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                            Configuration.UI_MODE_NIGHT_YES
                }
                prefs.toggleLightDarkTheme(isCurrentlyDark)
                if (!prefs.onboardingDone) {
                    openOnboarding()
                } else {
                    startActivity(
                        Intent(this, BrowserActivity::class.java).apply {
                            action = ACTION_TOGGLE_THEME
                            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                    )
                    finish()
                }
            }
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
        const val ACTION_TOGGLE_THEME = "com.evo.evorez.ACTION_TOGGLE_THEME"
    }
}
