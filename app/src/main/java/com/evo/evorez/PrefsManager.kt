package com.evo.evorez

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

class PrefsManager(context: Context) {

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

    enum class SearchEngine(val label: String, val searchUrl: String, val suggestUrl: String) {
        DUCKDUCKGO(
            "DuckDuckGo",
            "https://duckduckgo.com/?q=",
            "https://duckduckgo.com/ac/?type=list&q="
        ),
        BRAVE(
            "Brave Search",
            "https://search.brave.com/search?q=",
            ""
        ),
        STARTPAGE(
            "Startpage",
            "https://www.startpage.com/sp/search?query=",
            ""
        ),
        GOOGLE(
            "Google",
            "https://www.google.com/search?q=",
            "https://suggestqueries.google.com/complete/search?client=firefox&q="
        ),
        BING(
            "Bing",
            "https://www.bing.com/search?q=",
            "https://api.bing.com/osjson.aspx?query="
        )
    }

    enum class HomepageLayout {
        STANDARD,
        COMPACT,
        MINIMAL
    }

    enum class BrowserBarLayout {
        COMPACT,
        BOTTOM,
        TOP
    }

    enum class CookiePolicy {
        ALLOW_ALL,
        BLOCK_THIRD_PARTY,
        CLEAR_ON_EXIT
    }

    enum class GlassBarMode {
        OFF,
        FROSTED,
        BLUR
    }

    enum class BarPlacementMode {
        DOCKED,
        FLOATING_OVERLAY,
        AUTO
    }

    enum class BarEdgeGap {
        FLUSH,
        SMALL,
        DEFAULT
    }

    enum class ScrollToolbarMode {
        MINIMIZE,
        HIDE,
        OFF
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences("evo_prefs", Context.MODE_PRIVATE)

    var immersiveMode: Boolean
        get() = prefs.getBoolean(KEY_IMMERSIVE_MODE, true)
        set(value) = prefs.edit().putBoolean(KEY_IMMERSIVE_MODE, value).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()

    var glossyBlurEnabled: Boolean
        get() = prefs.getBoolean(KEY_GLOSSY_BLUR, true)
        set(value) = prefs.edit().putBoolean(KEY_GLOSSY_BLUR, value).apply()

    var glassBarMode: GlassBarMode
        get() {
            val raw = prefs.getString(KEY_GLASS_BAR_MODE, GlassBarMode.FROSTED.name)
            return GlassBarMode.entries.firstOrNull { it.name == raw } ?: GlassBarMode.FROSTED
        }
        set(value) = prefs.edit().putString(KEY_GLASS_BAR_MODE, value.name).apply()

    var barPlacementMode: BarPlacementMode
        get() {
            val raw = prefs.getString(KEY_BAR_PLACEMENT_MODE, BarPlacementMode.AUTO.name)
            return BarPlacementMode.entries.firstOrNull { it.name == raw } ?: BarPlacementMode.AUTO
        }
        set(value) = prefs.edit().putString(KEY_BAR_PLACEMENT_MODE, value.name).apply()

    var barEdgeGap: BarEdgeGap
        get() {
            val raw = prefs.getString(KEY_BAR_EDGE_GAP, BarEdgeGap.DEFAULT.name)
            return BarEdgeGap.entries.firstOrNull { it.name == raw } ?: BarEdgeGap.DEFAULT
        }
        set(value) = prefs.edit().putString(KEY_BAR_EDGE_GAP, value.name).apply()

    var scrollToolbarMode: ScrollToolbarMode
        get() {
            val raw = prefs.getString(KEY_SCROLL_TOOLBAR_MODE, ScrollToolbarMode.MINIMIZE.name)
            return ScrollToolbarMode.entries.firstOrNull { it.name == raw } ?: ScrollToolbarMode.MINIMIZE
        }
        set(value) = prefs.edit().putString(KEY_SCROLL_TOOLBAR_MODE, value.name).apply()

