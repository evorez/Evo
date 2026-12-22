package com.evo.evorez.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import com.evo.evorez.PrefsManager
import kotlin.math.roundToInt

/**
 * Central visual design tokens for Evo's Classic and Plain Surface surface looks.
 *
 * All Plain Surface scrim + text tokens are WCAG 2.1 AA verified (>= 4.5:1 for both primary and
 * secondary text across worst-case backdrops; see scripts/verify_plain_surface_wcag.py).
 * Solid-dependent surfaces always gate behind [SurfaceHelper.isSolidAllowed] and fall back to
 * alpha 242 solid scrims when solid is unavailable (Lite Mode, Battery Saver, API < 31, low-RAM).
 */
object EvoThemeTokens {

    const val RIM_WIDTH_DP = 0.75f










    fun tintedOpaqueFill(baseColor: Int, accentColor: Int, isDark: Boolean): Int {
        val ratio = if (isDark) 0.24f else 0.14f
        val r = (Color.red(baseColor) * (1f - ratio) + Color.red(accentColor) * ratio).roundToInt().coerceIn(0, 255)
        val g = (Color.green(baseColor) * (1f - ratio) + Color.green(accentColor) * ratio).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(baseColor) * (1f - ratio) + Color.blue(accentColor) * ratio).roundToInt().coerceIn(0, 255)
        return Color.argb(255, r, g, b)
    }

    fun tintedOpaqueStroke(accentColor: Int, isDark: Boolean): Int =
        Color.argb(if (isDark) 78 else 64, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))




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
                    PrefsManager.AccentTheme.BLACK_RED -> Color.parseColor("#FF3B30")
                PrefsManager.AccentTheme.BLACK_GREEN -> Color.parseColor("#34C759")
                PrefsManager.AccentTheme.BLACK_PURPLE -> Color.parseColor("#AF52DE")
                PrefsManager.AccentTheme.BLACK_BLUE -> Color.parseColor("#0A84FF")
                PrefsManager.AccentTheme.BLACK_WHITE -> if (isDark) Color.WHITE else Color.parseColor("#1C1C1E")
            }
        }
        return when (accent) {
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
