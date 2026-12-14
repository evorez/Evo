package com.evo.evorez.customtabs

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.evo.evorez.BrowserActivity
import com.evo.evorez.PrefsManager
import com.evo.evorez.R
import com.evo.evorez.ui.EvoToast

/**
 * Invisible trampoline activity that owns the ACTION_VIEW http/https intent-filter.
 *
 * - Custom Tabs intents (EXTRA_SESSION even when null, or any customtabs extra) are routed
 *   directly to [CustomTabActivity] inside the calling app's task without launching [BrowserActivity].
 * - Standard external ACTION_VIEW intents are routed to [BrowserActivity] in Evo's own task
 *   (FLAG_ACTIVITY_NEW_TASK) so they never run inside the calling app's task stack.
 */
class ExternalLinkDispatcherActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val incoming = intent
        val rawUri = runCatching { incoming?.dataString }.getOrNull()
        if (incoming == null || !CustomTabIntentHelper.isValidHttpUri(rawUri)) {
            EvoToast.show(this,R.string.unsupported_or_unsafe_link_scheme_blocked, Toast.LENGTH_SHORT)
            finish()
            return
        }

        val prefs = PrefsManager(this)
        if (CustomTabIntentHelper.shouldOpenInCustomTab(incoming, prefs)) {
            val customTabIntent = CustomTabIntentHelper.buildCustomTabLaunchIntent(this, incoming)
            try {
                startActivity(customTabIntent)
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            } catch (_: Throwable) {
                launchInMainBrowser(rawUri!!)
            }
        } else {
            launchInMainBrowser(rawUri!!)
        }
        finish()
    }

    private fun launchInMainBrowser(rawUri: String) {
        val browserIntent = Intent(this, BrowserActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(rawUri)
            putExtra(CustomTabIntentHelper.EXTRA_FORCE_MAIN_BROWSER, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(browserIntent) }
    }
}
