package com.evo.evorez.customtabs

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.evo.evorez.CustomTabActivity
import com.evo.evorez.PrefsManager
import java.util.Locale

object CustomTabIntentHelper {

    const val EXTRA_FORCE_MAIN_BROWSER = "com.evo.evorez.EXTRA_FORCE_MAIN_BROWSER"

    fun isValidHttpUri(raw: String?): Boolean {
        val candidate = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return try {
            val uri = Uri.parse(candidate)
            val scheme = uri.scheme?.lowercase(Locale.US)
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun isCustomTabIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        if (intent.hasExtra(CustomTabsIntent.EXTRA_SESSION)) return true
        val extras = intent.extras ?: return false
        for (key in extras.keySet()) {
            if (key.startsWith("android.support.customtabs.extra.") ||
                key.startsWith("androidx.browser.customtabs.extra.")
            ) {
                return true
            }
        }
        return false
    }

    fun shouldOpenInCustomTab(intent: Intent?, prefs: PrefsManager): Boolean {
        if (intent == null || intent.action != Intent.ACTION_VIEW) return false
        if (intent.getBooleanExtra(EXTRA_FORCE_MAIN_BROWSER, false)) return false
        if (!isValidHttpUri(intent.dataString)) return false
        if (isCustomTabIntent(intent)) return true
        return prefs.openExternalLinksInCustomTab
    }

    fun buildCustomTabLaunchIntent(context: Context, sourceIntent: Intent): Intent {
        return Intent(context, CustomTabActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = sourceIntent.data
            sourceIntent.extras?.let { putExtras(it) }
        }
    }
}
