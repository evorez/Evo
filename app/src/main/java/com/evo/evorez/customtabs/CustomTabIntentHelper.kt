package com.evo.evorez.customtabs

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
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

    /**
     * Detects AndroidX / support library Custom Tabs intents, including when
     * EXTRA_SESSION is present with a null IBinder value.
     */
    fun isCustomTabIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        if (runCatching { intent.hasExtra(CustomTabsIntent.EXTRA_SESSION) }.getOrDefault(false)) {
            return true
        }
        if (runCatching { intent.hasExtra(CustomTabsIntent.EXTRA_SESSION_ID) }.getOrDefault(false)) {
            return true
        }
        if (runCatching { intent.hasExtra(CustomTabsIntent.EXTRA_TOOLBAR_COLOR) }.getOrDefault(false)) {
            return true
        }
        return runCatching {
            val extras = intent.extras ?: return@runCatching false
            extras.keySet().any { key ->
                key.startsWith("android.support.customtabs.extra.") ||
                    key.startsWith("androidx.browser.customtabs.extra.")
            }
        }.getOrDefault(false)
    }

    fun shouldOpenInCustomTab(intent: Intent?, prefs: PrefsManager): Boolean {
        if (intent == null) return false
        val action = intent.action
        if (action != null && action != Intent.ACTION_VIEW) return false
        if (runCatching { intent.getBooleanExtra(EXTRA_FORCE_MAIN_BROWSER, false) }.getOrDefault(false)) {
            return false
        }
        val dataStr = runCatching { intent.dataString }.getOrNull()
        if (!isValidHttpUri(dataStr)) return false
        if (isCustomTabIntent(intent)) return true
        return prefs.openExternalLinksInCustomTab
    }

    fun buildCustomTabLaunchIntent(context: Context, sourceIntent: Intent): Intent {
        val safeExtras = Bundle()
        runCatching {
            if (sourceIntent.hasExtra(CustomTabsIntent.EXTRA_TOOLBAR_COLOR)) {
                val color = sourceIntent.getIntExtra(CustomTabsIntent.EXTRA_TOOLBAR_COLOR, Color.TRANSPARENT)
                safeExtras.putInt(CustomTabsIntent.EXTRA_TOOLBAR_COLOR, color)
            }
            if (sourceIntent.hasExtra(CustomTabsIntent.EXTRA_SHARE_STATE)) {
                val shareState = sourceIntent.getIntExtra(
                    CustomTabsIntent.EXTRA_SHARE_STATE,
                    CustomTabsIntent.SHARE_STATE_DEFAULT
                )
                safeExtras.putInt(CustomTabsIntent.EXTRA_SHARE_STATE, shareState)
            }
            if (sourceIntent.hasExtra(CustomTabsIntent.EXTRA_TITLE_VISIBILITY_STATE)) {
                val titleState = sourceIntent.getIntExtra(
                    CustomTabsIntent.EXTRA_TITLE_VISIBILITY_STATE,
                    CustomTabsIntent.SHOW_PAGE_TITLE
                )
                safeExtras.putInt(CustomTabsIntent.EXTRA_TITLE_VISIBILITY_STATE, titleState)
            }
            if (sourceIntent.hasExtra(CustomTabsIntent.EXTRA_ENABLE_URLBAR_HIDING)) {
                safeExtras.putBoolean(
                    CustomTabsIntent.EXTRA_ENABLE_URLBAR_HIDING,
                    sourceIntent.getBooleanExtra(CustomTabsIntent.EXTRA_ENABLE_URLBAR_HIDING, true)
                )
            }
            if (sourceIntent.hasExtra(CustomTabsIntent.EXTRA_COLOR_SCHEME)) {
                safeExtras.putInt(
                    CustomTabsIntent.EXTRA_COLOR_SCHEME,
                    sourceIntent.getIntExtra(
                        CustomTabsIntent.EXTRA_COLOR_SCHEME,
                        CustomTabsIntent.COLOR_SCHEME_SYSTEM
                    )
                )
            }
            if (sourceIntent.hasExtra(CustomTabsIntent.EXTRA_SESSION)) {
                val binder = sourceIntent.extras?.getBinder(CustomTabsIntent.EXTRA_SESSION)
                safeExtras.putBinder(CustomTabsIntent.EXTRA_SESSION, binder)
            }
        }
        return Intent(context, CustomTabActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = sourceIntent.data
            if (!safeExtras.isEmpty) {
                putExtras(safeExtras)
            }
        }
    }
}
