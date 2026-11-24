package com.arenalauncher.app

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate

class PrefsManager(context: Context) {

    enum class LaunchMode {
        CUSTOM_TAB,
        WEBVIEW
    }

    enum class HomeScreenMode {
        BROWSER,
        ARENA
    }

    enum class StartPage(val defaultUrl: String) {
        CHAT("https://arena.ai"),
        LEADERBOARD("https://arena.ai/leaderboard"),
        CUSTOM("https://arena.ai")
    }

    enum class ThemeMode {
        SYSTEM,
        DARK,
        LIGHT
    }

    enum class AccentTheme {
        BLACK_RED,
        BLACK_GREEN,
        BLACK_PURPLE,
        BLACK_BLUE,
        BLACK_WHITE
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences("arena_launcher_prefs", Context.MODE_PRIVATE)

    var setupCompleted: Boolean
        get() = prefs.getBoolean(KEY_SETUP_COMPLETED, false)
        set(value) = prefs.edit().putBoolean(KEY_SETUP_COMPLETED, value).apply()

    var launchMode: LaunchMode
        get() {
            val raw = prefs.getString(KEY_LAUNCH_MODE, LaunchMode.WEBVIEW.name)
            return LaunchMode.entries.firstOrNull { it.name == raw } ?: LaunchMode.WEBVIEW
        }
        set(value) = prefs.edit().putString(KEY_LAUNCH_MODE, value.name).apply()

    var homeScreenMode: HomeScreenMode
        get() {
            val raw = prefs.getString(KEY_HOME_SCREEN_MODE, HomeScreenMode.BROWSER.name)
            return HomeScreenMode.entries.firstOrNull { it.name == raw } ?: HomeScreenMode.BROWSER
        }
        set(value) = prefs.edit().putString(KEY_HOME_SCREEN_MODE, value.name).apply()

    var startPage: StartPage
        get() {
            val raw = prefs.getString(KEY_START_PAGE, StartPage.CHAT.name)
            return StartPage.entries.firstOrNull { it.name == raw } ?: StartPage.CHAT
        }
        set(value) = prefs.edit().putString(KEY_START_PAGE, value.name).apply()

    var customUrl: String
        get() = prefs.getString(KEY_CUSTOM_URL, "https://arena.ai") ?: "https://arena.ai"
        set(value) = prefs.edit().putString(KEY_CUSTOM_URL, value).apply()

    var autoLaunch: Boolean
        get() = prefs.getBoolean(KEY_AUTO_LAUNCH, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_LAUNCH, value).apply()

    var immersiveMode: Boolean
        get() = prefs.getBoolean(KEY_IMMERSIVE_MODE, true)
        set(value) = prefs.edit().putBoolean(KEY_IMMERSIVE_MODE, value).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()

    var glossyBlurEnabled: Boolean
        get() = prefs.getBoolean(KEY_GLOSSY_BLUR, true)
        set(value) = prefs.edit().putBoolean(KEY_GLOSSY_BLUR, value).apply()