    var themeMode: ThemeMode
        get() {
            val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
            return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
        }
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.name).apply()

    var accentTheme: AccentTheme
        get() {
            val raw = prefs.getString(KEY_ACCENT_THEME, AccentTheme.BLACK_BLUE.name)
            return AccentTheme.entries.firstOrNull { it.name == raw } ?: AccentTheme.BLACK_BLUE
        }
        set(value) = prefs.edit().putString(KEY_ACCENT_THEME, value.name).apply()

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

    fun incrementTotalBlockedLifetimeBy(delta: Int): Long {
        if (delta <= 0) return totalBlockedLifetime
        val next = totalBlockedLifetime + delta.toLong()
        totalBlockedLifetime = next
        return next
    }

    fun incrementTotalBlockedLifetime(): Long {
        return incrementTotalBlockedLifetimeBy(1)
    }

    var customShortcutsJson: String
        get() = prefs.getString(KEY_CUSTOM_SHORTCUTS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CUSTOM_SHORTCUTS, value).apply()

    var browserDownloadsJson: String
        get() = prefs.getString(KEY_BROWSER_DOWNLOADS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_BROWSER_DOWNLOADS, value).apply()

    var searchEngine: SearchEngine
        get() {
            val raw = prefs.getString(KEY_SEARCH_ENGINE, null)
            return if (raw != null) {
                SearchEngine.entries.firstOrNull { it.name == raw } ?: SearchEngine.DUCKDUCKGO
            } else {
                SearchEngine.DUCKDUCKGO
            }
        }
        set(value) = prefs.edit().putString(KEY_SEARCH_ENGINE, value.name).apply()

    fun runStartupMigrations(context: Context) {
        val needSearchMigration = !prefs.getBoolean(KEY_SEARCH_ENGINE_MIGRATION_DONE, false)
        val needBarPlacementMigration = !prefs.getBoolean(KEY_BAR_PLACEMENT_MIGRATION_DONE, false)
        val needBarEdgeGapMigration = !prefs.getBoolean(KEY_BAR_EDGE_GAP_MIGRATION_DONE, false)
        val needClearOnExitMigration = !prefs.getBoolean(KEY_CLEAR_ON_EXIT_MIGRATION_DONE, false)
        if (!needSearchMigration && !needBarPlacementMigration && !needBarEdgeGapMigration && !needClearOnExitMigration) return

        val isExistingInstall = hasExistingInstallData(context)

        if (needSearchMigration) {
            val existingSearchEngine = prefs.getString(KEY_SEARCH_ENGINE, null)
            if (existingSearchEngine == null) {
                val migrated = if (isExistingInstall) {
                    SearchEngine.GOOGLE
                } else {
                    SearchEngine.DUCKDUCKGO
                }
                prefs.edit()
                    .putString(KEY_SEARCH_ENGINE, migrated.name)
                    .putBoolean(KEY_SEARCH_ENGINE_MIGRATION_DONE, true)
                    .apply()
            } else {
                prefs.edit()
                    .putBoolean(KEY_SEARCH_ENGINE_MIGRATION_DONE, true)
                    .apply()
            }
        }

        if (needBarPlacementMigration) {
            val existingPlacement = prefs.getString(KEY_BAR_PLACEMENT_MODE, null)
            if (existingPlacement == null) {
                val migrated = if (isExistingInstall) {
                    BarPlacementMode.FLOATING_OVERLAY
                } else {
                    BarPlacementMode.AUTO
                }
                prefs.edit()
                    .putString(KEY_BAR_PLACEMENT_MODE, migrated.name)
                    .putBoolean(KEY_BAR_PLACEMENT_MIGRATION_DONE, true)
                    .apply()
            } else {
                prefs.edit()
                    .putBoolean(KEY_BAR_PLACEMENT_MIGRATION_DONE, true)
                    .apply()
            }
        }

        if (needBarEdgeGapMigration) {
            val existingGap = prefs.getString(KEY_BAR_EDGE_GAP, null)
            if (existingGap == null) {
                val migrated = if (isExistingInstall) {
                    BarEdgeGap.DEFAULT
                } else {
                    BarEdgeGap.FLUSH
                }
                prefs.edit()
                    .putString(KEY_BAR_EDGE_GAP, migrated.name)
                    .putBoolean(KEY_BAR_EDGE_GAP_MIGRATION_DONE, true)
                    .apply()
            } else {
                prefs.edit()
                    .putBoolean(KEY_BAR_EDGE_GAP_MIGRATION_DONE, true)
                    .apply()
            }
        }

        if (needClearOnExitMigration) {
            val edit = prefs.edit().putBoolean(KEY_CLEAR_ON_EXIT_MIGRATION_DONE, true)
            if (isExistingInstall &&
                cookiePolicy == CookiePolicy.CLEAR_ON_EXIT &&
                !prefs.contains(KEY_CLEAR_EXIT_COOKIES)
            ) {
                edit.putBoolean(KEY_CLEAR_EXIT_COOKIES, true)
            }
            edit.apply()
        }
    }

