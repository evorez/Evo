package com.evo.evorez.ui

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import com.evo.evorez.PrefsManager

/**
 * Centralized Start Page contrast and luminance helper.
 * Ensures Start Page text, labels, cards, and status-bar icons stay legible across
 * Solid, Ambient, and custom Photo wallpapers without blocking the main thread.
 */
object StartPageContrastHelper {

    private const val HYSTERESIS_DARK_THRESHOLD = 0.45f
    private const val HYSTERESIS_LIGHT_THRESHOLD = 0.55f

    fun perceptualLuminance(color: Int): Float {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        return (0.299f * r + 0.587f * g + 0.114f * b) / 255f
    }

    fun computeAmbientGradientColors(themeIsDark: Boolean, accentColor: Int): IntArray {
        val baseColor = if (themeIsDark) Color.BLACK else Color.parseColor("#F2F2F7")
        val topGlow = ColorUtils.blendARGB(baseColor, accentColor, if (themeIsDark) 0.44f else 0.28f)
        val midGlow = ColorUtils.blendARGB(baseColor, accentColor, if (themeIsDark) 0.18f else 0.12f)
        return intArrayOf(topGlow, midGlow, baseColor)
    }

    fun computeAmbientGradientLuminance(themeIsDark: Boolean, accentColor: Int): Float {
        val stops = computeAmbientGradientColors(themeIsDark, accentColor)
        var sum = 0f
        for (c in stops) {
            sum += perceptualLuminance(c)
        }
        return sum / stops.size.toFloat()
    }

    /**
     * Samples the bitmap down to at most 64x64 and returns average perceptual luminance in [0f, 1f].
     * Intended to be called off the main thread.
     */
    fun sampleBitmapLuminance(bitmap: Bitmap): Float {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val targetW = w.coerceAtMost(64)
        val targetH = h.coerceAtMost(64)
        val sampled = if (w <= 64 && h <= 64) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        }
        return try {
            val count = sampled.width * sampled.height
            val pixels = IntArray(count)
            sampled.getPixels(pixels, 0, sampled.width, 0, 0, sampled.width, sampled.height)
            var sum = 0.0
            for (c in pixels) {
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                sum += (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
            }
            (sum / count.toDouble()).toFloat().coerceIn(0f, 1f)
        } finally {
            if (sampled !== bitmap && !sampled.isRecycled) {
                sampled.recycle()
            }
        }
    }

    fun applyHysteresis(
        effectiveLum: Float,
        previousIsDark: Boolean?,
        fallbackIsDark: Boolean
    ): Boolean {
        return when {
            effectiveLum < HYSTERESIS_DARK_THRESHOLD -> true
            effectiveLum > HYSTERESIS_LIGHT_THRESHOLD -> false
            else -> previousIsDark ?: fallbackIsDark
        }
    }

    fun computeHomeIsDark(
        themeIsDark: Boolean,
        isIncognito: Boolean,
        bgMode: PrefsManager.HomeBackgroundMode,
        accentColor: Int,
        bgPath: String,
        dimPercent: Int,
        cachedLuminance: Float?,
        previousResult: Boolean?
    ): Boolean {
        if (isIncognito) return themeIsDark
        return when (bgMode) {
            PrefsManager.HomeBackgroundMode.SOLID -> themeIsDark
            PrefsManager.HomeBackgroundMode.AMBIENT -> {
                val lum = computeAmbientGradientLuminance(themeIsDark, accentColor)
                applyHysteresis(lum, previousResult, fallbackIsDark = themeIsDark)
            }
            PrefsManager.HomeBackgroundMode.WALLPAPER -> {
                if (bgPath.isBlank()) return themeIsDark
                val fallback = themeIsDark || dimPercent >= 20
                if (cachedLuminance == null) return fallback
                val effectiveLum = cachedLuminance * (1f - dimPercent.coerceIn(0, 85) / 100f)
                applyHysteresis(effectiveLum, previousResult, fallbackIsDark = fallback)
            }
        }
    }
}
