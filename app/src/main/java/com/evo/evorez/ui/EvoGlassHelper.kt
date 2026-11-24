package com.evo.evorez.ui

import android.app.ActivityManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewOutlineProvider
import com.evo.evorez.PrefsManager
import com.evo.evorez.R
import eightbitlab.com.blurview.BlurTarget
import eightbitlab.com.blurview.BlurView

/**
 * Evo frosted glass surface helper backed by Dimezis BlurView.
 *
 * - API 31+ non-low-end devices: live 22dp BlurView backdrop blur with Light (~65% white) or
 *   Dark (~70% #1C1C1E) overlay tint, 0.5dp hairline border, soft shadow, and 20-28dp radius.
 * - API < 31 or low-RAM fallback: solid translucent surface with no blur.
 * - No gradients, no red glow, and WebView page rendering stays untouched.
 */
object EvoGlassHelper {

    val EMERALD_SECURITY: Int = Color.parseColor("#10B981")

    private const val BLUR_RADIUS_DP = 22f

    fun isLowRamDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return am?.isLowRamDevice == true
    }

    fun canUseRealBlur(context: Context, prefs: PrefsManager): Boolean {
        return prefs.glossyBlurEnabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !isLowRamDevice(context)
    }

    fun overlayColor(isDark: Boolean, isIncognito: Boolean = false): Int {
        return when {
            isIncognito -> Color.argb(184, 28, 22, 42)
            isDark -> Color.argb(179, 28, 28, 30)   // #1C1C1E ~70%
            else -> Color.argb(166, 255, 255, 255)    // White ~65%
        }
    }

    fun fallbackSolidTranslucentColor(isDark: Boolean, isIncognito: Boolean = false): Int {
        return when {
            isIncognito -> Color.argb(234, 26, 20, 40)
            isDark -> Color.argb(232, 28, 28, 30)   // #1C1C1E solid translucent fallback
            else -> Color.argb(232, 255, 255, 255)    // White solid translucent fallback
        }
    }

    fun hairlineStrokeColor(isDark: Boolean, accentColor: Int? = null, borderAlpha: Int = -1): Int {
        if (accentColor != null && borderAlpha >= 100) {
            return Color.argb(
                borderAlpha.coerceIn(0, 255),
                Color.red(accentColor),
                Color.green(accentColor),
                Color.blue(accentColor)
            )
        }
        return if (isDark) {
            Color.argb(if (borderAlpha >= 0) borderAlpha else 42, 255, 255, 255)
        } else {
            Color.argb(if (borderAlpha >= 0) borderAlpha else 30, 0, 0, 0)
        }
    }

    /**
     * Flat translucent rounded drawable with 0.5dp hairline border and zero gradients.
     */
    fun makeGlassSurface(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 24f,
        accentColor: Int? = null,
        borderAlpha: Int = -1,
        isIncognito: Boolean = false,
        fillOverride: Int? = null
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val strokePx = (0.5f * density).toInt().coerceAtLeast(1)
        val fill = fillOverride ?: fallbackSolidTranslucentColor(isDark, isIncognito)
        val stroke = hairlineStrokeColor(isDark, accentColor, borderAlpha)

        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerDp * density
            setColor(fill)
            setStroke(strokePx, stroke)
        }
    }

    /**
     * Hairline border-only rounded outline for BlurView when live backdrop blur is active.
     */
    fun makeBlurOutlineDrawable(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 24f,
        accentColor: Int? = null,
        borderAlpha: Int = -1
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val strokePx = (0.5f * density).toInt().coerceAtLeast(1)
        val stroke = hairlineStrokeColor(isDark, accentColor, borderAlpha)

        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerDp * density
            setColor(Color.TRANSPARENT)
            setStroke(strokePx, stroke)
        }
    }

    fun applySoftShadow(view: View, cornerElevationDp: Float = 3f) {
        val density = view.resources.displayMetrics.density
        view.elevation = cornerElevationDp * density
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.outlineAmbientShadowColor = Color.argb(26, 0, 0, 0)
            view.outlineSpotShadowColor = Color.argb(36, 0, 0, 0)
        }
    }

    /**
     * Configures a Dimezis BlurView against [target] with rounded clipping, 0.5dp hairline border,
     * soft shadow, and automatic solid translucent fallback when blur is disabled or unsupported.
     */
    fun applyBlurSurface(
        blurView: BlurView,
        target: BlurTarget,
        windowBackground: Drawable?,
        isDark: Boolean,
        cornerDp: Float = 24f,
        blurEnabled: Boolean,
        isIncognito: Boolean = false,
        accentColor: Int? = null,
        borderAlpha: Int = -1,
        shadowDp: Float = 3f
    ) {
        val context = blurView.context
        if (blurEnabled) {
            val alreadySetup = blurView.getTag(R.id.tag_blur_initialized) == true
            if (!alreadySetup) {
                val facade = blurView.setupWith(target)
                    .setBlurRadius(BLUR_RADIUS_DP)
                    .setBlurAutoUpdate(true)
                if (windowBackground != null) {
                    facade.setFrameClearDrawable(windowBackground)
                }
                blurView.setTag(R.id.tag_blur_initialized, true)
            }
            blurView.setBlurEnabled(true)
            blurView.setBlurRadius(BLUR_RADIUS_DP)
            blurView.setOverlayColor(overlayColor(isDark, isIncognito))
            blurView.background = makeBlurOutlineDrawable(context, isDark, cornerDp, accentColor, borderAlpha)
        } else {
            blurView.setBlurEnabled(false)
            blurView.background = makeGlassSurface(
                context = context,
                isDark = isDark,
                cornerDp = cornerDp,
                accentColor = accentColor,
                borderAlpha = borderAlpha,
                isIncognito = isIncognito
            )
        }
        blurView.outlineProvider = ViewOutlineProvider.BACKGROUND
        blurView.clipToOutline = true
        applySoftShadow(blurView, shadowDp)
    }
}
