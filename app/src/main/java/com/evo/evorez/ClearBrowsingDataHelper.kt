package com.evo.evorez

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewDatabase
import com.evo.evorez.profiles.ProfileManager
import com.evo.evorez.viewmodel.BrowserViewModel

object ClearBrowsingDataHelper {

    enum class HistoryTimeRange(val label: String, val durationMs: Long?) {
        LAST_HOUR("Last hour", 60L * 60L * 1000L),
        LAST_24_HOURS("Last 24 hours", 24L * 60L * 60L * 1000L),
        LAST_7_DAYS("Last 7 days", 7L * 24L * 60L * 60L * 1000L),
        LAST_4_WEEKS("Last 4 weeks", 28L * 24L * 60L * 60L * 1000L),
        ALL_TIME("All time", null)
    }

    data class ClearSelection(
        val history: Boolean = true,
        val cache: Boolean = true,
        val cookies: Boolean = false,
        val siteStorage: Boolean = false,
        val sitePermissions: Boolean = false,
        val autofillFormData: Boolean = true,
        val httpAuth: Boolean = false,
        val downloadList: Boolean = false,
        val historyTimeRange: HistoryTimeRange = HistoryTimeRange.ALL_TIME,
        val keepSignedInHosts: Set<String> = emptySet()
    ) {
        fun selectedCount(): Int {
            var count = 0
            if (history) count++
            if (cache) count++
            if (cookies) count++
            if (siteStorage) count++
            if (sitePermissions) count++
            if (autofillFormData) count++
            if (httpAuth) count++
            if (downloadList) count++
            return count
        }
    }

    @Suppress("DEPRECATION")
    fun executeClear(
        context: Context,
        webViews: List<WebView>,
        viewModel: BrowserViewModel?,
        prefs: PrefsManager,
        selection: ClearSelection,
        profileId: String = ProfileManager.getActiveProfileId(context),
        onComplete: (summaryLabels: List<String>) -> Unit
    ) {
        val cleanProfileId = ProfileManager.sanitizeProfileId(profileId)
        val cleared = mutableListOf<String>()

        if (selection.history) {
            val dur = selection.historyTimeRange.durationMs
            if (dur == null) {
                viewModel?.clearAllHistory()
                webViews.forEach { wv ->
                    try { wv.clearHistory() } catch (_: Exception) {}
                }
                cleared.add("browsing history")
            } else {
                val cutoff = System.currentTimeMillis() - dur
                viewModel?.clearHistorySince(cutoff)
                cleared.add("browsing history (${selection.historyTimeRange.label.lowercase()})")
            }
        }

        if (selection.cache) {
            webViews.forEach { wv ->
                try { wv.clearCache(true) } catch (_: Exception) {}
            }
            clearSafeAppCacheDir(context)
            cleared.add("cache")
        }

        if (selection.siteStorage) {
            try {
                ProfileManager.getWebStorage(cleanProfileId).deleteAllData()
                cleared.add("site storage")
            } catch (_: Exception) {}
        }

        if (selection.sitePermissions) {
            try {
                ProfileManager.getGeolocationPermissions(cleanProfileId).clearAll()
            } catch (_: Exception) {}
            prefs.clearAllSitePermissionOverrides(cleanProfileId)
            cleared.add("site permissions")
        }

        if (selection.autofillFormData) {
            webViews.forEach { wv ->
                try { wv.clearFormData() } catch (_: Exception) {}
            }
            try {
                WebViewDatabase.getInstance(context).clearFormData()
            } catch (_: Exception) {}
            cleared.add("autofill/form data")
        }

        if (selection.httpAuth) {
            try {
                WebViewDatabase.getInstance(context).clearHttpAuthUsernamePassword()
                cleared.add("saved HTTP auth")
            } catch (_: Exception) {}
        }

        if (selection.downloadList) {
            try {
                FastDownloadEngine.clearHistoryOnly(context, cleanProfileId)
                cleared.add("download list")
            } catch (_: Exception) {}
        }

        if (selection.cookies) {
            try {
                val cm = ProfileManager.getCookieManager(cleanProfileId)
                val preserved = if (selection.keepSignedInHosts.isNotEmpty()) {
                    snapshotCookiesForHosts(cm, selection.keepSignedInHosts)
                } else {
                    emptyList()
                }
                cm.removeAllCookies {
                    if (preserved.isNotEmpty()) {
                        restorePreservedCookies(cm, preserved)
                    }
                    try { cm.flush() } catch (_: Exception) {}
                    if (preserved.isNotEmpty()) {
                        cleared.add("cookies (kept ${selection.keepSignedInHosts.joinToString(", ")})")
                    } else {
                        cleared.add("cookies & logins")
                    }
                    onComplete(cleared)
                }
                return
            } catch (_: Exception) {}
        }

        onComplete(cleared)
    }