    private fun hasExistingInstallData(context: Context): Boolean {
        val migrationKeys = setOf(
            KEY_SEARCH_ENGINE,
            KEY_SEARCH_ENGINE_MIGRATION_DONE,
            KEY_BAR_PLACEMENT_MODE,
            KEY_BAR_PLACEMENT_MIGRATION_DONE,
            KEY_BAR_EDGE_GAP,
            KEY_BAR_EDGE_GAP_MIGRATION_DONE,
            KEY_CLEAR_ON_EXIT_MIGRATION_DONE
        )
        val hasPriorPrefs = prefs.all.keys.any { it !in migrationKeys }
        if (hasPriorPrefs) return true
        if (context.getDatabasePath("evo_browser.db").exists()) return true
        if (File(context.filesDir, "adblock_dynamic_hosts.txt").exists()) return true
        return isPackageUpgraded(context)
    }

    @Suppress("DEPRECATION")
    private fun isPackageUpgraded(context: Context): Boolean {
        return try {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            pkgInfo.lastUpdateTime > pkgInfo.firstInstallTime
        } catch (_: Exception) {
            false
        }
    }

    var homepageLayout: HomepageLayout
        get() {
            val raw = prefs.getString(KEY_HOMEPAGE_LAYOUT, HomepageLayout.STANDARD.name)
            return HomepageLayout.entries.firstOrNull { it.name == raw } ?: HomepageLayout.STANDARD
        }
        set(value) = prefs.edit().putString(KEY_HOMEPAGE_LAYOUT, value.name).apply()

    var browserBarLayout: BrowserBarLayout
        get() {
            val raw = prefs.getString(KEY_BROWSER_BAR_LAYOUT, BrowserBarLayout.COMPACT.name)
            return BrowserBarLayout.entries.firstOrNull { it.name == raw } ?: BrowserBarLayout.COMPACT
        }
        set(value) = prefs.edit().putString(KEY_BROWSER_BAR_LAYOUT, value.name).apply()

    var cookiePolicy: CookiePolicy
        get() {
            val raw = prefs.getString(KEY_COOKIE_POLICY, CookiePolicy.ALLOW_ALL.name)
            return CookiePolicy.entries.firstOrNull { it.name == raw } ?: CookiePolicy.ALLOW_ALL
        }
        set(value) {
            prefs.edit().putString(KEY_COOKIE_POLICY, value.name).apply()
            adBlockBlockThirdPartyCookies = (value == CookiePolicy.BLOCK_THIRD_PARTY)
        }

    var httpsUpgradeEnabled: Boolean
        get() = prefs.getBoolean(KEY_HTTPS_UPGRADE, true)
        set(value) = prefs.edit().putBoolean(KEY_HTTPS_UPGRADE, value).apply()

    var httpsOnlyMode: Boolean
        get() = prefs.getBoolean(KEY_HTTPS_ONLY, false)
        set(value) = prefs.edit().putBoolean(KEY_HTTPS_ONLY, value).apply()

