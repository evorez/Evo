package com.evo.evorez.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import com.evo.evorez.PrefsManager
import kotlin.math.roundToInt

/**
 * Central visual design tokens for Evo's Classic and Liquid Glass surface looks.
 *
 * All Liquid Glass scrim + text tokens are WCAG 2.1 AA verified (>= 4.5:1 for both primary and
 * secondary text across worst-case backdrops; see scripts/verify_liquid_glass_wcag.py).
 * Blur-dependent surfaces always gate behind [EvoGlassHelper.isBlurAllowed] and fall back to
 * alpha 242 solid scrims when blur is unavailable (Lite Mode, Battery Saver, API < 31, low-RAM).
 */
object EvoThemeTokens {

    const val RIM_WIDTH_DP = 0.75f
    const val BLUR_SCRIM_ALPHA = 214
    const val LIGHT_INCOGNITO_BLUR_ALPHA = 230
    const val DARK_INCOGNITO_BLUR_ALPHA = 228
    const val FALLBACK_SCRIM_ALPHA = 242
    const val LIVE_GLASS_TINT_ALPHA = 64 // 25% tint -> 75% optical glass transparency

    // ── Project Obsidian tokens (Red × Obsidian) ──────────────────────
    // Single source of truth lives in ObsidianTheme; mirrored here for
    // zero-coupling access from legacy UI code.
    const val OBSIDIAN_PURE = 0xFF09090B.toInt()       // #09090B
    const val OBSIDIAN_GRAPHITE = 0xFF121214.toInt()   // #121214
    const val OBSIDIAN_ELEVATED = 0xFF1C1C20.toInt()   // #1C1C20
    const val OBSIDIAN_CRIMSON = 0xFFFF1744.toInt()    // #FF1744
    const val OBSIDIAN_TEXT_PRIMARY = 0xFFF5F5F5.toInt()   // #F5F5F5
    const val OBSIDIAN_TEXT_SECONDARY = 0xFFA1A1AA.toInt() // #A1A1AA

    fun isObsidian(prefs: PrefsManager): Boolean =
        prefs.accentTheme == PrefsManager.AccentTheme.OBSIDIAN_CRIMSON

    /** Obsidian surface for dark chrome. Pure AMOLED black for backgrounds. */
    fun obsidianSurface(isDark: Boolean): Int =
        if (isDark) OBSIDIAN_PURE else Color.WHITE

    fun obsidianElevated(isDark: Boolean): Int =
        if (isDark) OBSIDIAN_GRAPHITE else Color.parseColor("#F2F2F7")

    data class GlassSurfacePalette(
        val scrimColor: Int,
        val liveTintColor: Int,
        val sheetLiveTintColor: Int,
        val rimColor: Int,
        val specularTopColor: Int,
        val specularBottomColor: Int,
        val innerDepthRimColor: Int,
        val rimWidthDp: Float,
        val primaryTextColor: Int,
        val secondaryTextColor: Int,
        val blurAllowed: Boolean
    )

    fun isLiquidGlassMenuSheets(prefs: PrefsManager): Boolean =
        !prefs.liteModeEnabled &&
            prefs.menuSheetStyle == PrefsManager.SurfaceStyle.LIQUID_GLASS

    fun isLiquidGlassSearchBar(prefs: PrefsManager): Boolean =
        !prefs.liteModeEnabled && (
            prefs.bottomSearchBarStyle == PrefsManager.SurfaceStyle.LIQUID_GLASS ||
                prefs.glassBarMode == PrefsManager.GlassBarMode.LIQUID_GLASS
            )

    fun isLiquidGlassTabBar(prefs: PrefsManager): Boolean =
        !prefs.liteModeEnabled &&
            prefs.tabBarStyle == PrefsManager.SurfaceStyle.LIQUID_GLASS

    fun isLiquidGlassTabSwitcher(prefs: PrefsManager): Boolean =
        !prefs.liteModeEnabled &&
            prefs.tabSwitcherBgStyle == PrefsManager.TabSwitcherBgStyle.LIQUID_GLASS

    fun isLiquidGlass(prefs: PrefsManager): Boolean =
        !prefs.liteModeEnabled && (
            isLiquidGlassMenuSheets(prefs) ||
                isLiquidGlassSearchBar(prefs) ||
                isLiquidGlassTabBar(prefs) ||
                isLiquidGlassTabSwitcher(prefs)
            )

    fun rimColor(isDark: Boolean): Int =
        if (isDark) Color.argb(0x38, 255, 255, 255) else Color.argb(0x6E, 255, 255, 255)

    fun makeMenuSheetNeutralScrimDrawable(isDark: Boolean): Drawable =
        ColorDrawable(EvoGlassHelper.overlayColor(isDark, isIncognito = false))

    fun blurTintAlpha(prefs: PrefsManager): Int {
        val t = prefs.evoBlurTransparency.coerceIn(0, 100) / 100f
        return (195f - t * 181f).roundToInt().coerceIn(14, 195)
    }