    private fun candidateCookieUrls(host: String): List<String> {
        val clean = host.lowercase().trim('.').removePrefix("www.")
        if (clean.isEmpty()) return emptyList()
        return linkedSetOf(
            "https://$clean/",
            "https://www.$clean/",
            "https://accounts.$clean/",
            "https://m.$clean/",
            "https://studio.$clean/"
        ).toList()
    }

    private fun snapshotCookiesForHosts(
        cm: CookieManager,
        hosts: Set<String>
    ): List<Pair<String, String>> {
        val saved = mutableListOf<Pair<String, String>>()
        for (host in hosts) {
            for (url in candidateCookieUrls(host)) {
                val raw = try { cm.getCookie(url) } catch (_: Exception) { null }
                if (!raw.isNullOrBlank()) {
                    saved.add(url to raw)
                }
            }
        }
        return saved
    }

    private fun restorePreservedCookies(
        cm: CookieManager,
        snapshots: List<Pair<String, String>>
    ) {
        for ((url, cookieHeader) in snapshots) {
            val pairs = cookieHeader.split(';')
            for (rawPair in pairs) {
                val pair = rawPair.trim()
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val name = pair.substring(0, eq).trim()
                val value = pair.substring(eq + 1).trim()
                if (name.isEmpty()) continue
                val attrs = if (name.startsWith("__Host-") || name.startsWith("__Secure-")) {
                    "$name=$value; Path=/; Secure"
                } else {
                    "$name=$value; Path=/; Secure"
                }
                try {
                    cm.setCookie(url, attrs)
                } catch (_: Exception) {}
            }
        }
    }

    /**
     * Best-effort per-site data clear:
     * - WebStorage.deleteOrigin(origin) for https/http + page origin
     * - GeolocationPermissions.clear(origin) + PrefsManager per-site shield/app-mode resets
     * - CookieManager expiration for candidate host/subdomain URLs + flush()
     * Note: WebView HTTP cache has no per-origin API (clearCache(true) is global), so cache is preserved.
     */
    fun clearSiteData(
        prefs: PrefsManager,
        host: String,
        pageUrl: String? = null,
        profileId: String = ProfileManager.DEFAULT_PROFILE_ID
    ) {
        val cleanHost = host.trim().lowercase().trimEnd('.')
        if (cleanHost.isEmpty()) return
        val cleanProfileId = ProfileManager.sanitizeProfileId(profileId)

        val origins = linkedSetOf(
            "https://$cleanHost",
            "http://$cleanHost"
        )
        if (!pageUrl.isNullOrBlank()) {
            try {
                val uri = android.net.Uri.parse(pageUrl)
                val scheme = uri.scheme?.lowercase()
                val h = uri.host?.lowercase()
                if ((scheme == "https" || scheme == "http") && !h.isNullOrBlank()) {
                    val portPart = if (uri.port != -1) ":${uri.port}" else ""
                    origins.add("$scheme://$h$portPart")
                }
            } catch (_: Exception) {}
        }

        val storage = ProfileManager.getWebStorage(cleanProfileId)
        val geo = ProfileManager.getGeolocationPermissions(cleanProfileId)
        origins.forEach { origin ->
            try { storage.deleteOrigin(origin) } catch (_: Exception) {}
            try { geo.clear(origin) } catch (_: Exception) {}
        }

        prefs.setSiteShieldsEnabled(cleanHost, true)
        prefs.setAutoFullscreenSiteExcluded(cleanHost, false)

        val cm = ProfileManager.getCookieManager(cleanProfileId)
        val bare = cleanHost.removePrefix("www.").removePrefix("m.")
        val urls = linkedSetOf<String>()
        if (!pageUrl.isNullOrBlank() && (pageUrl.startsWith("https://") || pageUrl.startsWith("http://"))) {
            urls.add(pageUrl)
        }
        urls.add("https://$cleanHost/")
        urls.add("http://$cleanHost/")
        if (bare != cleanHost && bare.contains('.')) {
            urls.add("https://$bare/")
            urls.add("http://$bare/")
        }
        urls.add("https://www.$bare/")
        urls.add("http://www.$bare/")
        val parts = bare.split('.')
        val parentDomain = if (parts.size >= 3) parts.drop(1).joinToString(".") else null
        if (parentDomain != null && parentDomain.contains('.')) {
            urls.add("https://$parentDomain/")
            urls.add("http://$parentDomain/")
        }

        val expirySuffix = "Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0; Path=/"
        for (url in urls) {
            val raw = try { cm.getCookie(url) } catch (_: Exception) { null }
            if (raw.isNullOrBlank()) continue
            val isHttps = url.startsWith("https://")
            for (rawPair in raw.split(';')) {
                val pair = rawPair.trim()
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val name = pair.substring(0, eq).trim()
                if (name.isEmpty()) continue
                val sec = if (isHttps || name.startsWith("__Host-") || name.startsWith("__Secure-")) "; Secure" else ""
                try { cm.setCookie(url, "$name=; $expirySuffix$sec") } catch (_: Exception) {}
                if (!name.startsWith("__Host-")) {
                    try { cm.setCookie(url, "$name=; $expirySuffix; Domain=$cleanHost$sec") } catch (_: Exception) {}
                    try { cm.setCookie(url, "$name=; $expirySuffix; Domain=.$cleanHost$sec") } catch (_: Exception) {}
                    if (bare != cleanHost) {
                        try { cm.setCookie(url, "$name=; $expirySuffix; Domain=$bare$sec") } catch (_: Exception) {}
                        try { cm.setCookie(url, "$name=; $expirySuffix; Domain=.$bare$sec") } catch (_: Exception) {}
                    }
                    if (parentDomain != null) {
                        try { cm.setCookie(url, "$name=; $expirySuffix; Domain=.$parentDomain$sec") } catch (_: Exception) {}
                    }
                }
            }
        }
        try { cm.flush() } catch (_: Exception) {}
    }

