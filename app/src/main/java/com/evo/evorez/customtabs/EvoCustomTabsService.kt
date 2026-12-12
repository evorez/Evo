package com.evo.evorez.customtabs

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.CustomTabsSessionToken
import com.evo.evorez.AdBlockEngine
import java.util.concurrent.ConcurrentHashMap

/**
 * Custom Tabs service provider allowing external apps (WhatsApp, Telegram, Gmail, etc.)
 * to recognize Evo as a Custom Tabs-capable browser just like Chrome and Brave.
 */
class EvoCustomTabsService : CustomTabsService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessions = ConcurrentHashMap.newKeySet<CustomTabsSessionToken>()

    override fun warmup(flags: Long): Boolean {
        mainHandler.post {
            runCatching { AdBlockEngine.init(applicationContext) }
            runCatching { CookieManager.getInstance() }
            runCatching { WebSettings.getDefaultUserAgent(applicationContext) }
        }
        return true
    }

    override fun newSession(sessionToken: CustomTabsSessionToken): Boolean {
        sessions.add(sessionToken)
        return true
    }

    override fun mayLaunchUrl(
        sessionToken: CustomTabsSessionToken,
        url: Uri?,
        extras: Bundle?,
        otherLikelyBundles: MutableList<Bundle>?
    ): Boolean {
        val scheme = url?.scheme?.lowercase()
        return scheme == null || scheme == "http" || scheme == "https"
    }

    override fun extraCommand(commandName: String, args: Bundle?): Bundle? = null

    override fun updateVisuals(sessionToken: CustomTabsSessionToken, bundle: Bundle?): Boolean = false

    override fun requestPostMessageChannel(
        sessionToken: CustomTabsSessionToken,
        postMessageOrigin: Uri
    ): Boolean = false

    override fun postMessage(
        sessionToken: CustomTabsSessionToken,
        message: String,
        extras: Bundle?
    ): Int = RESULT_FAILURE_DISALLOWED

    override fun validateRelationship(
        sessionToken: CustomTabsSessionToken,
        relation: Int,
        origin: Uri,
        extras: Bundle?
    ): Boolean = false

    override fun receiveFile(
        sessionToken: CustomTabsSessionToken,
        uri: Uri,
        purpose: Int,
        extras: Bundle?
    ): Boolean = false

    override fun cleanUpSession(sessionToken: CustomTabsSessionToken): Boolean {
        sessions.remove(sessionToken)
        return super.cleanUpSession(sessionToken)
    }
}