    fun tintedOpaqueFill(baseColor: Int, accentColor: Int, isDark: Boolean): Int {
        val ratio = if (isDark) 0.24f else 0.14f
        val r = (Color.red(baseColor) * (1f - ratio) + Color.red(accentColor) * ratio).roundToInt().coerceIn(0, 255)
        val g = (Color.green(baseColor) * (1f - ratio) + Color.green(accentColor) * ratio).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(baseColor) * (1f - ratio) + Color.blue(accentColor) * ratio).roundToInt().coerceIn(0, 255)
        return Color.argb(255, r, g, b)
    }

    fun tintedOpaqueStroke(accentColor: Int, isDark: Boolean): Int =
        Color.argb(if (isDark) 78 else 64, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))

    fun glassSurface(
        context: Context,
        prefs: PrefsManager,
        isDark: Boolean,
        isIncognito: Boolean = false
    ): GlassSurfacePalette {
        val blurAllowed = EvoGlassHelper.isBlurAllowed(context, prefs)
        val glowEnabled = prefs.opaqueRimGlowEnabled
        val tintAlpha = blurTintAlpha(prefs)
        val rim = rimColor(isDark)
        val specTop = if (!glowEnabled) {
            Color.TRANSPARENT
        } else if (isDark) {
            Color.argb(140, 255, 255, 255)
        } else {
            Color.argb(245, 255, 255, 255)
        }
        val specBottom = if (!glowEnabled) {
            Color.TRANSPARENT
        } else if (isDark) {
            Color.argb(74, 255, 255, 255)
        } else {
            Color.argb(190, 255, 255, 255)
        }
        val innerDepth = if (!glowEnabled) {
            Color.TRANSPARENT
        } else if (isDark) {
            Color.argb(48, 0, 0, 0)
        } else {
            Color.argb(115, 255, 255, 255)
        }
        return when {
            isIncognito && isDark -> GlassSurfacePalette(
                scrimColor = Color.argb(
                    if (blurAllowed) DARK_INCOGNITO_BLUR_ALPHA else FALLBACK_SCRIM_ALPHA,
                    0x1A, 0x14, 0x2A
                ),
                liveTintColor = Color.argb(tintAlpha, 0x1D, 0x16, 0x30),
                sheetLiveTintColor = Color.argb(tintAlpha, 0x1C, 0x15, 0x2E),
                rimColor = rim,
                specularTopColor = specTop,
                specularBottomColor = specBottom,
                innerDepthRimColor = innerDepth,
                rimWidthDp = RIM_WIDTH_DP,
                primaryTextColor = Color.WHITE,
                secondaryTextColor = Color.rgb(0xCE, 0xC6, 0xE0),
                blurAllowed = blurAllowed
            )
            isIncognito && !isDark -> GlassSurfacePalette(
                scrimColor = Color.argb(
                    if (blurAllowed) LIGHT_INCOGNITO_BLUR_ALPHA else FALLBACK_SCRIM_ALPHA,
                    0xEE, 0xEC, 0xF8
                ),
                liveTintColor = Color.argb(tintAlpha, 0xEE, 0xEA, 0xFA),
                sheetLiveTintColor = Color.argb(tintAlpha, 0xEE, 0xEC, 0xF8),
                rimColor = rim,
                specularTopColor = specTop,
                specularBottomColor = specBottom,
                innerDepthRimColor = innerDepth,
                rimWidthDp = RIM_WIDTH_DP,
                primaryTextColor = Color.BLACK,
                secondaryTextColor = Color.rgb(0x44, 0x42, 0x50),
                blurAllowed = blurAllowed
            )
            isDark -> GlassSurfacePalette(
                scrimColor = if (blurAllowed) {
                    Color.argb(BLUR_SCRIM_ALPHA, 0x18, 0x18, 0x1C)
                } else {
                    Color.argb(FALLBACK_SCRIM_ALPHA, 0x1C, 0x1C, 0x1E)
                },
                liveTintColor = Color.argb(tintAlpha, 0x16, 0x16, 0x1C),
                sheetLiveTintColor = Color.argb(tintAlpha, 0x18, 0x18, 0x1E),
                rimColor = rim,
                specularTopColor = specTop,
                specularBottomColor = specBottom,
                innerDepthRimColor = innerDepth,
                rimWidthDp = RIM_WIDTH_DP,
                primaryTextColor = Color.WHITE,
                secondaryTextColor = Color.rgb(0xC7, 0xC7, 0xCC),
                blurAllowed = blurAllowed
            )
            else -> GlassSurfacePalette(
                scrimColor = Color.argb(
                    if (blurAllowed) BLUR_SCRIM_ALPHA else FALLBACK_SCRIM_ALPHA,
                    0xFF, 0xFF, 0xFF
                ),
                liveTintColor = Color.argb(tintAlpha, 0xFF, 0xFF, 0xFF),
                sheetLiveTintColor = Color.argb(tintAlpha, 0xFC, 0xFC, 0xFF),
                rimColor = rim,
                specularTopColor = specTop,
                specularBottomColor = specBottom,
                innerDepthRimColor = innerDepth,
                rimWidthDp = RIM_WIDTH_DP,
                primaryTextColor = Color.BLACK,
                secondaryTextColor = Color.rgb(0x48, 0x48, 0x4E),
                blurAllowed = blurAllowed
            )
        }
    }

    fun makeGlassDrawable(
        palette: GlassSurfacePalette,
        density: Float,
        cornerRadiusDp: Float
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = cornerRadiusDp * density
        setColor(palette.scrimColor)
        setStroke((palette.rimWidthDp * density).roundToInt().coerceAtLeast(1), palette.rimColor)
    }

    fun makeOpticalRimOverlayDrawable(
        palette: GlassSurfacePalette,
        density: Float,
        cornerRadiusDp: Float
    ): android.graphics.drawable.Drawable {
        val strokePx = (1.1f * density).roundToInt().coerceAtLeast(1)
        return object : android.graphics.drawable.Drawable() {
            private val rimPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = strokePx.toFloat()
            }
            private val rect = android.graphics.RectF()
            private var cachedHeight = -1

            override fun draw(canvas: android.graphics.Canvas) {
                val b = bounds
                if (b.width() <= 0 || b.height() <= 0) return
                val half = strokePx * 0.5f
                rect.set(b.left + half, b.top + half, b.right - half, b.bottom - half)
                val maxR = minOf(rect.width(), rect.height()) * 0.5f
                val r = if (cornerRadiusDp >= 900f) maxR else (cornerRadiusDp * density).coerceAtMost(maxR)
                if (b.height() != cachedHeight || rimPaint.shader == null) {
                    cachedHeight = b.height()
                    if (palette.specularTopColor != Color.TRANSPARENT) {
                        rimPaint.shader = android.graphics.LinearGradient(
                            0f, rect.top, 0f, rect.bottom,
                            intArrayOf(palette.specularTopColor, palette.rimColor, palette.specularBottomColor),
                            floatArrayOf(0f, 0.45f, 1f),
                            android.graphics.Shader.TileMode.CLAMP
                        )
                    } else {
                        rimPaint.shader = null
                        rimPaint.color = palette.rimColor
                    }
                }
                canvas.drawRoundRect(rect, r, r, rimPaint)
            }

            override fun setAlpha(alpha: Int) {
                rimPaint.alpha = alpha
            }

            override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
                rimPaint.colorFilter = colorFilter
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
        }
    }

    /**
     * Centralized [PrefsManager.AccentTheme] resolver, byte-identical to each Activity's
     * Classic color mapping.
     *
     * @param adaptiveDarkShift true for browser chrome & sub-settings (`#007AFF`/`#0A84FF` etc.);
     * false for SetupActivity & ToolbarSettingsActivity (`#0A84FF`, `#FF3B30`, `#34C759`, `#AF52DE`).
     */
    fun accentColor(
        accent: PrefsManager.AccentTheme,
        isDark: Boolean,
        adaptiveDarkShift: Boolean = true
    ): Int {
        if (!adaptiveDarkShift) {
            return when (accent) {
                PrefsManager.AccentTheme.OBSIDIAN_CRIMSON -> Color.parseColor("#FF1744")
                PrefsManager.AccentTheme.BLACK_RED -> Color.parseColor("#FF3B30")
                PrefsManager.AccentTheme.BLACK_GREEN -> Color.parseColor("#34C759")
                PrefsManager.AccentTheme.BLACK_PURPLE -> Color.parseColor("#AF52DE")
                PrefsManager.AccentTheme.BLACK_BLUE -> Color.parseColor("#0A84FF")
                PrefsManager.AccentTheme.BLACK_WHITE -> if (isDark) Color.WHITE else Color.parseColor("#1C1C1E")
            }
        }
        return when (accent) {
            PrefsManager.AccentTheme.OBSIDIAN_CRIMSON -> Color.parseColor("#FF1744")
            PrefsManager.AccentTheme.BLACK_BLUE -> Color.parseColor(if (isDark) "#0A84FF" else "#007AFF")
            PrefsManager.AccentTheme.BLACK_RED -> Color.parseColor(if (isDark) "#FF453A" else "#FF3B30")
            PrefsManager.AccentTheme.BLACK_GREEN -> Color.parseColor(if (isDark) "#30D158" else "#34C759")
            PrefsManager.AccentTheme.BLACK_PURPLE -> Color.parseColor(if (isDark) "#BF5AF2" else "#AF52DE")
            PrefsManager.AccentTheme.BLACK_WHITE -> Color.parseColor(if (isDark) "#FFFFFF" else "#1C1C1E")
        }
    }

    fun accentChipColors(
        accent: PrefsManager.AccentTheme,
        isDark: Boolean
    ): Pair<Int, Int> {
        val bg = accentColor(accent, isDark, adaptiveDarkShift = false)
        val fg = if (accent == PrefsManager.AccentTheme.BLACK_WHITE && isDark) {
            Color.BLACK
        } else {
            Color.WHITE
        }
        return bg to fg
    }

    fun privateAccentColor(isDark: Boolean): Int =
        Color.parseColor(if (isDark) "#AF52DE" else "#7C3AED")
}