    var dataSaverEnabled: Boolean
        get() = prefs.getBoolean(KEY_DATA_SAVER, false)
        set(value) = prefs.edit().putBoolean(KEY_DATA_SAVER, value).apply()

    var swipeNavigationEnabled: Boolean
        get() = prefs.getBoolean(KEY_SWIPE_NAV, true)
        set(value) = prefs.edit().putBoolean(KEY_SWIPE_NAV, value).apply()

    var fontSizePercent: Int
        get() = prefs.getInt(KEY_FONT_SIZE_PERCENT, 100).coerceIn(80, 150)
        set(value) = prefs.edit().putInt(KEY_FONT_SIZE_PERCENT, value.coerceIn(80, 150)).apply()

    var homepageBgUri: String
        get() = prefs.getString(KEY_HOMEPAGE_BG_URI, "") ?: ""
        set(value) = prefs.edit().putString(KEY_HOMEPAGE_BG_URI, value).apply()

    var youtubeSearchMode: Boolean
        get() = prefs.getBoolean(KEY_YOUTUBE_SEARCH_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_YOUTUBE_SEARCH_MODE, value).apply()

    var showYoutubeSearchChip: Boolean
        get() = prefs.getBoolean(KEY_SHOW_YOUTUBE_CHIP, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SHOW_YOUTUBE_CHIP, value).apply()
            if (!value) youtubeSearchMode = false
        }

    var lastFilterUpdateAt: Long
        get() = prefs.getLong(KEY_LAST_FILTER_UPDATE, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_FILTER_UPDATE, value).apply()

    var wallpaperDimPercent: Int
        get() = prefs.getInt(KEY_WALLPAPER_DIM_PERCENT, 40).coerceIn(0, 85)
        set(value) = prefs.edit().putInt(KEY_WALLPAPER_DIM_PERCENT, value.coerceIn(0, 85)).apply()

    var wallpaperBlurRadius: Int
        get() = prefs.getInt(KEY_WALLPAPER_BLUR_RADIUS, 0).coerceIn(0, 24)
        set(value) = prefs.edit().putInt(KEY_WALLPAPER_BLUR_RADIUS, value.coerceIn(0, 24)).apply()

    fun saveWallpaperFromUri(context: Context, uri: Uri): Boolean {
        return try {
            val dm = context.resources.displayMetrics
            val targetMaxEdge = max(dm.widthPixels, dm.heightPixels).coerceIn(1080, 2560)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            } ?: return false
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

            var sampleSize = 1
            while ((bounds.outWidth / sampleSize) > targetMaxEdge * 2 ||
                (bounds.outHeight / sampleSize) > targetMaxEdge * 2
            ) {
                sampleSize *= 2
            }

            val orientation = try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    ExifInterface(input).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            var decoded = context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return false

            val maxDim = max(decoded.width, decoded.height)
            if (maxDim > targetMaxEdge) {
                val scale = targetMaxEdge.toFloat() / maxDim.toFloat()
                val scaledW = (decoded.width * scale).roundToInt().coerceAtLeast(1)
                val scaledH = (decoded.height * scale).roundToInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(decoded, scaledW, scaledH, true)
                if (scaled !== decoded) {
                    decoded.recycle()
                    decoded = scaled
                }
            }

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f)
                    matrix.preScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f)
                    matrix.preScale(-1f, 1f)
                }
            }
            if (!matrix.isIdentity) {
                val rotated = Bitmap.createBitmap(
                    decoded, 0, 0, decoded.width, decoded.height, matrix, true
                )
                if (rotated !== decoded) {
                    decoded.recycle()
                    decoded = rotated
                }
            }

            val outFile = File(context.filesDir, WALLPAPER_FILENAME)
            val tmpFile = File(context.filesDir, "$WALLPAPER_FILENAME.tmp")
            val format = if (decoded.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            val compressed = tmpFile.outputStream().use { out ->
                decoded.compress(format, 92, out)
            }
            decoded.recycle()
            if (!compressed || tmpFile.length() <= 0L) {
                tmpFile.delete()
                return false
            }
            if (outFile.exists()) outFile.delete()
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }
            homepageBgUri = outFile.absolutePath
            true
        } catch (_: OutOfMemoryError) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun loadWallpaperBitmap(context: Context, maxEdgePx: Int): Bitmap? {
        val bgPath = homepageBgUri
        if (bgPath.isBlank()) return null
        val target = maxEdgePx.coerceIn(720, 2560)
        return try {
            val file = File(bgPath)
            if (file.exists() && file.length() > 0L) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
                var sample = 1
                while ((bounds.outWidth / sample) > target * 2 ||
                    (bounds.outHeight / sample) > target * 2
                ) {
                    sample *= 2
                }
                BitmapFactory.decodeFile(
                    file.absolutePath,
                    BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                )
            } else {
                val uri = Uri.parse(bgPath)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                } ?: return null
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
                var sample = 1
                while ((bounds.outWidth / sample) > target * 2 ||
                    (bounds.outHeight / sample) > target * 2
                ) {
                    sample *= 2
                }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(
                        it,
                        null,
                        BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                    )
                }
            }
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun clearWallpaper(context: Context) {
        try {
            File(context.filesDir, WALLPAPER_FILENAME).delete()
        } catch (_: Exception) {
        }
        homepageBgUri = ""
    }

    fun isSiteShieldsEnabled(host: String?): Boolean {
        if (host.isNullOrBlank()) return adBlockEnabled
        val disabled = prefs.getStringSet(KEY_DISABLED_SHIELD_HOSTS, emptySet()) ?: emptySet()
        return adBlockEnabled && !disabled.contains(host.lowercase())
    }

    fun setSiteShieldsEnabled(host: String, enabled: Boolean) {
        val current = (prefs.getStringSet(KEY_DISABLED_SHIELD_HOSTS, emptySet()) ?: emptySet()).toMutableSet()
        val lower = host.lowercase(Locale.US)
        if (enabled) {
            current.remove(lower)
        } else {
            current.add(lower)
        }
        prefs.edit().putStringSet(KEY_DISABLED_SHIELD_HOSTS, current).apply()
    }

    fun clearAllSitePermissionOverrides() {
        prefs.edit()
            .remove(KEY_DISABLED_SHIELD_HOSTS)
            .remove(KEY_AUTO_FS_EXCLUDED_HOSTS)
            .apply()
    }

    var keepSignedInEnabled: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SIGNED_IN_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_SIGNED_IN_ENABLED, value).apply()

    var keepSignedInHosts: Set<String>
        get() {
            if (!prefs.getBoolean(KEY_KEEP_SIGNED_IN_HOSTS_INIT, false)) {
                return DEFAULT_KEEP_SIGNED_IN_HOSTS
            }
            val raw = prefs.getStringSet(KEY_KEEP_SIGNED_IN_HOSTS, emptySet()) ?: emptySet()
            return raw.mapNotNull { normalizeHostRule(it) }.toSet()
        }
        set(value) {
            val cleaned = value.mapNotNull { normalizeHostRule(it) }.toSet()
            prefs.edit()
                .putStringSet(KEY_KEEP_SIGNED_IN_HOSTS, cleaned)
                .putBoolean(KEY_KEEP_SIGNED_IN_HOSTS_INIT, true)
                .apply()
        }

    fun setKeepSignedInHostsFromText(rawText: String) {
        val parsed = rawText.split(',', '\n', ';', ' ')
            .mapNotNull { normalizeHostRule(it) }
            .toCollection(LinkedHashSet())
        keepSignedInHosts = parsed
    }

    var clearOnExitHistory: Boolean
        get() = prefs.getBoolean(KEY_CLEAR_EXIT_HISTORY, false)
        set(value) = prefs.edit().putBoolean(KEY_CLEAR_EXIT_HISTORY, value).apply()

    var clearOnExitCache: Boolean
        get() = prefs.getBoolean(KEY_CLEAR_EXIT_CACHE, false)
        set(value) = prefs.edit().putBoolean(KEY_CLEAR_EXIT_CACHE, value).apply()

    var clearOnExitCookies: Boolean
        get() = prefs.getBoolean(KEY_CLEAR_EXIT_COOKIES, false)
        set(value) = prefs.edit().putBoolean(KEY_CLEAR_EXIT_COOKIES, value).apply()

    var clearOnExitSiteStorage: Boolean
        get() = prefs.getBoolean(KEY_CLEAR_EXIT_SITE_STORAGE, false)
        set(value) = prefs.edit().putBoolean(KEY_CLEAR_EXIT_SITE_STORAGE, value).apply()

    var clearOnExitPermissions: Boolean
        get() = prefs.getBoolean(KEY_CLEAR_EXIT_PERMISSIONS, false)
        set(value) = prefs.edit().putBoolean(KEY_CLEAR_EXIT_PERMISSIONS, value).apply()

    var clearOnExitAutofill: Boolean
        get() = prefs.getBoolean(KEY_CLEAR_EXIT_AUTOFILL, false)
        set(value) = prefs.edit().putBoolean(KEY_CLEAR_EXIT_AUTOFILL, value).apply()

    var clearOnExitHttpAuth: Boolean
        get() = prefs.getBoolean(KEY_CLEAR_EXIT_HTTP_AUTH, false)
        set(value) = prefs.edit().putBoolean(KEY_CLEAR_EXIT_HTTP_AUTH, value).apply()

    var clearOnExitDownloadList: Boolean
        get() = prefs.getBoolean(KEY_CLEAR_EXIT_DOWNLOAD_LIST, false)
        set(value) = prefs.edit().putBoolean(KEY_CLEAR_EXIT_DOWNLOAD_LIST, value).apply()

    fun hasAnyClearOnExitEnabled(): Boolean {
        return clearOnExitHistory ||
            clearOnExitCache ||
            clearOnExitCookies ||
            cookiePolicy == CookiePolicy.CLEAR_ON_EXIT ||
            clearOnExitSiteStorage ||
            clearOnExitPermissions ||
            clearOnExitAutofill ||
            clearOnExitHttpAuth ||
            clearOnExitDownloadList
    }

    var autoFullscreenAppModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_FULLSCREEN_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_FULLSCREEN_ENABLED, value).apply()

    var autoFullscreenAllowlist: Set<String>
        get() {
            if (!prefs.getBoolean(KEY_AUTO_FS_ALLOWLIST_INIT, false)) {
                return DEFAULT_AUTO_FULLSCREEN_HOSTS
            }
            val raw = prefs.getStringSet(KEY_AUTO_FS_ALLOWLIST, emptySet()) ?: emptySet()
            return raw.mapNotNull { normalizeHostRule(it) }.toSet()
        }
        set(value) {
            val cleaned = value.mapNotNull { normalizeHostRule(it) }.toSet()
            prefs.edit()
                .putStringSet(KEY_AUTO_FS_ALLOWLIST, cleaned)
                .putBoolean(KEY_AUTO_FS_ALLOWLIST_INIT, true)
                .apply()
        }

    fun addAutoFullscreenHost(rawHost: String): String? {
        val normalized = normalizeHostRule(rawHost) ?: return null
        val updated = autoFullscreenAllowlist.toMutableSet()
        updated.add(normalized)
        autoFullscreenAllowlist = updated
        return normalized
    }

    fun removeAutoFullscreenHost(host: String) {
        val normalized = normalizeHostRule(host) ?: return
        val updated = autoFullscreenAllowlist.toMutableSet()
        updated.remove(normalized)
        autoFullscreenAllowlist = updated
    }

    fun resetAutoFullscreenAllowlist() {
        autoFullscreenAllowlist = DEFAULT_AUTO_FULLSCREEN_HOSTS
    }

    var autoFullscreenExcludedHosts: Set<String>
        get() {
            val raw = prefs.getStringSet(KEY_AUTO_FS_EXCLUDED_HOSTS, emptySet()) ?: emptySet()
            return raw.mapNotNull { normalizeHostRule(it) }.toSet()
        }
        set(value) {
            val cleaned = value.mapNotNull { normalizeHostRule(it) }.toSet()
            prefs.edit().putStringSet(KEY_AUTO_FS_EXCLUDED_HOSTS, cleaned).apply()
        }

    fun setAutoFullscreenSiteExcluded(host: String, excluded: Boolean) {
        val normalized = normalizeHostRule(host)?.removePrefix("www.") ?: return
        val updated = autoFullscreenExcludedHosts.toMutableSet()
        if (excluded) {
            updated.add(normalized)
        } else {
            updated.remove(normalized)
            updated.remove("www.$normalized")
        }
        autoFullscreenExcludedHosts = updated
    }

    fun isHostAutoFullscreenExcluded(host: String?): Boolean {
        val h = host?.lowercase(Locale.US)?.trimEnd('.')?.takeIf { it.isNotBlank() } ?: return false
        return autoFullscreenExcludedHosts.any { hostMatchesRule(h, it) }
    }

    fun isHostInAutoFullscreenAllowlist(host: String?): Boolean {
        val h = host?.lowercase(Locale.US)?.trimEnd('.')?.takeIf { it.isNotBlank() } ?: return false
        return autoFullscreenAllowlist.any { hostMatchesRule(h, it) }
    }

    fun matchedAutoFullscreenRule(url: String?): String? {
        if (!autoFullscreenAppModeEnabled || url.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(url)
            if (!uri.scheme.equals("https", ignoreCase = true)) return null
            val host = uri.host?.lowercase(Locale.US)?.trimEnd('.')?.takeIf { it.isNotBlank() } ?: return null
            if (isHostAutoFullscreenExcluded(host)) return null
            autoFullscreenAllowlist
                .filter { hostMatchesRule(host, it) }
                .maxByOrNull { it.length }
        } catch (_: Exception) {
            null
        }
    }

    fun isAutoFullscreenAllowedUrl(url: String?): Boolean {
        return matchedAutoFullscreenRule(url) != null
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
        private const val WALLPAPER_FILENAME = "homepage_wallpaper.img"
        private const val KEY_IMMERSIVE_MODE = "immersive_mode"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_GLOSSY_BLUR = "glossy_blur_enabled"
        private const val KEY_GLASS_BAR_MODE = "glass_bar_mode"
        private const val KEY_BAR_PLACEMENT_MODE = "bar_placement_mode"
        private const val KEY_BAR_PLACEMENT_MIGRATION_DONE = "bar_placement_migration_done"
        private const val KEY_BAR_EDGE_GAP = "bar_edge_gap"
        private const val KEY_BAR_EDGE_GAP_MIGRATION_DONE = "bar_edge_gap_migration_done"
        private const val KEY_SCROLL_TOOLBAR_MODE = "scroll_toolbar_mode"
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
        private const val KEY_SEARCH_ENGINE = "search_engine"
        private const val KEY_SEARCH_ENGINE_MIGRATION_DONE = "search_engine_migration_done"
        private const val KEY_HOMEPAGE_LAYOUT = "homepage_layout"
        private const val KEY_BROWSER_BAR_LAYOUT = "browser_bar_layout"
        private const val KEY_COOKIE_POLICY = "cookie_policy"
        private const val KEY_HTTPS_UPGRADE = "https_upgrade"
        private const val KEY_HTTPS_ONLY = "https_only_mode"
        private const val KEY_DATA_SAVER = "data_saver"
        private const val KEY_SWIPE_NAV = "swipe_nav_enabled"
        private const val KEY_FONT_SIZE_PERCENT = "font_size_percent"
        private const val KEY_HOMEPAGE_BG_URI = "homepage_bg_uri"
        private const val KEY_WALLPAPER_DIM_PERCENT = "wallpaper_dim_percent"
        private const val KEY_WALLPAPER_BLUR_RADIUS = "wallpaper_blur_radius"
        private const val KEY_YOUTUBE_SEARCH_MODE = "youtube_search_mode"
        private const val KEY_SHOW_YOUTUBE_CHIP = "show_youtube_search_chip"
        private const val KEY_LAST_FILTER_UPDATE = "last_filter_update_at"
        private const val KEY_DISABLED_SHIELD_HOSTS = "disabled_shield_hosts"
        private const val KEY_AUTO_FULLSCREEN_ENABLED = "auto_fullscreen_app_mode_enabled"
        private const val KEY_AUTO_FS_ALLOWLIST = "auto_fullscreen_allowlist"
        private const val KEY_AUTO_FS_ALLOWLIST_INIT = "auto_fullscreen_allowlist_init"
        private const val KEY_AUTO_FS_EXCLUDED_HOSTS = "auto_fullscreen_excluded_hosts"
        private const val KEY_KEEP_SIGNED_IN_ENABLED = "keep_signed_in_enabled"
        private const val KEY_KEEP_SIGNED_IN_HOSTS = "keep_signed_in_hosts"
        private const val KEY_KEEP_SIGNED_IN_HOSTS_INIT = "keep_signed_in_hosts_init"
        private const val KEY_CLEAR_ON_EXIT_MIGRATION_DONE = "clear_on_exit_migration_done"
        private const val KEY_CLEAR_EXIT_HISTORY = "clear_exit_history"
        private const val KEY_CLEAR_EXIT_CACHE = "clear_exit_cache"
        private const val KEY_CLEAR_EXIT_COOKIES = "clear_exit_cookies"
        private const val KEY_CLEAR_EXIT_SITE_STORAGE = "clear_exit_site_storage"
        private const val KEY_CLEAR_EXIT_PERMISSIONS = "clear_exit_permissions"
        private const val KEY_CLEAR_EXIT_AUTOFILL = "clear_exit_autofill"
        private const val KEY_CLEAR_EXIT_HTTP_AUTH = "clear_exit_http_auth"
        private const val KEY_CLEAR_EXIT_DOWNLOAD_LIST = "clear_exit_download_list"

        val DEFAULT_KEEP_SIGNED_IN_HOSTS: Set<String> = linkedSetOf(
            "google.com",
            "youtube.com"
        )

        val DEFAULT_AUTO_FULLSCREEN_HOSTS: Set<String> = linkedSetOf(
            "youtube.com",
            "snapchat.com",
            "web.whatsapp.com",
            "instagram.com",
            "x.com",
            "twitter.com",
            "arena.ai",
            "aistudio.google.com",
            "chatgpt.com"
        )

        fun normalizeHostRule(raw: String): String? {
            var candidate = raw.trim().lowercase(Locale.US)
            if (candidate.isEmpty()) return null
            if (candidate.contains("://")) {
                candidate = try {
                    Uri.parse(candidate).host?.lowercase(Locale.US).orEmpty()
                } catch (_: Exception) {
                    ""
                }
            } else {
                candidate = candidate.substringBefore('/').substringBefore('?').substringBefore('#')
                candidate = candidate.substringBefore(':')
            }
            candidate = candidate.removePrefix("*.").trim('.')
            if (candidate.isEmpty() || candidate.contains(' ') || !candidate.contains('.')) {
                return null
            }
            return candidate
        }

        fun hostMatchesRule(host: String, rule: String): Boolean {
            val h = host.lowercase(Locale.US).trimEnd('.')
            val r = rule.lowercase(Locale.US).trimEnd('.')
            if (h.isEmpty() || r.isEmpty()) return false
            return h == r || h.endsWith(".$r")
        }
    }
}
