package com.arenalauncher.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat

object ArenaLauncherHelper {

    fun launch(
        context: Context,
        prefs: PrefsManager,
        urlOverride: String? = null,
        forceCustomTab: Boolean = false
    ) {
        val targetUrl = urlOverride ?: prefs.resolveStartUrl()
        val useCustomTab = forceCustomTab || prefs.launchMode == PrefsManager.LaunchMode.CUSTOM_TAB

        if (useCustomTab) {
            val launched = openCustomTab(context, prefs, targetUrl)
            if (!launched) {
                Toast.makeText(
                    context,
                    context.getString(R.string.no_browser_fallback),
                    Toast.LENGTH_SHORT
                ).show()
                openWebView(context, targetUrl)
            }
        } else {
            openWebView(context, targetUrl)
        }
    }

    fun openCustomTab(context: Context, prefs: PrefsManager, url: String): Boolean {
        val toolbarColor = when (prefs.themeMode) {
            PrefsManager.ThemeMode.LIGHT -> ContextCompat.getColor(context, R.color.surface_bg_light)
            else -> ContextCompat.getColor(context, R.color.surface_bg_dark)
        }

        val colorParams = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(toolbarColor)
            .setNavigationBarColor(toolbarColor)
            .build()

        val colorScheme = when (prefs.themeMode) {
            PrefsManager.ThemeMode.SYSTEM -> CustomTabsIntent.COLOR_SCHEME_SYSTEM
            PrefsManager.ThemeMode.DARK -> CustomTabsIntent.COLOR_SCHEME_DARK
            PrefsManager.ThemeMode.LIGHT -> CustomTabsIntent.COLOR_SCHEME_LIGHT
        }

        val customTabsIntent = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(colorParams)
            .setColorScheme(colorScheme)
            .setShowTitle(true)
            .setUrlBarHidingEnabled(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
            .build()

        return try {
            customTabsIntent.launchUrl(context, Uri.parse(url))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    fun openWebView(context: Context, url: String) {
        val intent = Intent(context, ArenaWebViewActivity::class.java).apply {
            putExtra(ArenaWebViewActivity.EXTRA_URL, url)
        }
        context.startActivity(intent)
    }
}