    var themeMode: ThemeMode
        get() {
            val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.name)
            return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.DARK
        }
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.name).apply()

    var accentTheme: AccentTheme
        get() {
            val raw = prefs.getString(KEY_ACCENT_THEME, AccentTheme.BLACK_RED.name)
            return AccentTheme.entries.firstOrNull { it.name == raw } ?: AccentTheme.BLACK_RED
        }
        set(value) = prefs.edit().putString(KEY_ACCENT_THEME, value.name).apply()

    // AdBlock & Via-style Browser Preferences
    var adBlockEnabled: Boolean
        get() = prefs.getBoolean(KEY_ADBLOCK_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_ADBLOCK_ENABLED, value).apply()

    var adBlockCosmeticEnabled: Boolean
        get() = prefs.getBoolean(KEY_ADBLOCK_COSMETIC, true)
        set(value) = prefs.edit().putBoolean(KEY_ADBLOCK_COSMETIC, value).apply()

    var adBlockPopupEnabled: Boolean
        get() = prefs.getBoolean(KEY_ADBLOCK_POPUPS, true)
        set(value) = prefs.edit().putBoolean(KEY_ADBLOCK_POPUPS, value).apply()

    var adBlockTrackerStripEnabled: Boolean
        get() = prefs.getBoolean(KEY_ADBLOCK_TRACKERS, true)
        set(value) = prefs.edit().putBoolean(KEY_ADBLOCK_TRACKERS, value).apply()

    var adBlockBlockThirdPartyCookies: Boolean
        get() = prefs.getBoolean(KEY_ADBLOCK_3P_COOKIES, false)
        set(value) = prefs.edit().putBoolean(KEY_ADBLOCK_3P_COOKIES, value).apply()

    var browserDesktopMode: Boolean
        get() = prefs.getBoolean(KEY_BROWSER_DESKTOP, false)
        set(value) = prefs.edit().putBoolean(KEY_BROWSER_DESKTOP, value).apply()

    var customAdBlockRules: String
        get() = prefs.getString(KEY_ADBLOCK_CUSTOM_RULES, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ADBLOCK_CUSTOM_RULES, value).apply()

    var totalBlockedLifetime: Long
        get() = prefs.getLong(KEY_TOTAL_BLOCKED_LIFETIME, 0L)
        set(value) = prefs.edit().putLong(KEY_TOTAL_BLOCKED_LIFETIME, value).apply()

    fun incrementTotalBlockedLifetime(): Long {
        val next = totalBlockedLifetime + 1L
        totalBlockedLifetime = next
        return next
    }

    var customShortcutsJson: String
        get() = prefs.getString(KEY_CUSTOM_SHORTCUTS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CUSTOM_SHORTCUTS, value).apply()

    var browserDownloadsJson: String
        get() = prefs.getString(KEY_BROWSER_DOWNLOADS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_BROWSER_DOWNLOADS, value).apply()

    fun resolveStartUrl(): String {
        return when (startPage) {
            StartPage.CHAT -> StartPage.CHAT.defaultUrl
            StartPage.LEADERBOARD -> StartPage.LEADERBOARD.defaultUrl
            StartPage.CUSTOM -> customUrl.ifBlank { StartPage.CHAT.defaultUrl }
        }
    }

    fun applyTheme() {
        val mode = when (themeMode) {
            ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
            ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    companion object {
        private const val KEY_SETUP_COMPLETED = "setup_completed"
        private const val KEY_LAUNCH_MODE = "launch_mode_v2"
        private const val KEY_HOME_SCREEN_MODE = "home_screen_mode"
        private const val KEY_START_PAGE = "start_page"
        private const val KEY_CUSTOM_URL = "custom_url"
        private const val KEY_AUTO_LAUNCH = "auto_launch"
        private const val KEY_IMMERSIVE_MODE = "immersive_mode"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_GLOSSY_BLUR = "glossy_blur_enabled"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_ACCENT_THEME = "accent_theme"
        private const val KEY_ADBLOCK_ENABLED = "adblock_enabled"
        private const val KEY_ADBLOCK_COSMETIC = "adblock_cosmetic"
        private const val KEY_ADBLOCK_POPUPS = "adblock_popups"
        private const val KEY_ADBLOCK_TRACKERS = "adblock_trackers"
        private const val KEY_ADBLOCK_3P_COOKIES = "adblock_3p_cookies_v2"
        private const val KEY_BROWSER_DESKTOP = "browser_desktop"
        private const val KEY_ADBLOCK_CUSTOM_RULES = "adblock_custom_rules"
        private const val KEY_TOTAL_BLOCKED_LIFETIME = "total_blocked_lifetime"
        private const val KEY_CUSTOM_SHORTCUTS = "custom_shortcuts_json"
        private const val KEY_BROWSER_DOWNLOADS = "browser_downloads_json"
    }
}
