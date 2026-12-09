package com.evo.evorez

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import java.io.File
import java.util.Locale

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

    enum class AppFont(val label: String, val subtitle: String) {
        SYSTEM_DEFAULT("System Default", "Clean native system font"),
        NEW_ROMAN("New Roman", "Classic Times-style serif"),
        TYPEWRITER("Typewriter", "Monospace courier classic"),
        MODERN_DISPLAY("Modern Display", "Stylized geometric display"),
        CUSTOM("Custom Font", "Imported .ttf or .otf")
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
        COMPACT,
        MINIMAL,
        CUSTOM
    }

    enum class HomeHeaderMode {
        LOGO,
        PROFILE,
        NONE
    }

    enum class ProfilePosition {
        LEFT,
        CENTER
    }

    enum class HomeSearchPosition {
        TOP,
        CENTER,
        BOTTOM
    }

    enum class HomeBackgroundMode {
        SOLID,
        AMBIENT,
        WALLPAPER
    }

    enum class HomeSectionId(val label: String) {
        SEARCH("Search bar"),
        YOUTUBE_CHIP("YouTube chip"),
        FAVORITES("Favorites"),
        PRIVACY_REPORT("Privacy Report"),
        QUICK_BUTTONS("Quick buttons"),
        FREQUENTLY_VISITED("Frequently Visited")
    }

    enum class BrowserBarLayout {
        COMPACT,
        BOTTOM,
        TOP
    }

    enum class ChromePreset {
        COMPACT,
        DEFAULT,
        COMFORTABLE
    }

    enum class CookiePolicy {
        ALLOW_ALL,
        BLOCK_THIRD_PARTY,
        CLEAR_ON_EXIT
    }

    enum class AppRedirectMode {
        MANUAL,
        AUTO
    }

    enum class GlassBarMode {
        OFF,
        LIQUID_GLASS
    }

    enum class SurfaceStyle {
        LIQUID_GLASS,
        OPAQUE;

        fun isBlurLike(): Boolean = this == LIQUID_GLASS
    }

    enum class SurfaceLook {
        LIQUID_GLASS
    }

    enum class TabBarPlacement {
        TOP_HORIZONTAL,
        BOTTOM_HORIZONTAL,
        LEFT_VERTICAL,
        RIGHT_VERTICAL
    }

    enum class TabBarProgressStyle {
        ACCENT,
        RAINBOW
    }

    enum class TabSwitcherBgStyle {
        LIQUID_GLASS,
        OPAQUE,
        ACCENT
    }

    enum class SheetTileId {
        TOOLS,
        NEW_TAB,
        PRIVATE_TAB,
        SHIELDS,
        ADD_BOOKMARK,
        ADD_TO_HOME,
        DESKTOP_SITE,
        FIND_IN_PAGE,
        READER,
        SETTINGS,
        TRANSLATE,
        POPUP_VIDEO,
        SCREENSHOT,
        VIEW_SOURCE,
        AUTO_FULLSCREEN_SITE,
        BLOCK_IMAGES,
        CLEAR_DATA,
        BOOKMARKS,
        HISTORY,
        DOWNLOADS,
        SAVED_PASSWORDS,
        SITE_SETTINGS,
        SECURE_DNS,
        CUSTOMIZE_START_PAGE,
        THEME_TOGGLE,
        PROFILES
    }

    enum class GlassMode {
        OFF,
        SUBTLE,
        STRONG
    }

    enum class GlassTintMode {
        ACCENT,
        NEUTRAL
    }

    enum class BarPlacementMode {
        DOCKED,
        FLOATING_OVERLAY,
        AUTO
    }

    enum class BarStyle {
        FLOATING,
        DOCK
    }

    enum class ScrollToolbarMode {
        MINIMIZE,
        HIDE,
        OFF
    }

    enum class PopupVideoMode {
        IN_APP_MINIPLAYER,
        SYSTEM_PIP_ON_EXIT
    }

    enum class DownloadMode {
        NORMAL,
        FAST
    }

    enum class DuplicateDownloadAction {
        ASK,
        AUTO_RENAME,
        SKIP
    }

    enum class SecureDnsProvider(
        val label: String,
        val shortLabel: String,
        val dohUrl: String,
        val subtitle: String
    ) {
        SYSTEM(
            "Off / System Default",
            "System",
            "",
            "Uses Android system or network DNS"
        ),
        ADGUARD(
            "AdGuard DNS",
            "AdGuard",
            "https://dns.adguard-dns.com/dns-query",
            "dns.adguard-dns.com · Ad & tracker blocking"
        ),
        CLOUDFLARE(
            "Cloudflare",
            "Cloudflare",
            "https://cloudflare-dns.com/dns-query",
            "1.1.1.1 / cloudflare-dns.com · Fast & private"
        ),
        GOOGLE(
            "Google Public DNS",
            "Google",
            "https://dns.google/dns-query",
            "8.8.8.8 / dns.google · Reliable global DNS"
        ),
        QUAD9(
            "Quad9",
            "Quad9",
            "https://dns.quad9.net/dns-query",
            "dns.quad9.net · Malware & phishing blocking"
        ),
        CUSTOM(
            "Custom DoH",
            "Custom",
            "",
            "Use your own https://.../dns-query resolver"
        )
    }

    private val appContext: Context = context.applicationContext

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("evo_prefs", Context.MODE_PRIVATE)

    private fun profileDataPrefs(
        profileId: String = com.evo.evorez.profiles.ProfileManager.getActiveProfileId(appContext)
    ): SharedPreferences {
        val clean = com.evo.evorez.profiles.ProfileManager.sanitizeProfileId(profileId)
        return if (clean == com.evo.evorez.profiles.ProfileManager.DEFAULT_PROFILE_ID) {
            prefs
        } else {
            appContext.getSharedPreferences("evo_profile_data_$clean", Context.MODE_PRIVATE)
        }
    }

    fun getBrowserDownloadsJson(profileId: String): String {
        return profileDataPrefs(profileId).getString(KEY_BROWSER_DOWNLOADS, "") ?: ""
    }

    fun setBrowserDownloadsJson(profileId: String, value: String) {
        profileDataPrefs(profileId).edit().putString(KEY_BROWSER_DOWNLOADS, value).apply()
    }

    fun clearProfileData(profileId: String) {
        val clean = com.evo.evorez.profiles.ProfileManager.sanitizeProfileId(profileId)
        if (clean == com.evo.evorez.profiles.ProfileManager.DEFAULT_PROFILE_ID) return
        val name = "evo_profile_data_$clean"
        runCatching { appContext.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { appContext.deleteSharedPreferences(name) }
        }
    }

    var immersiveMode: Boolean
        get() = prefs.getBoolean(KEY_IMMERSIVE_MODE, true)
        set(value) = prefs.edit().putBoolean(KEY_IMMERSIVE_MODE, value).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()

    var apkInstallWarningAcked: Boolean
        get() = prefs.getBoolean(KEY_APK_INSTALL_WARNING_ACKED, false)
        set(value) = prefs.edit().putBoolean(KEY_APK_INSTALL_WARNING_ACKED, value).apply()

    var glossyBlurEnabled: Boolean
        get() = glassMode != GlassMode.OFF
        set(value) {
            glassMode = if (value) {
                if (glassMode == GlassMode.STRONG) GlassMode.STRONG else GlassMode.SUBTLE
            } else {
                GlassMode.OFF
            }
        }

    var glassMode: GlassMode
        get() {
            val raw = prefs.getString(KEY_GLASS_MODE, null)
            if (raw != null) {
                return GlassMode.entries.firstOrNull { it.name == raw } ?: GlassMode.OFF
            }
            return if (prefs.getBoolean(KEY_GLOSSY_BLUR, false)) GlassMode.SUBTLE else GlassMode.OFF
        }
        set(value) {
            prefs.edit()
                .putString(KEY_GLASS_MODE, value.name)
                .putBoolean(KEY_GLOSSY_BLUR, value != GlassMode.OFF)
                .apply()
        }

    var glassTintMode: GlassTintMode
        get() {
            val raw = prefs.getString(KEY_GLASS_TINT_MODE, GlassTintMode.NEUTRAL.name)
            return GlassTintMode.entries.firstOrNull { it.name == raw } ?: GlassTintMode.NEUTRAL
        }
        set(value) = prefs.edit().putString(KEY_GLASS_TINT_MODE, value.name).apply()

    var glassBarMode: GlassBarMode
        get() {
            val raw = prefs.getString(KEY_GLASS_BAR_MODE, GlassBarMode.OFF.name)
            if (raw == "BLUR" || raw == "FROSTED") return GlassBarMode.LIQUID_GLASS
            return GlassBarMode.entries.firstOrNull { it.name == raw } ?: GlassBarMode.OFF
        }
        set(value) = prefs.edit().putString(KEY_GLASS_BAR_MODE, value.name).apply()

    var menuSheetStyle: SurfaceStyle
        get() {
            val raw = prefs.getString(KEY_MENU_SHEET_STYLE, SurfaceStyle.OPAQUE.name)
            if (raw == "BLUR") return SurfaceStyle.LIQUID_GLASS
            return SurfaceStyle.entries.firstOrNull { it.name == raw } ?: SurfaceStyle.OPAQUE
        }
        set(value) {
            val glass = value.isBlurLike()
            prefs.edit()
                .putString(KEY_MENU_SHEET_STYLE, value.name)
                .putString(KEY_GLASS_MODE, if (glass) GlassMode.STRONG.name else GlassMode.OFF.name)
                .putBoolean(KEY_GLOSSY_BLUR, glass)
                .apply()
        }

    var bottomSearchBarStyle: SurfaceStyle
        get() {
            val raw = prefs.getString(KEY_BOTTOM_SEARCH_BAR_STYLE, SurfaceStyle.OPAQUE.name)
            if (raw == "BLUR") return SurfaceStyle.LIQUID_GLASS
            return SurfaceStyle.entries.firstOrNull { it.name == raw } ?: SurfaceStyle.OPAQUE
        }
        set(value) {
            val mappedBarMode = when (value) {
                SurfaceStyle.LIQUID_GLASS -> GlassBarMode.LIQUID_GLASS
                SurfaceStyle.OPAQUE -> GlassBarMode.OFF
            }
            prefs.edit()
                .putString(KEY_BOTTOM_SEARCH_BAR_STYLE, value.name)
                .putString(KEY_GLASS_BAR_MODE, mappedBarMode.name)
                .apply()
        }

    var tabSwitcherBgStyle: TabSwitcherBgStyle
        get() {
            val raw = prefs.getString(KEY_TAB_SWITCHER_BG, TabSwitcherBgStyle.OPAQUE.name)
            if (raw == "BLUR") return TabSwitcherBgStyle.LIQUID_GLASS
            return TabSwitcherBgStyle.entries.firstOrNull { it.name == raw } ?: TabSwitcherBgStyle.OPAQUE
        }
        set(value) = prefs.edit().putString(KEY_TAB_SWITCHER_BG, value.name).apply()

    var globalSurfaceStyle: SurfaceStyle
        get() = if (!liteModeEnabled && (
                bottomSearchBarStyle.isBlurLike() ||
                    menuSheetStyle.isBlurLike() ||
                    tabBarStyle.isBlurLike() ||
                    tabSwitcherBgStyle == TabSwitcherBgStyle.LIQUID_GLASS ||
                    glassBarMode == GlassBarMode.LIQUID_GLASS
                )
        ) {
            SurfaceStyle.LIQUID_GLASS
        } else {
            SurfaceStyle.OPAQUE
        }
        set(value) {
            val isBlur = value.isBlurLike()
            val mappedBarMode = if (isBlur) GlassBarMode.LIQUID_GLASS else GlassBarMode.OFF
            val mappedTabSwitcher = if (isBlur) TabSwitcherBgStyle.LIQUID_GLASS else TabSwitcherBgStyle.OPAQUE
            prefs.edit()
                .putString(KEY_BOTTOM_SEARCH_BAR_STYLE, value.name)
                .putString(KEY_MENU_SHEET_STYLE, value.name)
                .putString(KEY_TAB_BAR_STYLE, value.name)
                .putString(KEY_TAB_SWITCHER_BG, mappedTabSwitcher.name)
                .putString(KEY_GLASS_BAR_MODE, mappedBarMode.name)
                .putString(KEY_GLASS_MODE, if (isBlur) GlassMode.STRONG.name else GlassMode.OFF.name)
                .putBoolean(KEY_GLOSSY_BLUR, isBlur)
                .apply()
        }

    var autofillPasswordsEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTOFILL_PASSWORDS, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTOFILL_PASSWORDS, value).apply()

    fun getSheetLayout(): Pair<List<SheetTileId>, List<SheetTileId>> {
        val rawMain = prefs.getString(KEY_SHEET_MAIN_ORDER, null)
        val rawTools = prefs.getString(KEY_SHEET_TOOLS_ITEMS, null)
        val parsedMain = parseTileList(rawMain, DEFAULT_SHEET_MAIN_ORDER)
        val parsedTools = parseTileList(rawTools, DEFAULT_SHEET_TOOLS_ITEMS)
        return sanitizeSheetLayout(parsedMain, parsedTools)
    }

    fun saveSheetLayout(mainOrder: List<SheetTileId>, toolsItems: List<SheetTileId>) {
        val (cleanMain, cleanTools) = sanitizeSheetLayout(mainOrder, toolsItems)
        prefs.edit()
            .putString(KEY_SHEET_MAIN_ORDER, cleanMain.joinToString(",") { it.name })
            .putString(KEY_SHEET_TOOLS_ITEMS, cleanTools.joinToString(",") { it.name })
            .apply()
    }

    fun resetSheetLayoutToDefault(): Pair<List<SheetTileId>, List<SheetTileId>> {
        val main = DEFAULT_SHEET_MAIN_ORDER.toList()
        val tools = DEFAULT_SHEET_TOOLS_ITEMS.toList()
        saveSheetLayout(main, tools)
        return main to tools
    }

    private fun parseTileList(raw: String?, fallback: List<SheetTileId>): List<SheetTileId> {
        if (raw == null) return fallback.toList()
        if (raw.isBlank()) return emptyList()
        return raw.split(',')
            .mapNotNull { token ->
                val trimmed = token.trim()
                SheetTileId.entries.firstOrNull { it.name == trimmed }
            }
    }

    private fun sanitizeSheetLayout(
        mainInput: List<SheetTileId>,
        toolsInput: List<SheetTileId>
    ): Pair<List<SheetTileId>, List<SheetTileId>> {
        val seen = HashSet<SheetTileId>()
        val cleanMain = mutableListOf<SheetTileId>()
        val cleanTools = mutableListOf<SheetTileId>()

        // Tools itself can be reordered in main grid, never nested inside Tools or deleted.
        for (id in mainInput) {
            if (seen.add(id)) {
                cleanMain.add(id)
            }
        }
        if (SheetTileId.TOOLS !in seen) {
            seen.add(SheetTileId.TOOLS)
            cleanMain.add(0, SheetTileId.TOOLS)
        }

        for (id in toolsInput) {
            if (id != SheetTileId.TOOLS && seen.add(id)) {
                cleanTools.add(id)
            }
        }

        for (id in DEFAULT_SHEET_MAIN_ORDER) {
            if (seen.add(id)) {
                cleanMain.add(id)
            }
        }
        for (id in DEFAULT_SHEET_TOOLS_ITEMS) {
            if (id != SheetTileId.TOOLS && seen.add(id)) {
                cleanTools.add(id)
            }
        }
        for (id in SheetTileId.entries) {
            if (seen.add(id)) {
                cleanMain.add(id)
            }
        }
        return cleanMain to cleanTools
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    var barPlacementMode: BarPlacementMode
        get() {
            val raw = prefs.getString(KEY_BAR_PLACEMENT_MODE, BarPlacementMode.AUTO.name)
            return BarPlacementMode.entries.firstOrNull { it.name == raw } ?: BarPlacementMode.AUTO
        }
        set(value) = prefs.edit().putString(KEY_BAR_PLACEMENT_MODE, value.name).apply()

    var barStyle: BarStyle
        get() {
            val raw = prefs.getString(KEY_BAR_STYLE, BarStyle.FLOATING.name)
            return BarStyle.entries.firstOrNull { it.name == raw } ?: BarStyle.FLOATING
        }
        set(value) = prefs.edit().putString(KEY_BAR_STYLE, value.name).apply()

    var scrollToolbarMode: ScrollToolbarMode
        get() {
            val raw = prefs.getString(KEY_SCROLL_TOOLBAR_MODE, ScrollToolbarMode.MINIMIZE.name)
            return ScrollToolbarMode.entries.firstOrNull { it.name == raw } ?: ScrollToolbarMode.MINIMIZE
        }
        set(value) = prefs.edit().putString(KEY_SCROLL_TOOLBAR_MODE, value.name).apply()

    val scrollMinimizeToolbar: Boolean
        get() = scrollToolbarMode != ScrollToolbarMode.OFF

    var autoMinimizeToolbarIdle: Boolean
        get() = prefs.getBoolean(KEY_AUTO_MINIMIZE_TOOLBAR_IDLE, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_MINIMIZE_TOOLBAR_IDLE, value).apply()

    var opaqueRimGlowEnabled: Boolean
        get() = prefs.getBoolean(KEY_OPAQUE_RIM_GLOW_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_OPAQUE_RIM_GLOW_ENABLED, value).apply()

    var evoBlurTransparency: Int
        get() = prefs.getInt(KEY_EVO_BLUR_TRANSPARENCY, 72).coerceIn(0, 100)
        set(value) = prefs.edit().putInt(KEY_EVO_BLUR_TRANSPARENCY, value.coerceIn(0, 100)).apply()

    // ---- Advanced Toolbar & Address Bar Appearance Customization ----

    var chromeScalePercent: Int
        get() = prefs.getInt(KEY_CHROME_SCALE_PERCENT, DEFAULT_CHROME_SCALE_PERCENT).coerceIn(80, 125)
        set(value) = prefs.edit().putInt(KEY_CHROME_SCALE_PERCENT, value.coerceIn(80, 125)).apply()

    var addressBarHeightDp: Int
        get() = prefs.getInt(KEY_ADDR_BAR_HEIGHT_DP, DEFAULT_ADDR_BAR_HEIGHT_DP).coerceIn(34, 60)
        set(value) = prefs.edit().putInt(KEY_ADDR_BAR_HEIGHT_DP, value.coerceIn(34, 60)).apply()

    var addressBarWidthPercent: Int
        get() = prefs.getInt(KEY_ADDR_BAR_WIDTH_PERCENT, DEFAULT_ADDR_BAR_WIDTH_PERCENT).coerceIn(65, 100)
        set(value) = prefs.edit().putInt(KEY_ADDR_BAR_WIDTH_PERCENT, value.coerceIn(65, 100)).apply()

    var addressBarUrlTextSizeSp: Float
        get() = prefs.getFloat(KEY_ADDR_URL_TEXT_SP, DEFAULT_ADDR_URL_TEXT_SP).coerceIn(10.0f, 19.0f)
        set(value) = prefs.edit().putFloat(KEY_ADDR_URL_TEXT_SP, value.coerceIn(10.0f, 19.0f)).apply()

    var addressBarIconSizeDp: Int
        get() = prefs.getInt(KEY_ADDR_ICON_SIZE_DP, DEFAULT_ADDR_ICON_SIZE_DP).coerceIn(14, 28)
        set(value) = prefs.edit().putInt(KEY_ADDR_ICON_SIZE_DP, value.coerceIn(14, 28)).apply()

    var addressBarCornerRadiusDp: Int
        get() = prefs.getInt(KEY_ADDR_CORNER_RADIUS_DP, DEFAULT_ADDR_CORNER_RADIUS_DP).coerceIn(0, 32)
        set(value) = prefs.edit().putInt(KEY_ADDR_CORNER_RADIUS_DP, value.coerceIn(0, 32)).apply()

    var addressBarHorizontalPaddingDp: Int
        get() = prefs.getInt(KEY_ADDR_H_PADDING_DP, DEFAULT_ADDR_H_PADDING_DP).coerceIn(0, 24)
        set(value) = prefs.edit().putInt(KEY_ADDR_H_PADDING_DP, value.coerceIn(0, 24)).apply()

    var addressBarElementSpacingDp: Int
        get() = prefs.getInt(KEY_ADDR_ELEMENT_SPACING_DP, DEFAULT_ADDR_ELEMENT_SPACING_DP).coerceIn(0, 14)
        set(value) = prefs.edit().putInt(KEY_ADDR_ELEMENT_SPACING_DP, value.coerceIn(0, 14)).apply()

    var toolbarHeightDp: Int
        get() = prefs.getInt(KEY_TOOLBAR_HEIGHT_DP, DEFAULT_TOOLBAR_HEIGHT_DP).coerceIn(32, 64)
        set(value) = prefs.edit().putInt(KEY_TOOLBAR_HEIGHT_DP, value.coerceIn(32, 64)).apply()

    var toolbarNavIconSizeDp: Int
        get() = prefs.getInt(KEY_TOOLBAR_NAV_ICON_DP, DEFAULT_TOOLBAR_NAV_ICON_DP).coerceIn(14, 28)
        set(value) = prefs.edit().putInt(KEY_TOOLBAR_NAV_ICON_DP, value.coerceIn(14, 28)).apply()

    var toolbarButtonSpacingDp: Int
        get() = prefs.getInt(KEY_TOOLBAR_BUTTON_SPACING_DP, DEFAULT_TOOLBAR_BUTTON_SPACING_DP).coerceIn(0, 20)
        set(value) = prefs.edit().putInt(KEY_TOOLBAR_BUTTON_SPACING_DP, value.coerceIn(0, 20)).apply()

    var toolbarHorizontalPaddingDp: Int
        get() = prefs.getInt(KEY_TOOLBAR_H_PADDING_DP, DEFAULT_TOOLBAR_H_PADDING_DP).coerceIn(0, 28)
        set(value) = prefs.edit().putInt(KEY_TOOLBAR_H_PADDING_DP, value.coerceIn(0, 28)).apply()

    var toolbarVerticalPaddingDp: Int
        get() = prefs.getInt(KEY_TOOLBAR_V_PADDING_DP, DEFAULT_TOOLBAR_V_PADDING_DP).coerceIn(0, 16)
        set(value) = prefs.edit().putInt(KEY_TOOLBAR_V_PADDING_DP, value.coerceIn(0, 16)).apply()

    var toolbarCornerRadiusDp: Int
        get() = prefs.getInt(KEY_TOOLBAR_CORNER_RADIUS_DP, DEFAULT_TOOLBAR_CORNER_RADIUS_DP).coerceIn(0, 32)
        set(value) = prefs.edit().putInt(KEY_TOOLBAR_CORNER_RADIUS_DP, value.coerceIn(0, 32)).apply()

    // Individual icon size overrides (-1 = follow group icon size slider)
    var iconSizeTabsDp: Int
        get() = prefs.getInt(KEY_ICON_SIZE_TABS_DP, -1).let { if (it < 0) -1 else it.coerceIn(14, 28) }
        set(value) = prefs.edit().putInt(KEY_ICON_SIZE_TABS_DP, if (value < 0) -1 else value.coerceIn(14, 28)).apply()

    var iconSizeShareDp: Int
        get() = prefs.getInt(KEY_ICON_SIZE_SHARE_DP, -1).let { if (it < 0) -1 else it.coerceIn(14, 28) }
        set(value) = prefs.edit().putInt(KEY_ICON_SIZE_SHARE_DP, if (value < 0) -1 else value.coerceIn(14, 28)).apply()

    var iconSizeShieldDp: Int
        get() = prefs.getInt(KEY_ICON_SIZE_SHIELD_DP, -1).let { if (it < 0) -1 else it.coerceIn(14, 30) }
        set(value) = prefs.edit().putInt(KEY_ICON_SIZE_SHIELD_DP, if (value < 0) -1 else value.coerceIn(14, 30)).apply()

    var iconSizeReloadDp: Int
        get() = prefs.getInt(KEY_ICON_SIZE_RELOAD_DP, -1).let { if (it < 0) -1 else it.coerceIn(14, 28) }
        set(value) = prefs.edit().putInt(KEY_ICON_SIZE_RELOAD_DP, if (value < 0) -1 else value.coerceIn(14, 28)).apply()

    var iconSizeMenuDp: Int
        get() = prefs.getInt(KEY_ICON_SIZE_MENU_DP, -1).let { if (it < 0) -1 else it.coerceIn(14, 28) }
        set(value) = prefs.edit().putInt(KEY_ICON_SIZE_MENU_DP, if (value < 0) -1 else value.coerceIn(14, 28)).apply()

    var iconSizeLockDp: Int
        get() = prefs.getInt(KEY_ICON_SIZE_LOCK_DP, -1).let { if (it < 0) -1 else it.coerceIn(12, 24) }
        set(value) = prefs.edit().putInt(KEY_ICON_SIZE_LOCK_DP, if (value < 0) -1 else value.coerceIn(12, 24)).apply()

    fun chromeScaleFactor(): Float = chromeScalePercent / 100f

    fun effectiveAddressBarHeightDp(): Float =
        (addressBarHeightDp * chromeScaleFactor()).coerceIn(30f, 72f)

    fun effectiveToolbarHeightDp(): Float =
        (toolbarHeightDp * chromeScaleFactor()).coerceIn(30f, 72f)

    fun effectiveUrlTextSizeSp(): Float =
        (addressBarUrlTextSizeSp * chromeScaleFactor()).coerceIn(9.5f, 22f)

    fun effectiveAddressBarIconDp(): Float =
        (addressBarIconSizeDp * chromeScaleFactor()).coerceIn(12f, 32f)

    fun effectiveNavIconDp(): Float =
        (toolbarNavIconSizeDp * chromeScaleFactor()).coerceIn(12f, 32f)

    fun effectiveTabsIconDp(): Float =
        ((if (iconSizeTabsDp > 0) iconSizeTabsDp else addressBarIconSizeDp) * chromeScaleFactor()).coerceIn(12f, 32f)

    fun effectiveShareIconDp(): Float =
        ((if (iconSizeShareDp > 0) iconSizeShareDp else addressBarIconSizeDp) * chromeScaleFactor()).coerceIn(12f, 32f)

    fun effectiveShieldIconDp(): Float {
        // Unified shield has an outer badge ring (27dp default vs 19dp icon baseline = +8dp visual balance).
        val base = if (iconSizeShieldDp > 0) iconSizeShieldDp.toFloat() else (addressBarIconSizeDp + 8f)
        return (base * chromeScaleFactor()).coerceIn(14f, 36f)
    }

    fun effectiveLegacyShieldIconDp(): Float {
        val base = if (iconSizeShieldDp > 0) iconSizeShieldDp.toFloat() else (addressBarIconSizeDp + 1f)
        return (base * chromeScaleFactor()).coerceIn(12f, 32f)
    }

    fun effectiveReloadIconDp(): Float =
        ((if (iconSizeReloadDp > 0) iconSizeReloadDp else addressBarIconSizeDp) * chromeScaleFactor()).coerceIn(12f, 32f)

    fun effectiveMenuIconDp(): Float =
        ((if (iconSizeMenuDp > 0) iconSizeMenuDp else addressBarIconSizeDp) * chromeScaleFactor()).coerceIn(12f, 32f)

    fun effectiveLockIconDp(): Float {
        val base = if (iconSizeLockDp > 0) iconSizeLockDp.toFloat() else (addressBarIconSizeDp - 1f).coerceAtLeast(12f)
        return (base * chromeScaleFactor()).coerceIn(11f, 28f)
    }

    fun effectiveAddressBarHorizontalPaddingDp(): Float =
        (addressBarHorizontalPaddingDp * chromeScaleFactor()).coerceIn(0f, 30f)

    fun effectiveAddressBarElementSpacingDp(): Float =
        (addressBarElementSpacingDp * chromeScaleFactor()).coerceIn(0f, 18f)

    fun effectiveToolbarButtonSpacingDp(): Float =
        (toolbarButtonSpacingDp * chromeScaleFactor()).coerceIn(0f, 24f)

    fun effectiveToolbarHorizontalPaddingDp(): Float =
        (toolbarHorizontalPaddingDp * chromeScaleFactor()).coerceIn(0f, 34f)

    fun effectiveToolbarVerticalPaddingDp(): Float =
        (toolbarVerticalPaddingDp * chromeScaleFactor()).coerceIn(0f, 20f)

    fun effectiveAddressCornerRadiusDp(floating: Boolean): Float {
        val r = addressBarCornerRadiusDp
        if (floating && r == DEFAULT_ADDR_CORNER_RADIUS_DP && addressBarHeightDp == DEFAULT_ADDR_BAR_HEIGHT_DP) {
            return 999f
        }
        val scaled = (r * chromeScaleFactor()).coerceIn(0f, 40f)
        val halfH = effectiveAddressBarHeightDp() / 2f
        return if (floating && scaled >= halfH - 0.5f) 999f else scaled
    }

    fun effectiveToolbarCornerRadiusDp(floating: Boolean): Float {
        val r = toolbarCornerRadiusDp
        if (r == DEFAULT_TOOLBAR_CORNER_RADIUS_DP && toolbarHeightDp == DEFAULT_TOOLBAR_HEIGHT_DP) {
            return if (floating) 999f else 18f
        }
        val scaled = (r * chromeScaleFactor()).coerceIn(0f, 40f)
        val halfH = effectiveToolbarHeightDp() / 2f
        return if (floating && scaled >= halfH - 0.5f) 999f else scaled
    }

    fun applyChromePreset(preset: ChromePreset) {
        val ed = prefs.edit()
        when (preset) {
            ChromePreset.COMPACT -> {
                ed.putInt(KEY_CHROME_SCALE_PERCENT, 95)
                ed.putInt(KEY_ADDR_BAR_HEIGHT_DP, 36)
                ed.putInt(KEY_ADDR_BAR_WIDTH_PERCENT, 100)
                ed.putFloat(KEY_ADDR_URL_TEXT_SP, 12.5f)
                ed.putInt(KEY_ADDR_ICON_SIZE_DP, 16)
                ed.putInt(KEY_ADDR_CORNER_RADIUS_DP, 18)
                ed.putInt(KEY_ADDR_H_PADDING_DP, 2)
                ed.putInt(KEY_ADDR_ELEMENT_SPACING_DP, 1)
                ed.putInt(KEY_TOOLBAR_HEIGHT_DP, 36)
                ed.putInt(KEY_TOOLBAR_NAV_ICON_DP, 17)
                ed.putInt(KEY_TOOLBAR_BUTTON_SPACING_DP, 0)
                ed.putInt(KEY_TOOLBAR_H_PADDING_DP, 10)
                ed.putInt(KEY_TOOLBAR_V_PADDING_DP, 2)
                ed.putInt(KEY_TOOLBAR_CORNER_RADIUS_DP, 18)
            }
            ChromePreset.DEFAULT -> {
                ed.putInt(KEY_CHROME_SCALE_PERCENT, DEFAULT_CHROME_SCALE_PERCENT)
                ed.putInt(KEY_ADDR_BAR_HEIGHT_DP, DEFAULT_ADDR_BAR_HEIGHT_DP)
                ed.putInt(KEY_ADDR_BAR_WIDTH_PERCENT, DEFAULT_ADDR_BAR_WIDTH_PERCENT)
                ed.putFloat(KEY_ADDR_URL_TEXT_SP, DEFAULT_ADDR_URL_TEXT_SP)
                ed.putInt(KEY_ADDR_ICON_SIZE_DP, DEFAULT_ADDR_ICON_SIZE_DP)
                ed.putInt(KEY_ADDR_CORNER_RADIUS_DP, DEFAULT_ADDR_CORNER_RADIUS_DP)
                ed.putInt(KEY_ADDR_H_PADDING_DP, DEFAULT_ADDR_H_PADDING_DP)
                ed.putInt(KEY_ADDR_ELEMENT_SPACING_DP, DEFAULT_ADDR_ELEMENT_SPACING_DP)
                ed.putInt(KEY_TOOLBAR_HEIGHT_DP, DEFAULT_TOOLBAR_HEIGHT_DP)
                ed.putInt(KEY_TOOLBAR_NAV_ICON_DP, DEFAULT_TOOLBAR_NAV_ICON_DP)
                ed.putInt(KEY_TOOLBAR_BUTTON_SPACING_DP, DEFAULT_TOOLBAR_BUTTON_SPACING_DP)
                ed.putInt(KEY_TOOLBAR_H_PADDING_DP, DEFAULT_TOOLBAR_H_PADDING_DP)
                ed.putInt(KEY_TOOLBAR_V_PADDING_DP, DEFAULT_TOOLBAR_V_PADDING_DP)
                ed.putInt(KEY_TOOLBAR_CORNER_RADIUS_DP, DEFAULT_TOOLBAR_CORNER_RADIUS_DP)
            }
            ChromePreset.COMFORTABLE -> {
                ed.putInt(KEY_CHROME_SCALE_PERCENT, 105)
                ed.putInt(KEY_ADDR_BAR_HEIGHT_DP, 48)
                ed.putInt(KEY_ADDR_BAR_WIDTH_PERCENT, 100)
                ed.putFloat(KEY_ADDR_URL_TEXT_SP, 15.0f)
                ed.putInt(KEY_ADDR_ICON_SIZE_DP, 22)
                ed.putInt(KEY_ADDR_CORNER_RADIUS_DP, 24)
                ed.putInt(KEY_ADDR_H_PADDING_DP, 8)
                ed.putInt(KEY_ADDR_ELEMENT_SPACING_DP, 4)
                ed.putInt(KEY_TOOLBAR_HEIGHT_DP, 48)
                ed.putInt(KEY_TOOLBAR_NAV_ICON_DP, 23)
                ed.putInt(KEY_TOOLBAR_BUTTON_SPACING_DP, 4)
                ed.putInt(KEY_TOOLBAR_H_PADDING_DP, 16)
                ed.putInt(KEY_TOOLBAR_V_PADDING_DP, 6)
                ed.putInt(KEY_TOOLBAR_CORNER_RADIUS_DP, 24)
            }
        }
        ed.putInt(KEY_ICON_SIZE_TABS_DP, -1)
            .putInt(KEY_ICON_SIZE_SHARE_DP, -1)
            .putInt(KEY_ICON_SIZE_SHIELD_DP, -1)
            .putInt(KEY_ICON_SIZE_RELOAD_DP, -1)
            .putInt(KEY_ICON_SIZE_MENU_DP, -1)
            .putInt(KEY_ICON_SIZE_LOCK_DP, -1)
            .apply()
    }

    fun resetAllChromeCustomization() {
        applyChromePreset(ChromePreset.DEFAULT)
    }

    fun detectChromePreset(): ChromePreset? {
        if (iconSizeTabsDp >= 0 || iconSizeShareDp >= 0 || iconSizeShieldDp >= 0 ||
            iconSizeReloadDp >= 0 || iconSizeMenuDp >= 0 || iconSizeLockDp >= 0
        ) {
            return null
        }
        return when {
            chromeScalePercent == DEFAULT_CHROME_SCALE_PERCENT &&
                addressBarHeightDp == DEFAULT_ADDR_BAR_HEIGHT_DP &&
                addressBarWidthPercent == DEFAULT_ADDR_BAR_WIDTH_PERCENT &&
                kotlin.math.abs(addressBarUrlTextSizeSp - DEFAULT_ADDR_URL_TEXT_SP) < 0.05f &&
                addressBarIconSizeDp == DEFAULT_ADDR_ICON_SIZE_DP &&
                addressBarCornerRadiusDp == DEFAULT_ADDR_CORNER_RADIUS_DP &&
                addressBarHorizontalPaddingDp == DEFAULT_ADDR_H_PADDING_DP &&
                addressBarElementSpacingDp == DEFAULT_ADDR_ELEMENT_SPACING_DP &&
                toolbarHeightDp == DEFAULT_TOOLBAR_HEIGHT_DP &&
                toolbarNavIconSizeDp == DEFAULT_TOOLBAR_NAV_ICON_DP &&
                toolbarButtonSpacingDp == DEFAULT_TOOLBAR_BUTTON_SPACING_DP &&
                toolbarHorizontalPaddingDp == DEFAULT_TOOLBAR_H_PADDING_DP &&
                toolbarVerticalPaddingDp == DEFAULT_TOOLBAR_V_PADDING_DP &&
                toolbarCornerRadiusDp == DEFAULT_TOOLBAR_CORNER_RADIUS_DP -> ChromePreset.DEFAULT

            chromeScalePercent == 95 &&
                addressBarHeightDp == 36 &&
                addressBarWidthPercent == 100 &&
                kotlin.math.abs(addressBarUrlTextSizeSp - 12.5f) < 0.05f &&
                addressBarIconSizeDp == 16 &&
                addressBarCornerRadiusDp == 18 &&
                addressBarHorizontalPaddingDp == 2 &&
                addressBarElementSpacingDp == 1 &&
                toolbarHeightDp == 36 &&
                toolbarNavIconSizeDp == 17 &&
                toolbarButtonSpacingDp == 0 &&
                toolbarHorizontalPaddingDp == 10 &&
                toolbarVerticalPaddingDp == 2 &&
                toolbarCornerRadiusDp == 18 -> ChromePreset.COMPACT

            chromeScalePercent == 105 &&
                addressBarHeightDp == 48 &&
                addressBarWidthPercent == 100 &&
                kotlin.math.abs(addressBarUrlTextSizeSp - 15.0f) < 0.05f &&
                addressBarIconSizeDp == 22 &&
                addressBarCornerRadiusDp == 24 &&
                addressBarHorizontalPaddingDp == 8 &&
                addressBarElementSpacingDp == 4 &&
                toolbarHeightDp == 48 &&
                toolbarNavIconSizeDp == 23 &&
                toolbarButtonSpacingDp == 4 &&
                toolbarHorizontalPaddingDp == 16 &&
                toolbarVerticalPaddingDp == 6 &&
                toolbarCornerRadiusDp == 24 -> ChromePreset.COMFORTABLE

            else -> null
        }
    }

    var tabBarPlacement: TabBarPlacement
        get() {
            val defaultPlacement = if (browserBarLayout == BrowserBarLayout.TOP) {
                TabBarPlacement.TOP_HORIZONTAL
            } else {
                TabBarPlacement.BOTTOM_HORIZONTAL
            }
            val raw = prefs.getString(KEY_TAB_BAR_PLACEMENT, null) ?: return defaultPlacement
            if (raw == "CENTER_HORIZONTAL") {
                return defaultPlacement
            }
            return TabBarPlacement.entries.firstOrNull { it.name == raw } ?: defaultPlacement
        }
        set(value) = prefs.edit().putString(KEY_TAB_BAR_PLACEMENT, value.name).apply()

    var tabBarStyle: SurfaceStyle
        get() {
            val raw = prefs.getString(KEY_TAB_BAR_STYLE, SurfaceStyle.OPAQUE.name)
            if (raw == "BLUR") return SurfaceStyle.LIQUID_GLASS
            return SurfaceStyle.entries.firstOrNull { it.name == raw } ?: SurfaceStyle.OPAQUE
        }
        set(value) = prefs.edit().putString(KEY_TAB_BAR_STYLE, value.name).apply()

    var tabBarProgressStyle: TabBarProgressStyle
        get() {
            val raw = prefs.getString(KEY_TAB_BAR_PROGRESS_STYLE, TabBarProgressStyle.ACCENT.name)
            return TabBarProgressStyle.entries.firstOrNull { it.name == raw } ?: TabBarProgressStyle.ACCENT
        }
        set(value) = prefs.edit().putString(KEY_TAB_BAR_PROGRESS_STYLE, value.name).apply()

    var isTabBarDocked: Boolean
        get() = prefs.getBoolean(KEY_TAB_BAR_DOCKED, false)
        set(value) = prefs.edit().putBoolean(KEY_TAB_BAR_DOCKED, value).apply()

    var tabBarDockEdge: TabBarPlacement
        get() {
            val raw = prefs.getString(KEY_TAB_BAR_DOCK_EDGE, tabBarPlacement.name)
            return TabBarPlacement.entries.firstOrNull { it.name == raw } ?: tabBarPlacement
        }
        set(value) = prefs.edit().putString(KEY_TAB_BAR_DOCK_EDGE, value.name).apply()

    var popupVideoMode: PopupVideoMode
        get() {
            val raw = prefs.getString(KEY_POPUP_VIDEO_MODE, PopupVideoMode.IN_APP_MINIPLAYER.name)
            return PopupVideoMode.entries.firstOrNull { it.name == raw } ?: PopupVideoMode.IN_APP_MINIPLAYER
        }
        set(value) = prefs.edit().putString(KEY_POPUP_VIDEO_MODE, value.name).apply()

    var backgroundAudioEnabled: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND_AUDIO_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_BACKGROUND_AUDIO_ENABLED, value).apply()

    var minimizeVideoPipEnabled: Boolean
        get() = prefs.getBoolean(KEY_MINIMIZE_VIDEO_PIP_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_MINIMIZE_VIDEO_PIP_ENABLED, value).apply()

    var themeMode: ThemeMode
        get() {
            val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
            return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
        }
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.name).apply()

    var surfaceLook: SurfaceLook
        get() = SurfaceLook.LIQUID_GLASS
        set(value) = prefs.edit().putString(KEY_SURFACE_LOOK, value.name).apply()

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
        get() = profileDataPrefs().getString(KEY_CUSTOM_SHORTCUTS, "") ?: ""
        set(value) = profileDataPrefs().edit().putString(KEY_CUSTOM_SHORTCUTS, value).apply()

    var browserDownloadsJson: String
        get() = profileDataPrefs().getString(KEY_BROWSER_DOWNLOADS, "") ?: ""
        set(value) = profileDataPrefs().edit().putString(KEY_BROWSER_DOWNLOADS, value).apply()

    var downloadMode: DownloadMode
        get() {
            val raw = prefs.getString(KEY_DL_MODE, DownloadMode.FAST.name)
            return DownloadMode.entries.firstOrNull { it.name == raw } ?: DownloadMode.FAST
        }
        set(value) = prefs.edit().putString(KEY_DL_MODE, value.name).apply()

    var downloadFastMaxConnections: Int
        get() = prefs.getInt(KEY_DL_FAST_MAX_CONNECTIONS, 30).coerceIn(1, 30)
        set(value) = prefs.edit().putInt(KEY_DL_FAST_MAX_CONNECTIONS, value.coerceIn(1, 30)).apply()

    var downloadAdaptiveFallback: Boolean
        get() = prefs.getBoolean(KEY_DL_ADAPTIVE_FALLBACK, true)
        set(value) = prefs.edit().putBoolean(KEY_DL_ADAPTIVE_FALLBACK, value).apply()

    var downloadMaxRetries: Int
        get() = normalizeDownloadMaxRetries(prefs.getInt(KEY_DL_MAX_RETRIES, 10))
        set(value) {
            prefs.edit().putInt(KEY_DL_MAX_RETRIES, normalizeDownloadMaxRetries(value)).apply()
        }

    var downloadMaxConcurrent: Int
        get() = prefs.getInt(KEY_DL_MAX_CONCURRENT, 3).coerceIn(1, 6)
        set(value) {
            val clampedMax = value.coerceIn(1, 6)
            prefs.edit().putInt(KEY_DL_MAX_CONCURRENT, clampedMax).apply()
        }

    var downloadMinConcurrent: Int
        get() {
            val maxC = downloadMaxConcurrent
            return prefs.getInt(KEY_DL_MIN_CONCURRENT, 1).coerceIn(1, maxC)
        }
        set(value) {
            val maxC = downloadMaxConcurrent
            prefs.edit().putInt(KEY_DL_MIN_CONCURRENT, value.coerceIn(1, maxC)).apply()
        }

    var downloadDuplicateAction: DuplicateDownloadAction
        get() {
            val raw = prefs.getString(KEY_DL_DUPLICATE_ACTION, DuplicateDownloadAction.ASK.name)
            return DuplicateDownloadAction.entries.firstOrNull { it.name == raw } ?: DuplicateDownloadAction.ASK
        }
        set(value) = prefs.edit().putString(KEY_DL_DUPLICATE_ACTION, value.name).apply()

    var downloadBatterySaverCap: Boolean
        get() = prefs.getBoolean(KEY_DL_BATTERY_SAVER_CAP, true)
        set(value) = prefs.edit().putBoolean(KEY_DL_BATTERY_SAVER_CAP, value).apply()

    var searchEngine: SearchEngine
        get() {
            val raw = prefs.getString(KEY_SEARCH_ENGINE, null)
            return if (raw != null) {
                SearchEngine.entries.firstOrNull { it.name == raw } ?: SearchEngine.GOOGLE
            } else {
                SearchEngine.GOOGLE
            }
        }
        set(value) = prefs.edit().putString(KEY_SEARCH_ENGINE, value.name).apply()

    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    var defaultBrowserPromptShown: Boolean
        get() = prefs.getBoolean(KEY_DEFAULT_BROWSER_PROMPT_SHOWN, false)
        set(value) = prefs.edit().putBoolean(KEY_DEFAULT_BROWSER_PROMPT_SHOWN, value).apply()

    fun runStartupMigrations(context: Context) {
        val needSearchMigration = !prefs.getBoolean(KEY_SEARCH_ENGINE_MIGRATION_DONE, false)
        val needBarPlacementMigration = !prefs.getBoolean(KEY_BAR_PLACEMENT_MIGRATION_DONE, false)
        val needClearOnExitMigration = !prefs.getBoolean(KEY_CLEAR_ON_EXIT_MIGRATION_DONE, false)
        val needHomePresetMigration = !prefs.getBoolean(KEY_HOME_PRESET_MIGRATION_DONE, false)
        val needHomeNoStandardMigration = !prefs.getBoolean(KEY_HOME_LAYOUT_NO_STANDARD_DONE, false)
        val needGlassModeMigration = !prefs.getBoolean(KEY_GLASS_MODE_MIGRATION_DONE, false)
        val needKeepScreenOnMigration = !prefs.getBoolean(KEY_KEEP_SCREEN_ON_MIGRATION_DONE, false)
        val needOnboardingMigration = !prefs.getBoolean(KEY_ONBOARDING_MIGRATION_DONE, false)
        val needSingleSurfaceSyncMigration = !prefs.getBoolean(KEY_SINGLE_SURFACE_SYNC_DONE, false)
        val needLegacyEdgeGapCleanup = prefs.contains("bar_edge_gap") ||
            prefs.contains("bar_edge_gap_migration_done") ||
            prefs.contains("bar_edge_gap_none_migration_done")
        if (!needSearchMigration && !needBarPlacementMigration && !needLegacyEdgeGapCleanup &&
            !needClearOnExitMigration && !needHomePresetMigration &&
            !needHomeNoStandardMigration && !needGlassModeMigration && !needKeepScreenOnMigration &&
            !needOnboardingMigration && !needSingleSurfaceSyncMigration
        ) return

        val isExistingInstall = hasExistingInstallData(context)

        if (needSearchMigration) {
            val existingSearchEngine = prefs.getString(KEY_SEARCH_ENGINE, null)
            if (existingSearchEngine == null) {
                prefs.edit()
                    .putString(KEY_SEARCH_ENGINE, SearchEngine.GOOGLE.name)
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

        if (needLegacyEdgeGapCleanup) {
            val edit = prefs.edit()
                .remove("bar_edge_gap")
                .remove("bar_edge_gap_migration_done")
                .remove("bar_edge_gap_none_migration_done")
            if (!prefs.contains(KEY_BAR_STYLE)) {
                val legacyGap = prefs.getString("bar_edge_gap", null)
                val migrated = when (legacyGap) {
                    "FLUSH", "NONE", "SMALL" -> BarStyle.DOCK
                    else -> BarStyle.FLOATING
                }
                edit.putString(KEY_BAR_STYLE, migrated.name)
            }
            edit.apply()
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

        if (needHomePresetMigration) {
            val edit = prefs.edit().putBoolean(KEY_HOME_PRESET_MIGRATION_DONE, true)
            if (isExistingInstall) {
                when (homepageLayout) {
                    HomepageLayout.COMPACT -> {
                        if (!prefs.contains(KEY_HOME_HEADER_MODE)) {
                            edit.putString(KEY_HOME_HEADER_MODE, HomeHeaderMode.NONE.name)
                        }
                        if (!prefs.contains(KEY_HOME_HIDDEN_SECTIONS)) {
                            edit.putStringSet(
                                KEY_HOME_HIDDEN_SECTIONS,
                                setOf(HomeSectionId.PRIVACY_REPORT.name)
                            )
                        }
                    }
                    HomepageLayout.MINIMAL -> {
                        if (!prefs.contains(KEY_HOME_HIDDEN_SECTIONS)) {
                            edit.putStringSet(
                                KEY_HOME_HIDDEN_SECTIONS,
                                setOf(
                                    HomeSectionId.PRIVACY_REPORT.name,
                                    HomeSectionId.QUICK_BUTTONS.name,
                                    HomeSectionId.FREQUENTLY_VISITED.name
                                )
                            )
                        }
                    }
                    else -> Unit
                }
                if (!prefs.contains(KEY_HOME_BG_MODE) && homepageBgUri.isNotBlank()) {
                    edit.putString(KEY_HOME_BG_MODE, HomeBackgroundMode.WALLPAPER.name)
                }
            }
            edit.apply()
        }

        if (needGlassModeMigration) {
            val edit = prefs.edit().putBoolean(KEY_GLASS_MODE_MIGRATION_DONE, true)
            if (!prefs.contains(KEY_GLASS_MODE)) {
                val migrated = if (isExistingInstall && prefs.getBoolean(KEY_GLOSSY_BLUR, true)) {
                    GlassMode.SUBTLE
                } else {
                    GlassMode.OFF
                }
                edit.putString(KEY_GLASS_MODE, migrated.name)
            }
            edit.apply()
        }

        if (needKeepScreenOnMigration) {
            val edit = prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON_MIGRATION_DONE, true)
            if (!isExistingInstall && !prefs.contains(KEY_KEEP_SCREEN_ON)) {
                edit.putBoolean(KEY_KEEP_SCREEN_ON, true)
            }
            edit.apply()
        }

        if (needHomeNoStandardMigration) {
            val edit = prefs.edit().putBoolean(KEY_HOME_LAYOUT_NO_STANDARD_DONE, true)
            val rawLayout = prefs.getString(KEY_HOMEPAGE_LAYOUT, null)
            if (rawLayout == null || rawLayout == "STANDARD") {
                edit.putString(KEY_HOMEPAGE_LAYOUT, HomepageLayout.COMPACT.name)
            }
            edit.apply()
        }

        if (needOnboardingMigration) {
            val edit = prefs.edit().putBoolean(KEY_ONBOARDING_MIGRATION_DONE, true)
            if (isExistingInstall) {
                if (!prefs.contains(KEY_ONBOARDING_DONE)) {
                    edit.putBoolean(KEY_ONBOARDING_DONE, true)
                }
                if (!prefs.contains(KEY_DEFAULT_BROWSER_PROMPT_SHOWN)) {
                    edit.putBoolean(KEY_DEFAULT_BROWSER_PROMPT_SHOWN, true)
                }
            }
            edit.apply()
        }

        if (needSingleSurfaceSyncMigration) {
            val edit = prefs.edit().putBoolean(KEY_SINGLE_SURFACE_SYNC_DONE, true)
            if (isExistingInstall) {
                val blurOff = prefs.contains(KEY_GLOSSY_BLUR) && !prefs.getBoolean(KEY_GLOSSY_BLUR, true)
                val barOff = bottomSearchBarStyle == SurfaceStyle.OPAQUE && glassBarMode == GlassBarMode.OFF
                if (blurOff || barOff) {
                    edit
                        .putString(KEY_BOTTOM_SEARCH_BAR_STYLE, SurfaceStyle.OPAQUE.name)
                        .putString(KEY_MENU_SHEET_STYLE, SurfaceStyle.OPAQUE.name)
                        .putString(KEY_TAB_BAR_STYLE, SurfaceStyle.OPAQUE.name)
                        .putString(KEY_TAB_SWITCHER_BG, TabSwitcherBgStyle.OPAQUE.name)
                        .putString(KEY_GLASS_BAR_MODE, GlassBarMode.OFF.name)
                        .putString(KEY_GLASS_MODE, GlassMode.OFF.name)
                        .putBoolean(KEY_GLOSSY_BLUR, false)
                }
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
            KEY_BAR_STYLE,
            KEY_CLEAR_ON_EXIT_MIGRATION_DONE,
            KEY_HOME_PRESET_MIGRATION_DONE,
            KEY_HOME_LAYOUT_NO_STANDARD_DONE,
            KEY_GLASS_MODE_MIGRATION_DONE,
            KEY_KEEP_SCREEN_ON_MIGRATION_DONE,
            KEY_ONBOARDING_DONE,
            KEY_ONBOARDING_MIGRATION_DONE,
            KEY_SINGLE_SURFACE_SYNC_DONE,
            KEY_DEFAULT_BROWSER_PROMPT_SHOWN
        )
        val hasPriorPrefs = prefs.all.keys.any { it !in migrationKeys }
        if (hasPriorPrefs) return true
        if (context.getDatabasePath("evo_browser.db").exists()) return true
        if (File(context.filesDir, "adblock_dynamic_hosts.txt").exists()) return true
        return File(context.filesDir, "tabs_session/session.json").exists()
    }

    var homepageLayout: HomepageLayout
        get() {
            val raw = prefs.getString(KEY_HOMEPAGE_LAYOUT, HomepageLayout.COMPACT.name)
            return HomepageLayout.entries.firstOrNull { it.name == raw } ?: HomepageLayout.COMPACT
        }
        set(value) = prefs.edit().putString(KEY_HOMEPAGE_LAYOUT, value.name).apply()

    var browserBarLayout: BrowserBarLayout
        get() {
            val raw = prefs.getString(KEY_BROWSER_BAR_LAYOUT, BrowserBarLayout.COMPACT.name)
            return BrowserBarLayout.entries.firstOrNull { it.name == raw } ?: BrowserBarLayout.COMPACT
        }
        set(value) = prefs.edit().putString(KEY_BROWSER_BAR_LAYOUT, value.name).apply()

    var toolbarPosition: BrowserBarLayout
        get() = browserBarLayout
        set(value) {
            browserBarLayout = value
        }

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

    var appRedirectMode: AppRedirectMode
        get() {
            val raw = prefs.getString(KEY_APP_REDIRECT_MODE, AppRedirectMode.MANUAL.name)
            return AppRedirectMode.entries.firstOrNull { it.name == raw } ?: AppRedirectMode.MANUAL
        }
        set(value) = prefs.edit().putString(KEY_APP_REDIRECT_MODE, value.name).apply()

    var secureDnsProvider: SecureDnsProvider
        get() {
            val raw = prefs.getString(KEY_SECURE_DNS_PROVIDER, SecureDnsProvider.SYSTEM.name)
            return SecureDnsProvider.entries.firstOrNull { it.name == raw } ?: SecureDnsProvider.SYSTEM
        }
        set(value) = prefs.edit().putString(KEY_SECURE_DNS_PROVIDER, value.name).apply()

    var secureDnsCustomUrl: String
        get() = prefs.getString(KEY_SECURE_DNS_CUSTOM_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SECURE_DNS_CUSTOM_URL, value.trim()).apply()

    fun isValidCustomDohUrl(raw: String): Boolean {
        val candidate = raw.trim()
        if (!candidate.startsWith("https://", ignoreCase = true)) return false
        return try {
            val uri = Uri.parse(candidate)
            val host = uri.host?.trim().orEmpty()
            host.isNotEmpty() && host.contains('.') && !host.contains(' ')
        } catch (_: Exception) {
            false
        }
    }

    fun activeSecureDnsEndpoint(): String? {
        return when (val p = secureDnsProvider) {
            SecureDnsProvider.SYSTEM -> null
            SecureDnsProvider.CUSTOM -> secureDnsCustomUrl.takeIf { isValidCustomDohUrl(it) }
            else -> p.dohUrl
        }
    }

    fun activeSecureDnsShortName(): String {
        val p = secureDnsProvider
        if (p == SecureDnsProvider.CUSTOM && !isValidCustomDohUrl(secureDnsCustomUrl)) {
            return SecureDnsProvider.SYSTEM.shortLabel
        }
        return p.shortLabel
    }

    var dataSaverEnabled: Boolean
        get() = prefs.getBoolean(KEY_DATA_SAVER, false)
        set(value) = prefs.edit().putBoolean(KEY_DATA_SAVER, value).apply()

    var swipeNavigationEnabled: Boolean
        get() = prefs.getBoolean(KEY_SWIPE_NAV, true)
        set(value) = prefs.edit().putBoolean(KEY_SWIPE_NAV, value).apply()

    var swapTabsAndMenu: Boolean
        get() = prefs.getBoolean(KEY_SWAP_TABS_AND_MENU, false)
        set(value) = prefs.edit().putBoolean(KEY_SWAP_TABS_AND_MENU, value).apply()

    var showToolbarLabels: Boolean
        get() = prefs.getBoolean(KEY_SHOW_TOOLBAR_LABELS, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_TOOLBAR_LABELS, value).apply()

    var showMenuSheetLabels: Boolean
        get() = prefs.getBoolean(KEY_SHOW_MENU_SHEET_LABELS, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_MENU_SHEET_LABELS, value).apply()

    var fontSizePercent: Int
        get() = prefs.getInt(KEY_FONT_SIZE_PERCENT, 100).coerceIn(80, 150)
        set(value) = prefs.edit().putInt(KEY_FONT_SIZE_PERCENT, value.coerceIn(80, 150)).apply()

    var homepageBgUri: String
        get() = prefs.getString(KEY_HOMEPAGE_BG_URI, "") ?: ""
        set(value) = prefs.edit().putString(KEY_HOMEPAGE_BG_URI, value).apply()

    var homepageBgVersion: Long
        get() = prefs.getLong(KEY_HOMEPAGE_BG_VERSION, 0L)
        set(value) = prefs.edit().putLong(KEY_HOMEPAGE_BG_VERSION, value).apply()

    var youtubeSearchMode: Boolean
        get() = prefs.getBoolean(KEY_YOUTUBE_SEARCH_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_YOUTUBE_SEARCH_MODE, value).apply()

    var showYoutubeSearchChip: Boolean
        get() = prefs.getBoolean(KEY_SHOW_YOUTUBE_CHIP, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SHOW_YOUTUBE_CHIP, value).apply()
            if (!value) youtubeSearchMode = false
        }

    var linkOpenInSourceGroup: Boolean
        get() = prefs.getBoolean(KEY_LINK_OPEN_IN_SOURCE_GROUP, true)
        set(value) = prefs.edit().putBoolean(KEY_LINK_OPEN_IN_SOURCE_GROUP, value).apply()

    var openExternalLinksInCustomTab: Boolean
        get() = prefs.getBoolean(KEY_OPEN_EXTERNAL_LINKS_IN_CUSTOM_TAB, false)
        set(value) = prefs.edit().putBoolean(KEY_OPEN_EXTERNAL_LINKS_IN_CUSTOM_TAB, value).apply()

    var liteModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_LITE_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_LITE_MODE, value).apply()

    var liteModeBatteryDismissed: Boolean
        get() = prefs.getBoolean(KEY_LITE_MODE_BATTERY_DISMISSED, false)
        set(value) = prefs.edit().putBoolean(KEY_LITE_MODE_BATTERY_DISMISSED, value).apply()

    var showStartPageDnsChip: Boolean
        get() = prefs.getBoolean(KEY_SHOW_START_PAGE_DNS_CHIP, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_START_PAGE_DNS_CHIP, value).apply()

    var showStartPageSearchBar: Boolean
        get() = prefs.getBoolean(KEY_SHOW_START_PAGE_SEARCH_BAR, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_START_PAGE_SEARCH_BAR, value).apply()

    var lastFilterUpdateAt: Long
        get() = prefs.getLong(KEY_LAST_FILTER_UPDATE, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_FILTER_UPDATE, value).apply()

    var wallpaperDimPercent: Int
        get() = prefs.getInt(KEY_WALLPAPER_DIM_PERCENT, 40).coerceIn(0, 85)
        set(value) = prefs.edit().putInt(KEY_WALLPAPER_DIM_PERCENT, value.coerceIn(0, 85)).apply()

    var wallpaperBlurRadius: Int
        get() = prefs.getInt(KEY_WALLPAPER_BLUR_RADIUS, 0).coerceIn(0, 24)
        set(value) = prefs.edit().putInt(KEY_WALLPAPER_BLUR_RADIUS, value.coerceIn(0, 24)).apply()

    suspend fun saveWallpaperFromUri(context: Context, uri: Uri): ImageImporter.ImportResult {
        val result = ImageImporter.importWallpaper(
            context = context,
            uri = uri,
            previousPath = homepageBgUri
        )
        if (result is ImageImporter.ImportResult.Success) {
            val nextVersion = maxOf(result.version, homepageBgVersion + 1L)
            prefs.edit()
                .putString(KEY_HOMEPAGE_BG_URI, result.filePath)
                .putLong(KEY_HOMEPAGE_BG_VERSION, nextVersion)
                .apply()
            return ImageImporter.ImportResult.Success(result.filePath, nextVersion)
        }
        return result
    }

    fun loadWallpaperBitmap(context: Context, maxEdgePx: Int): Bitmap? {
        val bgPath = homepageBgUri
        if (bgPath.isBlank() || !bgPath.startsWith("/")) return null
        val file = File(bgPath)
        if (!file.exists() || file.length() <= 0L) return null
        val target = maxEdgePx.coerceIn(720, 1440)
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while ((bounds.outWidth / sample) > target * 2 ||
                (bounds.outHeight / sample) > target * 2
            ) {
                sample *= 2
            }
            for (attempt in 0..2) {
                try {
                    val decoded = BitmapFactory.decodeFile(
                        file.absolutePath,
                        BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                    )
                    if (decoded != null) return decoded
                } catch (oom: OutOfMemoryError) {
                    LocalDebugLog.record(context, "Wallpaper.decode", oom)
                    sample *= 2
                    System.gc()
                }
            }
            null
        } catch (oom: OutOfMemoryError) {
            LocalDebugLog.record(context, "Wallpaper.load", oom)
            null
        } catch (e: Exception) {
            LocalDebugLog.record(context, "Wallpaper.load", e)
            null
        }
    }

    fun clearWallpaper(context: Context) {
        ImageImporter.deleteStoredWallpaperFiles(context, homepageBgUri)
        prefs.edit()
            .remove(KEY_HOMEPAGE_BG_URI)
            .putLong(KEY_HOMEPAGE_BG_VERSION, homepageBgVersion + 1L)
            .apply()
    }

    var homeHeaderMode: HomeHeaderMode
        get() {
            val raw = prefs.getString(KEY_HOME_HEADER_MODE, null)
            if (raw != null) {
                return HomeHeaderMode.entries.firstOrNull { it.name == raw } ?: HomeHeaderMode.LOGO
            }
            return if (homepageLayout == HomepageLayout.COMPACT) HomeHeaderMode.NONE else HomeHeaderMode.LOGO
        }
        set(value) = prefs.edit().putString(KEY_HOME_HEADER_MODE, value.name).apply()

    var homeTitleVisible: Boolean
        get() = prefs.getBoolean(KEY_HOME_TITLE_VISIBLE, true)
        set(value) = prefs.edit().putBoolean(KEY_HOME_TITLE_VISIBLE, value).apply()

    var homeCustomTitle: String
        get() = prefs.getString(KEY_HOME_CUSTOM_TITLE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_HOME_CUSTOM_TITLE, value.trim()).apply()

    var homeProfileAvatarPath: String
        get() = prefs.getString(KEY_HOME_PROFILE_AVATAR, "") ?: ""
        set(value) = prefs.edit().putString(KEY_HOME_PROFILE_AVATAR, value).apply()

    var homeProfileAvatarVersion: Long
        get() = prefs.getLong(KEY_HOME_PROFILE_AVATAR_VERSION, 0L)
        set(value) = prefs.edit().putLong(KEY_HOME_PROFILE_AVATAR_VERSION, value).apply()

    var homeProfileName: String
        get() = prefs.getString(KEY_HOME_PROFILE_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_HOME_PROFILE_NAME, value.trim()).apply()

    var homeProfileTagline: String
        get() = prefs.getString(KEY_HOME_PROFILE_TAGLINE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_HOME_PROFILE_TAGLINE, value.trim()).apply()

    var homeProfileGreetingEnabled: Boolean
        get() = prefs.getBoolean(KEY_HOME_PROFILE_GREETING, true)
        set(value) = prefs.edit().putBoolean(KEY_HOME_PROFILE_GREETING, value).apply()

    var homeProfilePosition: ProfilePosition
        get() {
            val raw = prefs.getString(KEY_HOME_PROFILE_POSITION, ProfilePosition.LEFT.name)
            return ProfilePosition.entries.firstOrNull { it.name == raw } ?: ProfilePosition.LEFT
        }
        set(value) = prefs.edit().putString(KEY_HOME_PROFILE_POSITION, value.name).apply()

    fun hasProfileConfigured(): Boolean {
        return homeProfileName.isNotBlank() ||
            homeProfileTagline.isNotBlank() ||
            (homeProfileAvatarPath.isNotBlank() && File(homeProfileAvatarPath).exists())
    }

    suspend fun saveProfileAvatarFromUri(context: Context, uri: Uri): ImageImporter.ImportResult {
        val result = ImageImporter.importAvatar(
            context = context,
            uri = uri,
            previousPath = homeProfileAvatarPath
        )
        if (result is ImageImporter.ImportResult.Success) {
            val nextVersion = maxOf(result.version, homeProfileAvatarVersion + 1L)
            prefs.edit()
                .putString(KEY_HOME_PROFILE_AVATAR, result.filePath)
                .putLong(KEY_HOME_PROFILE_AVATAR_VERSION, nextVersion)
                .apply()
            return ImageImporter.ImportResult.Success(result.filePath, nextVersion)
        }
        return result
    }

    fun clearProfile(context: Context) {
        ImageImporter.deleteStoredAvatarFiles(context, homeProfileAvatarPath)
        prefs.edit()
            .remove(KEY_HOME_PROFILE_AVATAR)
            .putLong(KEY_HOME_PROFILE_AVATAR_VERSION, homeProfileAvatarVersion + 1L)
            .remove(KEY_HOME_PROFILE_NAME)
            .remove(KEY_HOME_PROFILE_TAGLINE)
            .apply()
    }

    var homeSectionOrder: List<HomeSectionId>
        get() {
            val raw = prefs.getString(KEY_HOME_SECTION_ORDER, null)
            val defaults = HomeSectionId.entries.toList()
            if (raw.isNullOrBlank()) return defaults
            val parsed = raw.split(',').mapNotNull { name ->
                HomeSectionId.entries.firstOrNull { it.name == name.trim() }
            }.distinct().toMutableList()
            defaults.forEach { if (it !in parsed) parsed.add(it) }
            return parsed
        }
        set(value) {
            val full = value.distinct().toMutableList()
            HomeSectionId.entries.forEach { if (it !in full) full.add(it) }
            prefs.edit().putString(KEY_HOME_SECTION_ORDER, full.joinToString(",") { it.name }).apply()
        }

    fun isHomeSectionEnabled(id: HomeSectionId): Boolean {
        if (id == HomeSectionId.YOUTUBE_CHIP && !showYoutubeSearchChip) return false
        val hidden = prefs.getStringSet(KEY_HOME_HIDDEN_SECTIONS, null)
        if (hidden != null) return id.name !in hidden
        return when (homepageLayout) {
            HomepageLayout.MINIMAL -> id == HomeSectionId.SEARCH ||
                id == HomeSectionId.YOUTUBE_CHIP ||
                id == HomeSectionId.FAVORITES
            else -> true
        }
    }

    fun setHomeSectionEnabled(id: HomeSectionId, enabled: Boolean) {
        val current = (prefs.getStringSet(KEY_HOME_HIDDEN_SECTIONS, null)
            ?: defaultHiddenSectionsFor(homepageLayout)).toMutableSet()
        if (enabled) {
            current.remove(id.name)
            if (id == HomeSectionId.YOUTUBE_CHIP) {
                showYoutubeSearchChip = true
            }
        } else {
            current.add(id.name)
            if (id == HomeSectionId.YOUTUBE_CHIP) {
                showYoutubeSearchChip = false
            }
        }
        prefs.edit().putStringSet(KEY_HOME_HIDDEN_SECTIONS, current).apply()
    }

    private fun defaultHiddenSectionsFor(layout: HomepageLayout): Set<String> {
        return when (layout) {
            HomepageLayout.MINIMAL -> setOf(
                HomeSectionId.PRIVACY_REPORT.name,
                HomeSectionId.QUICK_BUTTONS.name,
                HomeSectionId.FREQUENTLY_VISITED.name
            )
            else -> emptySet()
        }
    }

    var homeSearchPosition: HomeSearchPosition
        get() {
            val raw = prefs.getString(KEY_HOME_SEARCH_POSITION, HomeSearchPosition.CENTER.name)
            return HomeSearchPosition.entries.firstOrNull { it.name == raw } ?: HomeSearchPosition.CENTER
        }
        set(value) = prefs.edit().putString(KEY_HOME_SEARCH_POSITION, value.name).apply()

    var homeFavoritesColumns: Int
        get() = prefs.getInt(KEY_HOME_FAV_COLS, 4).let { if (it == 5) 5 else 4 }
        set(value) = prefs.edit().putInt(KEY_HOME_FAV_COLS, if (value == 5) 5 else 4).apply()

    var homeFavoritesLabels: Boolean
        get() = prefs.getBoolean(KEY_HOME_FAV_LABELS, true)
        set(value) = prefs.edit().putBoolean(KEY_HOME_FAV_LABELS, value).apply()

    var homeFrequentCount: Int
        get() = prefs.getInt(KEY_HOME_FREQUENT_COUNT, 4).let {
            when {
                it <= 0 -> 0
                it >= 8 -> 8
                else -> 4
            }
        }
        set(value) {
            val clamped = when {
                value <= 0 -> 0
                value >= 8 -> 8
                else -> 4
            }
            prefs.edit().putInt(KEY_HOME_FREQUENT_COUNT, clamped).apply()
        }

    var dismissedFrequentHosts: Set<String>
        get() = profileDataPrefs().getStringSet(KEY_HOME_DISMISSED_FREQUENT, emptySet()) ?: emptySet()
        set(value) = profileDataPrefs().edit().putStringSet(KEY_HOME_DISMISSED_FREQUENT, value).apply()

    fun dismissFrequentHost(hostKey: String) {
        val cleaned = hostKey.trim().lowercase(Locale.US)
        if (cleaned.isBlank()) return
        val next = dismissedFrequentHosts.toMutableSet()
        next.add(cleaned)
        dismissedFrequentHosts = next
    }

    var homeBackgroundMode: HomeBackgroundMode
        get() {
            val raw = prefs.getString(KEY_HOME_BG_MODE, null)
            if (raw != null) {
                return HomeBackgroundMode.entries.firstOrNull { it.name == raw } ?: HomeBackgroundMode.AMBIENT
            }
            return if (homepageBgUri.isNotBlank()) HomeBackgroundMode.WALLPAPER else HomeBackgroundMode.AMBIENT
        }
        set(value) = prefs.edit().putString(KEY_HOME_BG_MODE, value.name).apply()

    var homeAmbientPreset: String
        get() = prefs.getString(KEY_HOME_AMBIENT_PRESET, null)
            ?: com.evo.evorez.ui.AmbientPresetRegistry.DEFAULT_ID
        set(value) = prefs.edit().putString(KEY_HOME_AMBIENT_PRESET, value).apply()

    // Reserved for future Ambient animation step; unused in Step 2.
    var homeAmbientAnimated: Boolean
        get() = prefs.getBoolean(KEY_HOME_AMBIENT_ANIMATED, false)
        set(value) = prefs.edit().putBoolean(KEY_HOME_AMBIENT_ANIMATED, value).apply()

    fun applyHomepagePreset(preset: HomepageLayout) {
        if (preset == HomepageLayout.CUSTOM) {
            homepageLayout = HomepageLayout.CUSTOM
            return
        }
        val hidden = defaultHiddenSectionsFor(preset)
        val header = if (preset == HomepageLayout.COMPACT) HomeHeaderMode.NONE else HomeHeaderMode.LOGO
        prefs.edit()
            .putString(KEY_HOMEPAGE_LAYOUT, preset.name)
            .putString(KEY_HOME_HEADER_MODE, header.name)
            .putBoolean(KEY_HOME_TITLE_VISIBLE, true)
            .putString(KEY_HOME_SEARCH_POSITION, HomeSearchPosition.CENTER.name)
            .putString(KEY_HOME_SECTION_ORDER, HomeSectionId.entries.joinToString(",") { it.name })
            .putStringSet(KEY_HOME_HIDDEN_SECTIONS, hidden)
            .putInt(KEY_HOME_FAV_COLS, 4)
            .putBoolean(KEY_HOME_FAV_LABELS, true)
            .putInt(KEY_HOME_FREQUENT_COUNT, if (preset == HomepageLayout.MINIMAL) 0 else 4)
            .apply()
    }

    fun markHomepageCustomized() {
        if (homepageLayout != HomepageLayout.CUSTOM) {
            homepageLayout = HomepageLayout.CUSTOM
        }
    }

    fun resetStartPage(context: Context) {
        clearWallpaper(context)
        clearProfile(context)
        showYoutubeSearchChip = true
        showStartPageDnsChip = true
        applyHomepagePreset(HomepageLayout.COMPACT)
        prefs.edit()
            .remove(KEY_HOME_CUSTOM_TITLE)
            .remove(KEY_HOME_PROFILE_GREETING)
            .putString(KEY_HOME_PROFILE_POSITION, ProfilePosition.LEFT.name)
            .remove(KEY_HOME_DISMISSED_FREQUENT)
            .putString(KEY_HOME_BG_MODE, HomeBackgroundMode.AMBIENT.name)
            .putInt(KEY_WALLPAPER_DIM_PERCENT, 40)
            .putInt(KEY_WALLPAPER_BLUR_RADIUS, 0)
            .apply()
    }

    fun isSiteShieldsEnabled(host: String?): Boolean {
        if (host.isNullOrBlank()) return adBlockEnabled
        val disabled = profileDataPrefs().getStringSet(KEY_DISABLED_SHIELD_HOSTS, emptySet()) ?: emptySet()
        return adBlockEnabled && !disabled.contains(host.lowercase())
    }

    fun setSiteShieldsEnabled(host: String, enabled: Boolean) {
        val sp = profileDataPrefs()
        val current = (sp.getStringSet(KEY_DISABLED_SHIELD_HOSTS, emptySet()) ?: emptySet()).toMutableSet()
        val lower = host.lowercase(Locale.US)
        if (enabled) {
            current.remove(lower)
        } else {
            current.add(lower)
        }
        sp.edit().putStringSet(KEY_DISABLED_SHIELD_HOSTS, current).apply()
    }

    fun clearAllSitePermissionOverrides(
        profileId: String = com.evo.evorez.profiles.ProfileManager.getActiveProfileId(appContext)
    ) {
        profileDataPrefs(profileId).edit()
            .remove(KEY_DISABLED_SHIELD_HOSTS)
            .remove(KEY_AUTO_FS_EXCLUDED_HOSTS)
            .apply()
    }

    var keepSignedInEnabled: Boolean
        get() = profileDataPrefs().getBoolean(KEY_KEEP_SIGNED_IN_ENABLED, true)
        set(value) = profileDataPrefs().edit().putBoolean(KEY_KEEP_SIGNED_IN_ENABLED, value).apply()

    var keepSignedInHosts: Set<String>
        get() {
            val sp = profileDataPrefs()
            if (!sp.getBoolean(KEY_KEEP_SIGNED_IN_HOSTS_INIT, false)) {
                return DEFAULT_KEEP_SIGNED_IN_HOSTS
            }
            val raw = sp.getStringSet(KEY_KEEP_SIGNED_IN_HOSTS, emptySet()) ?: emptySet()
            return raw.mapNotNull { normalizeHostRule(it) }.toSet()
        }
        set(value) {
            val cleaned = value.mapNotNull { normalizeHostRule(it) }.toSet()
            profileDataPrefs().edit()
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

    var appFont: AppFont
        get() {
            val raw = prefs.getString(KEY_APP_FONT, AppFont.SYSTEM_DEFAULT.name)
            return AppFont.entries.firstOrNull { it.name == raw } ?: AppFont.SYSTEM_DEFAULT
        }
        set(value) = prefs.edit().putString(KEY_APP_FONT, value.name).apply()

    var customFontPath: String
        get() = prefs.getString(KEY_CUSTOM_FONT_PATH, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CUSTOM_FONT_PATH, value).apply()

    var customFontName: String
        get() = prefs.getString(KEY_CUSTOM_FONT_NAME, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CUSTOM_FONT_NAME, value).apply()

    fun resetAppFont(context: Context) {
        val currentPath = customFontPath
        if (currentPath.isNotBlank()) {
            try {
                File(currentPath).delete()
            } catch (_: Exception) {
            }
        }
        val defaultFile = File(File(context.filesDir, "fonts"), "custom_app_font.ttf")
        if (defaultFile.exists()) {
            try {
                defaultFile.delete()
            } catch (_: Exception) {
            }
        }
        prefs.edit()
            .putString(KEY_APP_FONT, AppFont.SYSTEM_DEFAULT.name)
            .remove(KEY_CUSTOM_FONT_PATH)
            .remove(KEY_CUSTOM_FONT_NAME)
            .apply()
    }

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
            val raw = profileDataPrefs().getStringSet(KEY_AUTO_FS_EXCLUDED_HOSTS, emptySet()) ?: emptySet()
            return raw.mapNotNull { normalizeHostRule(it) }.toSet()
        }
        set(value) {
            val cleaned = value.mapNotNull { normalizeHostRule(it) }.toSet()
            profileDataPrefs().edit().putStringSet(KEY_AUTO_FS_EXCLUDED_HOSTS, cleaned).apply()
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

    var persistentFullscreenDomains: Set<String>
        get() {
            val raw = profileDataPrefs().getStringSet(KEY_PERSISTENT_FULLSCREEN_DOMAINS, emptySet()) ?: emptySet()
            return raw.mapNotNull { normalizeFullscreenDomain(it) }.toSet()
        }
        set(value) {
            val cleaned = value.mapNotNull { normalizeFullscreenDomain(it) }.toSet()
            profileDataPrefs().edit().putStringSet(KEY_PERSISTENT_FULLSCREEN_DOMAINS, cleaned).apply()
        }

    fun addFullscreenDomain(hostOrUrl: String?): Boolean {
        val normalized = normalizeFullscreenDomain(hostOrUrl) ?: return false
        val updated = persistentFullscreenDomains.toMutableSet()
        val added = updated.add(normalized)
        persistentFullscreenDomains = updated
        return added
    }

    fun removeFullscreenDomain(hostOrUrl: String?): Boolean {
        val normalized = normalizeFullscreenDomain(hostOrUrl) ?: return false
        val updated = persistentFullscreenDomains.toMutableSet()
        val removed = updated.remove(normalized)
        persistentFullscreenDomains = updated
        return removed
    }

    fun isDomainFullscreen(hostOrUrl: String?): Boolean {
        val normalized = normalizeFullscreenDomain(hostOrUrl) ?: return false
        return persistentFullscreenDomains.contains(normalized)
    }

    fun isFullscreenEligibleUrl(url: String?): Boolean {
        val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val lower = raw.lowercase(Locale.US)
        if (lower.startsWith("evo:") || lower.startsWith("about:")) return false
        return try {
            val uri = Uri.parse(raw)
            val scheme = uri.scheme?.lowercase(Locale.US)
            if (scheme != null && scheme != "http" && scheme != "https") {
                return false
            }
            normalizeFullscreenDomain(raw) != null
        } catch (_: Exception) {
            false
        }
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

    fun toggleLightDarkTheme(currentUiDark: Boolean): ThemeMode {
        val next = if (currentUiDark) ThemeMode.LIGHT else ThemeMode.DARK
        themeMode = next
        applyTheme()
        return next
    }

    companion object {
        const val KEY_IMMERSIVE_MODE = "immersive_mode"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_ONBOARDING_MIGRATION_DONE = "onboarding_migration_done"
        private const val KEY_DEFAULT_BROWSER_PROMPT_SHOWN = "default_browser_prompt_shown"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_KEEP_SCREEN_ON_MIGRATION_DONE = "keep_screen_on_migration_done"
        private const val KEY_APK_INSTALL_WARNING_ACKED = "apk_install_warning_acked"
        private const val KEY_GLOSSY_BLUR = "glossy_blur_enabled"
        private const val KEY_GLASS_MODE = "glass_mode"
        private const val KEY_GLASS_MODE_MIGRATION_DONE = "glass_mode_migration_done"
        private const val KEY_GLASS_TINT_MODE = "glass_tint_mode"
        private const val KEY_GLASS_BAR_MODE = "glass_bar_mode"
        private const val KEY_MENU_SHEET_STYLE = "menu_sheet_surface_style"
        private const val KEY_BOTTOM_SEARCH_BAR_STYLE = "bottom_search_bar_surface_style"
        private const val KEY_AUTOFILL_PASSWORDS = "autofill_passwords_enabled"
        const val KEY_AUTO_MINIMIZE_TOOLBAR_IDLE = "auto_minimize_toolbar_idle"
        const val KEY_OPAQUE_RIM_GLOW_ENABLED = "opaque_rim_glow_enabled"
        const val KEY_EVO_BLUR_TRANSPARENCY = "evo_blur_transparency"
        const val KEY_TAB_BAR_PLACEMENT = "tab_bar_placement"
        const val KEY_TAB_BAR_STYLE = "tab_bar_style"
        const val KEY_TAB_BAR_PROGRESS_STYLE = "tab_bar_progress_style"
        const val KEY_TAB_BAR_DOCKED = "tab_bar_docked"
        const val KEY_TAB_BAR_DOCK_EDGE = "tab_bar_dock_edge"

        val DEFAULT_SHEET_MAIN_ORDER: List<SheetTileId> = listOf(
            SheetTileId.TOOLS,
            SheetTileId.NEW_TAB,
            SheetTileId.PRIVATE_TAB,
            SheetTileId.SHIELDS,
            SheetTileId.ADD_BOOKMARK,
            SheetTileId.ADD_TO_HOME,
            SheetTileId.DESKTOP_SITE,
            SheetTileId.FIND_IN_PAGE,
            SheetTileId.READER,
            SheetTileId.SETTINGS,
            SheetTileId.TRANSLATE,
            SheetTileId.POPUP_VIDEO,
            SheetTileId.SCREENSHOT,
            SheetTileId.VIEW_SOURCE,
            SheetTileId.AUTO_FULLSCREEN_SITE,
            SheetTileId.BLOCK_IMAGES,
            SheetTileId.CLEAR_DATA
        )

        val DEFAULT_SHEET_TOOLS_ITEMS: List<SheetTileId> = listOf(
            SheetTileId.PROFILES,
            SheetTileId.BOOKMARKS,
            SheetTileId.HISTORY,
            SheetTileId.DOWNLOADS,
            SheetTileId.SAVED_PASSWORDS,
            SheetTileId.SITE_SETTINGS,
            SheetTileId.SECURE_DNS,
            SheetTileId.CUSTOMIZE_START_PAGE,
            SheetTileId.THEME_TOGGLE
        )
        private const val KEY_SHEET_MAIN_ORDER = "sheet_main_order_v1"
        private const val KEY_SHEET_TOOLS_ITEMS = "sheet_tools_folder_v1"
        const val KEY_TAB_SWITCHER_BG = "tab_switcher_bg"
        private const val KEY_BAR_PLACEMENT_MODE = "bar_placement_mode"
        private const val KEY_BAR_PLACEMENT_MIGRATION_DONE = "bar_placement_migration_done"
        private const val KEY_SINGLE_SURFACE_SYNC_DONE = "single_surface_sync_done"
        const val KEY_BAR_STYLE = "bar_style"
        private const val KEY_SCROLL_TOOLBAR_MODE = "scroll_toolbar_mode"
        private const val KEY_POPUP_VIDEO_MODE = "popup_video_mode"
        private const val KEY_BACKGROUND_AUDIO_ENABLED = "media_background_audio"
        private const val KEY_MINIMIZE_VIDEO_PIP_ENABLED = "media_minimize_video_pip"
        private const val KEY_THEME_MODE = "theme_mode"
        const val KEY_SURFACE_LOOK = "surface_look"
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
        private const val KEY_DL_MODE = "dl_mode"
        private const val KEY_DL_FAST_MAX_CONNECTIONS = "dl_fast_max_connections"
        private const val KEY_DL_ADAPTIVE_FALLBACK = "dl_adaptive_fallback"
        private const val KEY_DL_MAX_RETRIES = "dl_max_retries"
        private const val KEY_DL_MAX_CONCURRENT = "dl_max_concurrent"
        private const val KEY_DL_MIN_CONCURRENT = "dl_min_concurrent"
        private const val KEY_DL_DUPLICATE_ACTION = "dl_duplicate_action"
        private const val KEY_DL_BATTERY_SAVER_CAP = "dl_battery_saver_cap"
        const val RETRY_INFINITE = -1
        val RETRY_STOPS = intArrayOf(1, 3, 5, 10, 25, 100, RETRY_INFINITE)

        fun normalizeDownloadMaxRetries(value: Int): Int {
            if (value == RETRY_INFINITE || value < 0 || value >= 1000) return RETRY_INFINITE
            val finiteStops = intArrayOf(1, 3, 5, 10, 25, 100)
            return finiteStops.minByOrNull { kotlin.math.abs(it - value) } ?: 10
        }
        private const val KEY_SEARCH_ENGINE = "search_engine"
        private const val KEY_SEARCH_ENGINE_MIGRATION_DONE = "search_engine_migration_done"
        private const val KEY_HOMEPAGE_LAYOUT = "homepage_layout"
        private const val KEY_HOME_PRESET_MIGRATION_DONE = "home_preset_migration_done"
        private const val KEY_HOME_LAYOUT_NO_STANDARD_DONE = "home_layout_no_standard_done"
        private const val KEY_HOME_HEADER_MODE = "home_header_mode"
        private const val KEY_HOME_TITLE_VISIBLE = "home_title_visible"
        private const val KEY_HOME_CUSTOM_TITLE = "home_custom_title"
        private const val KEY_HOME_PROFILE_AVATAR = "home_profile_avatar"
        private const val KEY_HOME_PROFILE_AVATAR_VERSION = "home_profile_avatar_version"
        private const val KEY_HOME_PROFILE_NAME = "home_profile_name"
        private const val KEY_HOME_PROFILE_TAGLINE = "home_profile_tagline"
        private const val KEY_HOME_PROFILE_GREETING = "home_profile_greeting"
        private const val KEY_HOME_PROFILE_POSITION = "home_profile_position"
        private const val KEY_HOME_SECTION_ORDER = "home_section_order"
        private const val KEY_HOME_HIDDEN_SECTIONS = "home_hidden_sections"
        private const val KEY_HOME_SEARCH_POSITION = "home_search_position"
        private const val KEY_HOME_FAV_COLS = "home_fav_cols"
        private const val KEY_HOME_FAV_LABELS = "home_fav_labels"
        private const val KEY_HOME_FREQUENT_COUNT = "home_frequent_count"
        private const val KEY_HOME_DISMISSED_FREQUENT = "home_dismissed_frequent"
        const val KEY_HOME_BG_MODE = "home_bg_mode"
        const val KEY_HOME_AMBIENT_PRESET = "home_ambient_preset"
        const val KEY_HOME_AMBIENT_ANIMATED = "home_ambient_animated"
        const val KEY_BROWSER_BAR_LAYOUT = "browser_bar_layout"
        const val KEY_SWAP_TABS_AND_MENU = "swap_tabs_and_menu"
        const val KEY_SHOW_TOOLBAR_LABELS = "show_toolbar_labels"
        const val KEY_SHOW_MENU_SHEET_LABELS = "show_menu_sheet_labels"
        private const val KEY_COOKIE_POLICY = "cookie_policy"
        private const val KEY_HTTPS_UPGRADE = "https_upgrade"
        private const val KEY_HTTPS_ONLY = "https_only_mode"
        private const val KEY_APP_REDIRECT_MODE = "app_redirect_mode"
        const val KEY_SECURE_DNS_PROVIDER = "secure_dns_provider"
        const val KEY_SECURE_DNS_CUSTOM_URL = "secure_dns_custom_url"
        private const val KEY_DATA_SAVER = "data_saver"
        private const val KEY_SWIPE_NAV = "swipe_nav_enabled"
        private const val KEY_FONT_SIZE_PERCENT = "font_size_percent"
        const val KEY_HOMEPAGE_BG_URI = "homepage_bg_uri"
        const val KEY_HOMEPAGE_BG_VERSION = "homepage_bg_version"
        const val KEY_WALLPAPER_DIM_PERCENT = "wallpaper_dim_percent"
        const val KEY_WALLPAPER_BLUR_RADIUS = "wallpaper_blur_radius"
        private const val KEY_YOUTUBE_SEARCH_MODE = "youtube_search_mode"
        private const val KEY_SHOW_YOUTUBE_CHIP = "show_youtube_search_chip"
        private const val KEY_LINK_OPEN_IN_SOURCE_GROUP = "link_open_in_source_group"
        private const val KEY_OPEN_EXTERNAL_LINKS_IN_CUSTOM_TAB = "open_external_links_in_custom_tab"
        const val KEY_LITE_MODE = "lite_mode_enabled"
        private const val KEY_LITE_MODE_BATTERY_DISMISSED = "lite_mode_battery_dismissed"
        const val KEY_SHOW_START_PAGE_DNS_CHIP = "show_start_page_dns_chip"
        const val KEY_SHOW_START_PAGE_SEARCH_BAR = "show_start_page_search_bar"
        private const val KEY_LAST_FILTER_UPDATE = "last_filter_update_at"
        private const val KEY_DISABLED_SHIELD_HOSTS = "disabled_shield_hosts"
        private const val KEY_AUTO_FULLSCREEN_ENABLED = "auto_fullscreen_app_mode_enabled"
        private const val KEY_AUTO_FS_ALLOWLIST = "auto_fullscreen_allowlist"
        private const val KEY_AUTO_FS_ALLOWLIST_INIT = "auto_fullscreen_allowlist_init"
        private const val KEY_AUTO_FS_EXCLUDED_HOSTS = "auto_fullscreen_excluded_hosts"
        private const val KEY_PERSISTENT_FULLSCREEN_DOMAINS = "persistent_fullscreen_domains"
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
        const val KEY_APP_FONT = "app_font"
        const val KEY_CUSTOM_FONT_PATH = "custom_font_path"
        const val KEY_CUSTOM_FONT_NAME = "custom_font_name"

        const val KEY_CHROME_SCALE_PERCENT = "chrome_scale_percent"
        const val KEY_ADDR_BAR_HEIGHT_DP = "addr_bar_height_dp"
        const val KEY_ADDR_BAR_WIDTH_PERCENT = "addr_bar_width_percent"
        const val KEY_ADDR_URL_TEXT_SP = "addr_url_text_sp"
        const val KEY_ADDR_ICON_SIZE_DP = "addr_icon_size_dp"
        const val KEY_ADDR_CORNER_RADIUS_DP = "addr_corner_radius_dp"
        const val KEY_ADDR_H_PADDING_DP = "addr_h_padding_dp"
        const val KEY_ADDR_ELEMENT_SPACING_DP = "addr_element_spacing_dp"
        const val KEY_TOOLBAR_HEIGHT_DP = "toolbar_height_dp"
        const val KEY_TOOLBAR_NAV_ICON_DP = "toolbar_nav_icon_dp"
        const val KEY_TOOLBAR_BUTTON_SPACING_DP = "toolbar_button_spacing_dp"
        const val KEY_TOOLBAR_H_PADDING_DP = "toolbar_h_padding_dp"
        const val KEY_TOOLBAR_V_PADDING_DP = "toolbar_v_padding_dp"
        const val KEY_TOOLBAR_CORNER_RADIUS_DP = "toolbar_corner_radius_dp"
        const val KEY_ICON_SIZE_TABS_DP = "icon_size_tabs_dp"
        const val KEY_ICON_SIZE_SHARE_DP = "icon_size_share_dp"
        const val KEY_ICON_SIZE_SHIELD_DP = "icon_size_shield_dp"
        const val KEY_ICON_SIZE_RELOAD_DP = "icon_size_reload_dp"
        const val KEY_ICON_SIZE_MENU_DP = "icon_size_menu_dp"
        const val KEY_ICON_SIZE_LOCK_DP = "icon_size_lock_dp"

        const val DEFAULT_CHROME_SCALE_PERCENT = 100
        const val DEFAULT_ADDR_BAR_HEIGHT_DP = 42
        const val DEFAULT_ADDR_BAR_WIDTH_PERCENT = 100
        const val DEFAULT_ADDR_URL_TEXT_SP = 13.5f
        const val DEFAULT_ADDR_ICON_SIZE_DP = 19
        const val DEFAULT_ADDR_CORNER_RADIUS_DP = 21
        const val DEFAULT_ADDR_H_PADDING_DP = 4
        const val DEFAULT_ADDR_ELEMENT_SPACING_DP = 2
        const val DEFAULT_TOOLBAR_HEIGHT_DP = 42
        const val DEFAULT_TOOLBAR_NAV_ICON_DP = 20
        const val DEFAULT_TOOLBAR_BUTTON_SPACING_DP = 0
        const val DEFAULT_TOOLBAR_H_PADDING_DP = 14
        const val DEFAULT_TOOLBAR_V_PADDING_DP = 4
        const val DEFAULT_TOOLBAR_CORNER_RADIUS_DP = 21

        val CHROME_CUSTOMIZATION_KEYS: Set<String> = setOf(
            KEY_CHROME_SCALE_PERCENT,
            KEY_ADDR_BAR_HEIGHT_DP,
            KEY_ADDR_BAR_WIDTH_PERCENT,
            KEY_ADDR_URL_TEXT_SP,
            KEY_ADDR_ICON_SIZE_DP,
            KEY_ADDR_CORNER_RADIUS_DP,
            KEY_ADDR_H_PADDING_DP,
            KEY_ADDR_ELEMENT_SPACING_DP,
            KEY_TOOLBAR_HEIGHT_DP,
            KEY_TOOLBAR_NAV_ICON_DP,
            KEY_TOOLBAR_BUTTON_SPACING_DP,
            KEY_TOOLBAR_H_PADDING_DP,
            KEY_TOOLBAR_V_PADDING_DP,
            KEY_TOOLBAR_CORNER_RADIUS_DP,
            KEY_ICON_SIZE_TABS_DP,
            KEY_ICON_SIZE_SHARE_DP,
            KEY_ICON_SIZE_SHIELD_DP,
            KEY_ICON_SIZE_RELOAD_DP,
            KEY_ICON_SIZE_MENU_DP,
            KEY_ICON_SIZE_LOCK_DP
        )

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

        fun normalizeFullscreenDomain(rawHostOrUrl: String?): String? {
            val raw = rawHostOrUrl?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: return null
            if (raw.startsWith("evo:") || raw.startsWith("about:")) return null
            var candidate = if (raw.contains("://")) {
                try {
                    val uri = Uri.parse(raw)
                    val scheme = uri.scheme?.lowercase(Locale.US)
                    if (scheme != null && scheme != "http" && scheme != "https") {
                        return null
                    }
                    uri.host?.lowercase(Locale.US).orEmpty()
                } catch (_: Exception) {
                    ""
                }
            } else {
                raw.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
            }
            candidate = candidate.trim('.')
            if (candidate.isEmpty() || candidate.contains(' ')) return null
            while (true) {
                val stripped = when {
                    candidate.startsWith("www.") -> candidate.removePrefix("www.")
                    candidate.startsWith("m.") -> candidate.removePrefix("m.")
                    else -> null
                }
                if (stripped != null && stripped.contains('.')) {
                    candidate = stripped
                } else {
                    break
                }
            }
            candidate = candidate.trim('.')
            return candidate.takeIf { it.isNotEmpty() }
        }
    }
}