    fun executeClearOnExit(
        context: Context,
        webViews: List<WebView>,
        prefs: PrefsManager,
        profileId: String = ProfileManager.getActiveProfileId(context)
    ) {
        if (!prefs.hasAnyClearOnExitEnabled()) return
        val appCtx = context.applicationContext
        val cleanProfileId = ProfileManager.sanitizeProfileId(profileId)
        val keepHosts = if (prefs.keepSignedInEnabled) prefs.keepSignedInHosts else emptySet()
        val sel = ClearSelection(
            history = prefs.clearOnExitHistory,
            cache = prefs.clearOnExitCache,
            cookies = prefs.clearOnExitCookies || prefs.cookiePolicy == PrefsManager.CookiePolicy.CLEAR_ON_EXIT,
            siteStorage = prefs.clearOnExitSiteStorage,
            sitePermissions = prefs.clearOnExitPermissions,
            autofillFormData = prefs.clearOnExitAutofill,
            httpAuth = prefs.clearOnExitHttpAuth,
            downloadList = prefs.clearOnExitDownloadList,
            historyTimeRange = HistoryTimeRange.ALL_TIME,
            keepSignedInHosts = keepHosts
        )

        if (sel.history) {
            webViews.forEach { wv ->
                try { wv.clearHistory() } catch (_: Exception) {}
            }
            Thread {
                try {
                    kotlinx.coroutines.runBlocking {
                        com.evo.evorez.data.db.BrowserDatabase
                            .getInstance(appCtx, cleanProfileId)
                            .browserDao()
                            .clearAllHistory()
                    }
                } catch (_: Exception) {}
            }.start()
        }

        executeClear(
            context = appCtx,
            webViews = webViews,
            viewModel = null,
            prefs = prefs,
            selection = sel.copy(history = false),
            profileId = cleanProfileId,
            onComplete = {}
        )
    }

    /**
     * Deletes only safe transient files in cacheDir while preserving:
     * - fast_downloads/ (active FastDownloadEngine .part/.meta files)
     * - WebView / org.chromium directories (managed safely by WebView.clearCache(true))
     * - filesDir (never touched: wallpapers, avatars, favicons, bookmarks, tabs, settings)
     */
    private fun clearSafeAppCacheDir(context: Context) {
        val dir = context.applicationContext.cacheDir ?: return
        val protectedNames = setOf("fast_downloads", "WebView", "org.chromium.android_webview")
        dir.listFiles()?.forEach { child ->
            if (child.name in protectedNames || child.name.startsWith("org.chromium")) {
                return@forEach
            }
            runCatching { child.deleteRecursively() }
        }
    }
}
