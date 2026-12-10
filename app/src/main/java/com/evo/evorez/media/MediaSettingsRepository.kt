package com.evo.evorez.media

import android.content.Context
import com.evo.evorez.PrefsManager
import java.util.Locale

/**
 * Typed settings and per-site media permission repository for PiP 2.0 & background playback.
 * Uses a minimal [Store] abstraction so persistence and site-override logic are unit-testable
 * on the JVM as well as backed by EVO's SharedPreferences & active profile storage on Android.
 */
class MediaSettingsRepository(
    private val globalStore: Store,
    private val profileStoreProvider: () -> Store
) {

    enum class PipActivationMode {
        FULLSCREEN_ONLY,
        ANY_ELIGIBLE_VIDEO,
        MANUAL_ONLY
    }

    enum class PipDismissBehavior {
        STOP_PLAYBACK,
        CONTINUE_BACKGROUND_AUDIO
    }

    enum class SiteMediaPolicy {
        INHERIT,
        ALLOW,
        BLOCK
    }

    interface Store {
        fun getBoolean(key: String, defaultValue: Boolean): Boolean
        fun putBoolean(key: String, value: Boolean)
        fun getInt(key: String, defaultValue: Int): Int
        fun putInt(key: String, value: Int)
        fun getString(key: String, defaultValue: String?): String?
        fun putString(key: String, value: String?)
        fun getStringSet(key: String): Set<String>
        fun putStringSet(key: String, values: Set<String>)
        fun remove(keys: Collection<String>)
    }

    // --- Picture-in-Picture (Recommended defaults: ON, Auto ON, Manual btn ON, Fullscreen only, 10s, Stop) ---

    var pipEnabled: Boolean
        get() = globalStore.getBoolean(KEY_PIP_ENABLED, true)
        set(value) = globalStore.putBoolean(KEY_PIP_ENABLED, value)

    var automaticPipEnabled: Boolean
        get() = globalStore.getBoolean(KEY_AUTO_PIP_ENABLED, true)
        set(value) = globalStore.putBoolean(KEY_AUTO_PIP_ENABLED, value)

    var manualPipButtonEnabled: Boolean
        get() = globalStore.getBoolean(KEY_MANUAL_PIP_BUTTON_ENABLED, true)
        set(value) = globalStore.putBoolean(KEY_MANUAL_PIP_BUTTON_ENABLED, value)

    var pipActivationMode: PipActivationMode
        get() {
            val raw = globalStore.getString(KEY_PIP_ACTIVATION_MODE, PipActivationMode.FULLSCREEN_ONLY.name)
            val parsed = PipActivationMode.entries.firstOrNull { it.name == raw } ?: PipActivationMode.FULLSCREEN_ONLY
            // Inline webpage PiP cannot reliably isolate the video element across complex sites in WebView;
            // coerce legacy ANY_ELIGIBLE_VIDEO values to FULLSCREEN_ONLY so PiP always shows video only.
            return if (parsed == PipActivationMode.ANY_ELIGIBLE_VIDEO) {
                PipActivationMode.FULLSCREEN_ONLY
            } else {
                parsed
            }
        }
        set(value) {
            val safe = if (value == PipActivationMode.ANY_ELIGIBLE_VIDEO) {
                PipActivationMode.FULLSCREEN_ONLY
            } else {
                value
            }
            globalStore.putString(KEY_PIP_ACTIVATION_MODE, safe.name)
        }

    var seekIntervalSeconds: Int
        get() {
            val raw = globalStore.getInt(KEY_SEEK_INTERVAL_SECONDS, 10)
            return if (raw in ALLOWED_SEEK_INTERVALS) raw else 10
        }
        set(value) {
            val clamped = ALLOWED_SEEK_INTERVALS.minByOrNull { kotlin.math.abs(it - value) } ?: 10
            globalStore.putInt(KEY_SEEK_INTERVAL_SECONDS, clamped)
        }

    var pipDismissBehavior: PipDismissBehavior
        get() {
            val raw = globalStore.getString(KEY_PIP_DISMISS_BEHAVIOR, PipDismissBehavior.STOP_PLAYBACK.name)
            return PipDismissBehavior.entries.firstOrNull { it.name == raw } ?: PipDismissBehavior.STOP_PLAYBACK
        }
        set(value) = globalStore.putString(KEY_PIP_DISMISS_BEHAVIOR, value.name)

    // --- Background playback (Recommended defaults: BG OFF, Screen-lock OFF, Notifs ON, Headphones ON, Resume OFF) ---

    var backgroundPlaybackEnabled: Boolean
        get() = globalStore.getBoolean(KEY_BG_PLAYBACK_ENABLED, false)
        set(value) = globalStore.putBoolean(KEY_BG_PLAYBACK_ENABLED, value)

    var continueOnScreenLock: Boolean
        get() = globalStore.getBoolean(KEY_CONTINUE_ON_SCREEN_LOCK, false)
        set(value) = globalStore.putBoolean(KEY_CONTINUE_ON_SCREEN_LOCK, value)

    var mediaNotificationsEnabled: Boolean
        get() = globalStore.getBoolean(KEY_MEDIA_NOTIFICATIONS_ENABLED, true)
        set(value) = globalStore.putBoolean(KEY_MEDIA_NOTIFICATIONS_ENABLED, value)

    var pauseOnHeadphonesDisconnect: Boolean
        get() = globalStore.getBoolean(KEY_PAUSE_ON_HEADPHONES_DISCONNECT, true)
        set(value) = globalStore.putBoolean(KEY_PAUSE_ON_HEADPHONES_DISCONNECT, value)

    var resumeAfterAudioInterruption: Boolean
        get() = globalStore.getBoolean(KEY_RESUME_AFTER_AUDIO_INTERRUPTION, false)
        set(value) = globalStore.putBoolean(KEY_RESUME_AFTER_AUDIO_INTERRUPTION, value)

    // --- Advanced (Recommended default: Diagnostics OFF) ---

    var diagnosticsEnabled: Boolean
        get() = globalStore.getBoolean(KEY_DIAGNOSTICS_ENABLED, false)
        set(value) = globalStore.putBoolean(KEY_DIAGNOSTICS_ENABLED, value)

    // --- Effective runtime helpers (enforcing dependent settings contracts) ---

    fun isAutomaticPipEffective(): Boolean {
        return pipEnabled &&
            automaticPipEnabled &&
            pipActivationMode != PipActivationMode.MANUAL_ONLY
    }

    fun isManualPipButtonEffective(): Boolean {
        return pipEnabled && manualPipButtonEnabled
    }

    fun isContinueOnScreenLockEffective(): Boolean {
        return backgroundPlaybackEnabled && continueOnScreenLock
    }

    fun isContinueBgAudioOnPipDismissEffective(host: String?): Boolean {
        return pipDismissBehavior == PipDismissBehavior.CONTINUE_BACKGROUND_AUDIO &&
            isBackgroundPlaybackAllowedForHost(host)
    }

    // --- Per-site permissions (profile-scoped) ---

    fun getSitePipPolicy(host: String?): SiteMediaPolicy {
        val norm = normalizeHost(host) ?: return SiteMediaPolicy.INHERIT
        val store = profileStoreProvider()
        if (norm in store.getStringSet(KEY_SITE_PIP_BLOCKED_HOSTS)) return SiteMediaPolicy.BLOCK
        if (norm in store.getStringSet(KEY_SITE_PIP_ALLOWED_HOSTS)) return SiteMediaPolicy.ALLOW
        return SiteMediaPolicy.INHERIT
    }

    fun setSitePipPolicy(host: String?, policy: SiteMediaPolicy) {
        val norm = normalizeHost(host) ?: return
        val store = profileStoreProvider()
        val allowed = store.getStringSet(KEY_SITE_PIP_ALLOWED_HOSTS).toMutableSet()
        val blocked = store.getStringSet(KEY_SITE_PIP_BLOCKED_HOSTS).toMutableSet()
        allowed.remove(norm)
        blocked.remove(norm)
        when (policy) {
            SiteMediaPolicy.ALLOW -> allowed.add(norm)
            SiteMediaPolicy.BLOCK -> blocked.add(norm)
            SiteMediaPolicy.INHERIT -> Unit
        }
        store.putStringSet(KEY_SITE_PIP_ALLOWED_HOSTS, allowed)
        store.putStringSet(KEY_SITE_PIP_BLOCKED_HOSTS, blocked)
    }

    fun getSiteBackgroundPolicy(host: String?): SiteMediaPolicy {
        val norm = normalizeHost(host) ?: return SiteMediaPolicy.INHERIT
        val store = profileStoreProvider()
        if (norm in store.getStringSet(KEY_SITE_BG_BLOCKED_HOSTS)) return SiteMediaPolicy.BLOCK
        if (norm in store.getStringSet(KEY_SITE_BG_ALLOWED_HOSTS)) return SiteMediaPolicy.ALLOW
        return SiteMediaPolicy.INHERIT
    }

    fun setSiteBackgroundPolicy(host: String?, policy: SiteMediaPolicy) {
        val norm = normalizeHost(host) ?: return
        val store = profileStoreProvider()
        val allowed = store.getStringSet(KEY_SITE_BG_ALLOWED_HOSTS).toMutableSet()
        val blocked = store.getStringSet(KEY_SITE_BG_BLOCKED_HOSTS).toMutableSet()
        allowed.remove(norm)
        blocked.remove(norm)
        when (policy) {
            SiteMediaPolicy.ALLOW -> allowed.add(norm)
            SiteMediaPolicy.BLOCK -> blocked.add(norm)
            SiteMediaPolicy.INHERIT -> Unit
        }
        store.putStringSet(KEY_SITE_BG_ALLOWED_HOSTS, allowed)
        store.putStringSet(KEY_SITE_BG_BLOCKED_HOSTS, blocked)
    }

    fun isPipAllowedForHost(host: String?): Boolean {
        return when (getSitePipPolicy(host)) {
            SiteMediaPolicy.ALLOW -> true
            SiteMediaPolicy.BLOCK -> false
            SiteMediaPolicy.INHERIT -> pipEnabled
        }
    }

    fun isBackgroundPlaybackAllowedForHost(host: String?): Boolean {
        return when (getSiteBackgroundPolicy(host)) {
            SiteMediaPolicy.ALLOW -> true
            SiteMediaPolicy.BLOCK -> false
            SiteMediaPolicy.INHERIT -> backgroundPlaybackEnabled
        }
    }

    fun getAllSitePipOverrides(): Map<String, SiteMediaPolicy> {
        val store = profileStoreProvider()
        val out = sortedMapOf<String, SiteMediaPolicy>()
        store.getStringSet(KEY_SITE_PIP_ALLOWED_HOSTS).forEach { out[it] = SiteMediaPolicy.ALLOW }
        store.getStringSet(KEY_SITE_PIP_BLOCKED_HOSTS).forEach { out[it] = SiteMediaPolicy.BLOCK }
        return out
    }

    fun getAllSiteBackgroundOverrides(): Map<String, SiteMediaPolicy> {
        val store = profileStoreProvider()
        val out = sortedMapOf<String, SiteMediaPolicy>()
        store.getStringSet(KEY_SITE_BG_ALLOWED_HOSTS).forEach { out[it] = SiteMediaPolicy.ALLOW }
        store.getStringSet(KEY_SITE_BG_BLOCKED_HOSTS).forEach { out[it] = SiteMediaPolicy.BLOCK }
        return out
    }

    fun resetWebsiteMediaPreferences() {
        profileStoreProvider().remove(
            listOf(
                KEY_SITE_PIP_ALLOWED_HOSTS,
                KEY_SITE_PIP_BLOCKED_HOSTS,
                KEY_SITE_BG_ALLOWED_HOSTS,
                KEY_SITE_BG_BLOCKED_HOSTS
            )
        )
    }

    fun resetAllMediaSettings() {
        globalStore.remove(
            listOf(
                KEY_PIP_ENABLED,
                KEY_AUTO_PIP_ENABLED,
                KEY_MANUAL_PIP_BUTTON_ENABLED,
                KEY_PIP_ACTIVATION_MODE,
                KEY_SEEK_INTERVAL_SECONDS,
                KEY_PIP_DISMISS_BEHAVIOR,
                KEY_BG_PLAYBACK_ENABLED,
                KEY_CONTINUE_ON_SCREEN_LOCK,
                KEY_MEDIA_NOTIFICATIONS_ENABLED,
                KEY_PAUSE_ON_HEADPHONES_DISCONNECT,
                KEY_RESUME_AFTER_AUDIO_INTERRUPTION,
                KEY_DIAGNOSTICS_ENABLED
            )
        )
        resetWebsiteMediaPreferences()
    }

    private class SharedPrefsStore(
        private val sp: android.content.SharedPreferences
    ) : Store {
        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            sp.getBoolean(key, defaultValue)

        override fun putBoolean(key: String, value: Boolean) {
            sp.edit().putBoolean(key, value).apply()
        }

        override fun getInt(key: String, defaultValue: Int): Int =
            sp.getInt(key, defaultValue)

        override fun putInt(key: String, value: Int) {
            sp.edit().putInt(key, value).apply()
        }

        override fun getString(key: String, defaultValue: String?): String? =
            sp.getString(key, defaultValue)

        override fun putString(key: String, value: String?) {
            sp.edit().putString(key, value).apply()
        }

        override fun getStringSet(key: String): Set<String> =
            sp.getStringSet(key, emptySet())?.toSet() ?: emptySet()

        override fun putStringSet(key: String, values: Set<String>) {
            sp.edit().putStringSet(key, values).apply()
        }

        override fun remove(keys: Collection<String>) {
            sp.edit().apply {
                keys.forEach { remove(it) }
            }.apply()
        }
    }

    companion object {
        val ALLOWED_SEEK_INTERVALS = intArrayOf(5, 10, 15, 30)

        const val KEY_PIP_ENABLED = "media_pip2_enabled"
        const val KEY_AUTO_PIP_ENABLED = "media_pip2_auto_enabled"
        const val KEY_MANUAL_PIP_BUTTON_ENABLED = "media_pip2_manual_btn_enabled"
        const val KEY_PIP_ACTIVATION_MODE = "media_pip2_activation_mode"
        const val KEY_SEEK_INTERVAL_SECONDS = "media_pip2_seek_interval_sec"
        const val KEY_PIP_DISMISS_BEHAVIOR = "media_pip2_dismiss_behavior"
        const val KEY_BG_PLAYBACK_ENABLED = "media_bg_playback_v2"
        const val KEY_CONTINUE_ON_SCREEN_LOCK = "media_bg_screen_lock_enabled"
        const val KEY_MEDIA_NOTIFICATIONS_ENABLED = "media_notifications_enabled"
        const val KEY_PAUSE_ON_HEADPHONES_DISCONNECT = "media_pause_headphones_disconnect"
        const val KEY_RESUME_AFTER_AUDIO_INTERRUPTION = "media_resume_after_interruption"
        const val KEY_DIAGNOSTICS_ENABLED = "media_diagnostics_enabled"

        const val KEY_SITE_PIP_ALLOWED_HOSTS = "media_site_pip_allowed_hosts"
        const val KEY_SITE_PIP_BLOCKED_HOSTS = "media_site_pip_blocked_hosts"
        const val KEY_SITE_BG_ALLOWED_HOSTS = "media_site_bg_allowed_hosts"
        const val KEY_SITE_BG_BLOCKED_HOSTS = "media_site_bg_blocked_hosts"

        fun fromContext(context: Context): MediaSettingsRepository {
            val prefsMgr = PrefsManager(context.applicationContext)
            return MediaSettingsRepository(
                globalStore = SharedPrefsStore(prefsMgr.globalSharedPrefs()),
                profileStoreProvider = {
                    SharedPrefsStore(prefsMgr.activeProfileSharedPrefs())
                }
            )
        }

        fun normalizeHost(rawHost: String?): String? {
            if (rawHost.isNullOrBlank()) return null
            val trimmed = rawHost.trim().lowercase(Locale.US)
                .removePrefix("http://")
                .removePrefix("https://")
                .substringBefore('/')
                .substringBefore(':')
                .trimEnd('.')
            if (trimmed.isBlank()) return null
            return trimmed.removePrefix("www.").ifBlank { trimmed }
        }
    }
}
