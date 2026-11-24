package com.evo.evorez

import android.content.Context
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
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
        val historyTimeRange: HistoryTimeRange = HistoryTimeRange.ALL_TIME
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
        onComplete: (summaryLabels: List<String>) -> Unit
    ) {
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
            cleared.add("cache")
        }

        if (selection.siteStorage) {
            try {
                WebStorage.getInstance().deleteAllData()
                cleared.add("site storage")
            } catch (_: Exception) {}
        }

        if (selection.sitePermissions) {
            try {
                GeolocationPermissions.getInstance().clearAll()
            } catch (_: Exception) {}
            prefs.clearAllSitePermissionOverrides()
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
                FastDownloadEngine.clearHistoryOnly(context)
                cleared.add("download list")
            } catch (_: Exception) {}
        }

        if (selection.cookies) {
            try {
                val cm = CookieManager.getInstance()
                cm.removeAllCookies {
                    try { cm.flush() } catch (_: Exception) {}
                    cleared.add("cookies & logins")
                    onComplete(cleared)
                }
                return
            } catch (_: Exception) {}
        }

        onComplete(cleared)
    }
}
