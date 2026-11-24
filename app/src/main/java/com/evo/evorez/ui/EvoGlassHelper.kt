package com.evo.evorez.ui

import android.app.ActivityManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.webkit.WebView
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.ColorUtils
import com.evo.evorez.PrefsManager
import com.evo.evorez.R
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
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
            Color.argb(if (borderAlpha >= 0) borderAlpha else 46, 255, 255, 255)
        } else {
            Color.argb(if (borderAlpha >= 0) borderAlpha else 30, 0, 0, 0)
        }
    }

    private fun cornerRadiiArray(
        cornerPx: Float,
        leftOnly: Boolean,
        topOnly: Boolean
    ): FloatArray? {
        return when {
            topOnly -> floatArrayOf(
                cornerPx, cornerPx, // top-left
                cornerPx, cornerPx, // top-right
                0f, 0f,             // bottom-right
                0f, 0f              // bottom-left
            )
            leftOnly -> floatArrayOf(
                cornerPx, cornerPx, // top-left
                0f, 0f,             // top-right
                0f, 0f,             // bottom-right
                cornerPx, cornerPx  // bottom-left
            )
            else -> null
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
        fillOverride: Int? = null,
        leftCornersOnly: Boolean = false,
        topCornersOnly: Boolean = false
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val strokePx = (0.5f * density).toInt().coerceAtLeast(1)
        val fill = fillOverride ?: fallbackSolidTranslucentColor(isDark, isIncognito)
        val stroke = hairlineStrokeColor(isDark, accentColor, borderAlpha)
        val cornerPx = cornerDp * density

        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            val radii = cornerRadiiArray(cornerPx, leftCornersOnly, topCornersOnly)
            if (radii != null) {
                cornerRadii = radii
            } else {
                cornerRadius = cornerPx
            }
            setColor(fill)
            setStroke(strokePx, stroke)
        }
    }

    /**
     * Crisp grouped card drawable rendered inside a frosted BlurView menu sheet.
     */
    fun makeMenuGroupCard(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 20f,
        accentColor: Int? = null,
        borderAlpha: Int = -1,
        isIncognito: Boolean = false
    ): Drawable {
        val fill = when {
            isIncognito -> Color.argb(130, 44, 34, 66)
            isDark -> Color.argb(128, 44, 44, 46)
            else -> Color.argb(180, 255, 255, 255)
        }
        return makeGlassSurface(
            context = context,
            isDark = isDark,
            cornerDp = cornerDp,
            accentColor = accentColor,
            borderAlpha = borderAlpha,
            isIncognito = isIncognito,
            fillOverride = fill
        )
    }

    /**
     * Hairline border-only rounded outline for BlurView when live backdrop blur is active.
     */
    fun makeBlurOutlineDrawable(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 24f,
        accentColor: Int? = null,
        borderAlpha: Int = -1,
        leftCornersOnly: Boolean = false,
        topCornersOnly: Boolean = false
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val strokePx = (0.5f * density).toInt().coerceAtLeast(1)
        val stroke = hairlineStrokeColor(isDark, accentColor, borderAlpha)
        val cornerPx = cornerDp * density

        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            val radii = cornerRadiiArray(cornerPx, leftCornersOnly, topCornersOnly)
            if (radii != null) {
                cornerRadii = radii
            } else {
                cornerRadius = cornerPx
            }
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
     *
     * When [leftCornersOnly] is true, uses a RoundRect outline shifted past the right edge so that
     * top-left and bottom-left corners clip cleanly to [cornerDp] on all Android API levels while the
     * right edge stays flush.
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
        shadowDp: Float = 3f,
        leftCornersOnly: Boolean = false,
        topCornersOnly: Boolean = false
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
            blurView.setBlurAutoUpdate(true)
            blurView.setBlurRadius(BLUR_RADIUS_DP)
            blurView.setOverlayColor(overlayColor(isDark, isIncognito))
            blurView.background = makeBlurOutlineDrawable(
                context = context,
                isDark = isDark,
                cornerDp = cornerDp,
                accentColor = accentColor,
                borderAlpha = borderAlpha,
                leftCornersOnly = leftCornersOnly,
                topCornersOnly = topCornersOnly
            )
        } else {
            blurView.setBlurAutoUpdate(false)
            blurView.setBlurEnabled(false)
            blurView.background = makeGlassSurface(
                context = context,
                isDark = isDark,
                cornerDp = cornerDp,
                accentColor = accentColor,
                borderAlpha = borderAlpha,
                isIncognito = isIncognito,
                leftCornersOnly = leftCornersOnly,
                topCornersOnly = topCornersOnly
            )
        }

        if (topCornersOnly && cornerDp > 0f) {
            val radiusPx = (cornerDp * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
            blurView.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setRoundRect(0, 0, view.width, view.height + radiusPx, radiusPx.toFloat())
                    }
                }
            }
        } else if (leftCornersOnly && cornerDp > 0f) {
            val radiusPx = (cornerDp * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
            blurView.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setRoundRect(0, 0, view.width + radiusPx, view.height, radiusPx.toFloat())
                    }
                }
            }
        } else {
            blurView.outlineProvider = ViewOutlineProvider.BACKGROUND
        }
        blurView.clipToOutline = true
        applySoftShadow(blurView, shadowDp)
    }

    fun canUseBarBackdropBlur(context: Context): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isLowRamDevice(context)
    }

    /**
     * Liquid glass secondary text/icon tint inside the floating address pill so placeholders
     * and icons maintain high contrast over both bright and dark pages.
     */
    fun liquidGlassSecondaryColor(isDark: Boolean): Int {
        return if (isDark) Color.parseColor("#D8D8DF") else Color.parseColor("#45454A")
    }

    private fun sideButtonTintPalette(
        isDark: Boolean,
        accentColor: Int,
        isIncognito: Boolean
    ): Triple<Int, Int, Int> {
        val neutral = if (isDark) Color.rgb(24, 24, 30) else Color.rgb(244, 246, 250)
        val lum = ColorUtils.calculateLuminance(accentColor)
        return when {
            !isIncognito && lum > 0.80 -> Triple(
                Color.rgb(244, 245, 250),
                Color.rgb(232, 234, 242),
                Color.rgb(218, 221, 230)
            )
            !isIncognito && lum < 0.05 -> Triple(
                Color.rgb(44, 44, 52),
                Color.rgb(32, 32, 38),
                Color.rgb(22, 22, 28)
            )
            else -> Triple(
                ColorUtils.blendARGB(neutral, accentColor, 0.66f),
                ColorUtils.blendARGB(neutral, accentColor, 0.58f),
                ColorUtils.blendARGB(neutral, accentColor, 0.48f)
            )
        }
    }

    /**
     * Contrasting icon tint for accent-tinted circular side buttons across all accent colors.
     * Computes light vs dark icon directly from the composited glass tint luminance/contrast.
     */
    fun accentSideButtonIconColor(
        isDark: Boolean,
        accentColor: Int,
        isIncognito: Boolean = false
    ): Int {
        val (_, midTint, _) = sideButtonTintPalette(isDark, accentColor, isIncognito)
        val darkIcon = Color.parseColor("#111114")
        val whiteContrast = ColorUtils.calculateContrast(Color.WHITE, midTint)
        val darkContrast = ColorUtils.calculateContrast(darkIcon, midTint)
        return if (darkContrast > whiteContrast) darkIcon else Color.WHITE
    }

    /**
     * Solid bar fallback drawable for GlassBarMode.OFF (zero blur, zero translucency).
     */
    fun makeSolidBarDrawable(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 24f,
        isIncognito: Boolean = false,
        accentColor: Int? = null,
        isAccentSideButton: Boolean = false
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val strokePx = (1f * density).toInt().coerceAtLeast(1)
        val cornerPx = cornerDp * density

        val (fill, stroke) = if (isAccentSideButton && accentColor != null) {
            val lum = ColorUtils.calculateLuminance(accentColor)
            val solidFill = when {
                !isIncognito && lum > 0.80 -> Color.parseColor("#E5E5EA")
                !isIncognito && lum < 0.05 -> Color.parseColor("#1C1C1E")
                else -> ColorUtils.blendARGB(Color.parseColor("#101016"), accentColor, 0.82f)
            }
            val solidStroke = Color.argb(46, 255, 255, 255)
            solidFill to solidStroke
        } else {
            val solidFill = when {
                isIncognito -> Color.parseColor("#241B35")
                isDark -> Color.parseColor("#1C1C1E")
                else -> Color.parseColor("#FFFFFF")
            }
            val solidStroke = if (isDark) Color.argb(38, 255, 255, 255) else Color.argb(32, 0, 0, 0)
            solidFill to solidStroke
        }

        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerPx
            setColor(fill)
            setStroke(strokePx, stroke)
        }
    }

    /**
     * Frosted liquid glass surface (used directly for Frosted mode on all API levels, and as the
     * translucent tint + gradient border layer over BlurView when live Blur is active on API 31+).
     */
    fun makeLiquidGlassDrawable(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 24f,
        isIncognito: Boolean = false,
        accentColor: Int? = null,
        isAccentSideButton: Boolean = false,
        isLiveBlur: Boolean = false
    ): Drawable {
        val density = context.resources.displayMetrics.density

        if (isAccentSideButton && accentColor != null) {
            val (topRgb, midRgb, bottomRgb) = sideButtonTintPalette(isDark, accentColor, isIncognito)
            val aBoost = if (isLiveBlur) -10 else 0
            return LiquidGlassDrawable(
                density = density,
                cornerDp = cornerDp,
                fillTopColor = ColorUtils.setAlphaComponent(topRgb, (122 + aBoost).coerceIn(72, 138)),
                fillMidColor = ColorUtils.setAlphaComponent(midRgb, (96 + aBoost).coerceIn(68, 120)),
                fillBottomColor = ColorUtils.setAlphaComponent(bottomRgb, (114 + aBoost).coerceIn(72, 132)),
                innerGlowTopColor = Color.argb(66, 255, 255, 255),
                innerGlowBottomColor = Color.argb(18, 255, 255, 255),
                borderTopColor = Color.argb(104, 255, 255, 255),
                borderMidColor = Color.argb(44, 255, 255, 255),
                borderBottomColor = Color.argb(14, 255, 255, 255),
                innerRimColor = Color.argb(46, 255, 255, 255)
            )
        }

        val pillBoost = if (isLiveBlur) -10 else 0
        return if (isDark) {
            val baseR = if (isIncognito) 30 else 22
            val baseG = if (isIncognito) 20 else 22
            val baseB = if (isIncognito) 46 else 28
            LiquidGlassDrawable(
                density = density,
                cornerDp = cornerDp,
                fillTopColor = Color.argb((124 + pillBoost).coerceIn(76, 138), baseR + 18, baseG + 18, baseB + 22),
                fillMidColor = Color.argb((104 + pillBoost).coerceIn(70, 122), baseR, baseG, baseB),
                fillBottomColor = Color.argb((118 + pillBoost).coerceIn(76, 132), (baseR - 6).coerceAtLeast(0), (baseG - 6).coerceAtLeast(0), (baseB - 4).coerceAtLeast(0)),
                innerGlowTopColor = Color.argb(60, 255, 255, 255),
                innerGlowBottomColor = Color.argb(16, 255, 255, 255),
                borderTopColor = Color.argb(104, 255, 255, 255),
                borderMidColor = Color.argb(42, 255, 255, 255),
                borderBottomColor = Color.argb(14, 255, 255, 255),
                innerRimColor = Color.argb(44, 255, 255, 255)
            )
        } else {
            LiquidGlassDrawable(
                density = density,
                cornerDp = cornerDp,
                fillTopColor = Color.argb((128 + pillBoost).coerceIn(82, 140), 255, 255, 255),
                fillMidColor = Color.argb((108 + pillBoost).coerceIn(74, 126), 240, 244, 250),
                fillBottomColor = Color.argb((120 + pillBoost).coerceIn(80, 134), 224, 230, 240),
                innerGlowTopColor = Color.argb(72, 255, 255, 255),
                innerGlowBottomColor = Color.argb(20, 255, 255, 255),
                borderTopColor = Color.argb(115, 255, 255, 255),
                borderMidColor = Color.argb(52, 255, 255, 255),
                borderBottomColor = Color.argb(16, 255, 255, 255),
                innerRimColor = Color.argb(54, 255, 255, 255)
            )
        }
    }

    /**
     * Applies Off / Frosted / Blur (API 31+ RenderEffect via Dimezis BlurView) styling onto a
     * floating bar BlurView container, detaching BlurView's PreDrawListener when Blur is inactive.
     */
    fun applyLiquidGlassBarSurface(
        blurView: BlurView,
        target: BlurTarget,
        windowBackground: Drawable?,
        mode: PrefsManager.GlassBarMode,
        allowLiveBlur: Boolean,
        isDark: Boolean,
        cornerDp: Float = 24f,
        isIncognito: Boolean = false,
        accentColor: Int? = null,
        isAccentSideButton: Boolean = false,
        shadowDp: Float = 5f
    ) {
        val context = blurView.context
        val effectiveMode = when {
            mode == PrefsManager.GlassBarMode.OFF -> PrefsManager.GlassBarMode.OFF
            mode == PrefsManager.GlassBarMode.BLUR && allowLiveBlur && canUseBarBackdropBlur(context) ->
                PrefsManager.GlassBarMode.BLUR
            else -> PrefsManager.GlassBarMode.FROSTED
        }

        when (effectiveMode) {
            PrefsManager.GlassBarMode.BLUR -> {
                val alreadySetup = blurView.getTag(R.id.tag_blur_initialized) == true
                if (!alreadySetup) {
                    val facade = blurView.setupWith(target, 2f, false)
                        .setBlurRadius(12f)
                        .setBlurAutoUpdate(true)
                    if (windowBackground != null) {
                        facade.setFrameClearDrawable(windowBackground)
                    }
                    blurView.setTag(R.id.tag_blur_initialized, true)
                }
                blurView.setBlurAutoUpdate(true)
                blurView.setBlurEnabled(true)
                blurView.setBlurRadius(12f)
                blurView.setOverlayColor(Color.TRANSPARENT)
                blurView.background = makeLiquidGlassDrawable(
                    context = context,
                    isDark = isDark,
                    cornerDp = cornerDp,
                    isIncognito = isIncognito,
                    accentColor = accentColor,
                    isAccentSideButton = isAccentSideButton,
                    isLiveBlur = true
                )
            }
            PrefsManager.GlassBarMode.FROSTED -> {
                if (blurView.getTag(R.id.tag_blur_initialized) == true) {
                    blurView.setBlurAutoUpdate(false)
                }
                blurView.setBlurEnabled(false)
                blurView.background = makeLiquidGlassDrawable(
                    context = context,
                    isDark = isDark,
                    cornerDp = cornerDp,
                    isIncognito = isIncognito,
                    accentColor = accentColor,
                    isAccentSideButton = isAccentSideButton,
                    isLiveBlur = false
                )
            }
            PrefsManager.GlassBarMode.OFF -> {
                if (blurView.getTag(R.id.tag_blur_initialized) == true) {
                    blurView.setBlurAutoUpdate(false)
                }
                blurView.setBlurEnabled(false)
                blurView.background = makeSolidBarDrawable(
                    context = context,
                    isDark = isDark,
                    cornerDp = cornerDp,
                    isIncognito = isIncognito,
                    accentColor = accentColor,
                    isAccentSideButton = isAccentSideButton
                )
            }
        }

        blurView.outlineProvider = ViewOutlineProvider.BACKGROUND
        blurView.clipToOutline = true
        val density = blurView.resources.displayMetrics.density
        val effectiveShadow = if (effectiveMode == PrefsManager.GlassBarMode.OFF) 3f else shadowDp
        blurView.elevation = effectiveShadow * density
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            blurView.outlineAmbientShadowColor = Color.argb(if (isDark) 60 else 38, 0, 0, 0)
            blurView.outlineSpotShadowColor = Color.argb(if (isDark) 96 else 56, 0, 0, 0)
        }
    }

    /**
     * Configures the full-width edge-to-edge flush dock surface (Off / Frosted / Blur) with a
     * subtle 0.5dp hairline along the edge facing the page (top for bottom bar, bottom for top bar).
     */
    fun applyFlushDockBarSurface(
        blurView: BlurView,
        target: BlurTarget,
        windowBackground: Drawable?,
        mode: PrefsManager.GlassBarMode,
        allowLiveBlur: Boolean,
        isDark: Boolean,
        isTopEdge: Boolean,
        isIncognito: Boolean = false
    ) {
        val context = blurView.context
        val effectiveMode = when {
            mode == PrefsManager.GlassBarMode.OFF -> PrefsManager.GlassBarMode.OFF
            mode == PrefsManager.GlassBarMode.BLUR && allowLiveBlur && canUseBarBackdropBlur(context) ->
                PrefsManager.GlassBarMode.BLUR
            else -> PrefsManager.GlassBarMode.FROSTED
        }

        val density = context.resources.displayMetrics.density
        val fillColor = when (effectiveMode) {
            PrefsManager.GlassBarMode.BLUR -> when {
                isIncognito -> Color.argb(148, 28, 22, 42)
                isDark -> Color.argb(150, 22, 22, 26)
                else -> Color.argb(156, 246, 248, 252)
            }
            PrefsManager.GlassBarMode.FROSTED -> when {
                isIncognito -> Color.argb(214, 26, 20, 40)
                isDark -> Color.argb(214, 24, 24, 28)
                else -> Color.argb(222, 248, 250, 253)
            }
            PrefsManager.GlassBarMode.OFF -> when {
                isIncognito -> Color.parseColor("#1D162B")
                isDark -> Color.parseColor("#141416")
                else -> Color.parseColor("#FFFFFF")
            }
        }
        val hairlineColor = if (isDark) {
            Color.argb(if (effectiveMode == PrefsManager.GlassBarMode.OFF) 38 else 56, 255, 255, 255)
        } else {
            Color.argb(if (effectiveMode == PrefsManager.GlassBarMode.OFF) 28 else 36, 0, 0, 0)
        }

        if (effectiveMode == PrefsManager.GlassBarMode.BLUR) {
            val alreadySetup = blurView.getTag(R.id.tag_blur_initialized) == true
            if (!alreadySetup) {
                val facade = blurView.setupWith(target, 2f, false)
                    .setBlurRadius(12f)
                    .setBlurAutoUpdate(true)
                if (windowBackground != null) {
                    facade.setFrameClearDrawable(windowBackground)
                }
                blurView.setTag(R.id.tag_blur_initialized, true)
            }
            blurView.setBlurAutoUpdate(true)
            blurView.setBlurEnabled(true)
            blurView.setBlurRadius(12f)
            blurView.setOverlayColor(Color.TRANSPARENT)
        } else {
            if (blurView.getTag(R.id.tag_blur_initialized) == true) {
                blurView.setBlurAutoUpdate(false)
            }
            blurView.setBlurEnabled(false)
        }

        blurView.background = FlushDockDrawable(
            density = density,
            fillColor = fillColor,
            hairlineColor = hairlineColor,
            borderAtBottom = isTopEdge
        )
        blurView.outlineProvider = ViewOutlineProvider.BACKGROUND
        blurView.clipToOutline = false
        blurView.elevation = (if (effectiveMode == PrefsManager.GlassBarMode.OFF) 2f else 4f) * density
    }

    /**
     * Disables backdrop blur on [blurView] (used for outer dock in floating modes and for inner
     * pills when the outer flush dock already provides the glass surface).
     */
    fun clearBarBlurAndApplyDrawable(blurView: BlurView, drawable: Drawable?, elevationDp: Float = 0f) {
        if (blurView.getTag(R.id.tag_blur_initialized) == true) {
            blurView.setBlurAutoUpdate(false)
        }
        blurView.setBlurEnabled(false)
        blurView.background = drawable
        blurView.outlineProvider = ViewOutlineProvider.BACKGROUND
        blurView.clipToOutline = drawable != null
        blurView.elevation = elevationDp * blurView.resources.displayMetrics.density
    }

    fun makeFlushInnerCapsuleDrawable(
        context: Context,
        mode: PrefsManager.GlassBarMode,
        isDark: Boolean,
        cornerDp: Float = 24f,
        isIncognito: Boolean = false
    ): Drawable {
        if (mode == PrefsManager.GlassBarMode.OFF) {
            val fill = when {
                isIncognito -> Color.parseColor("#2A1F40")
                isDark -> Color.parseColor("#242428")
                else -> Color.parseColor("#F0F1F5")
            }
            val stroke = if (isDark) Color.argb(36, 255, 255, 255) else Color.argb(24, 0, 0, 0)
            return makeGlassSurface(
                context = context,
                isDark = isDark,
                cornerDp = cornerDp,
                isIncognito = isIncognito,
                fillOverride = fill
            ).also {
                (it as? GradientDrawable)?.setStroke(
                    (0.75f * context.resources.displayMetrics.density).toInt().coerceAtLeast(1),
                    stroke
                )
            }
        }
        val fill = when {
            isIncognito -> Color.argb(92, 54, 40, 84)
            isDark -> Color.argb(88, 255, 255, 255)
            else -> Color.argb(138, 255, 255, 255)
        }
        val finalFill = if (isDark && !isIncognito) Color.argb(92, 48, 48, 54) else fill
        return makeGlassSurface(
            context = context,
            isDark = isDark,
            cornerDp = cornerDp,
            borderAlpha = if (isDark) 52 else 44,
            isIncognito = isIncognito,
            fillOverride = finalFill
        )
    }

    private class FlushDockDrawable(
        density: Float,
        fillColor: Int,
        hairlineColor: Int,
        private val borderAtBottom: Boolean
    ) : Drawable() {
        private val strokePx = (0.65f * density).coerceAtLeast(1f)
        private val fillPaint = Paint().apply {
            style = Paint.Style.FILL
            color = fillColor
        }
        private val linePaint = Paint().apply {
            style = Paint.Style.FILL
            color = hairlineColor
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.width() <= 0 || b.height() <= 0) return
            canvas.drawRect(b, fillPaint)
            if (borderAtBottom) {
                canvas.drawRect(
                    b.left.toFloat(),
                    b.bottom - strokePx,
                    b.right.toFloat(),
                    b.bottom.toFloat(),
                    linePaint
                )
            } else {
                canvas.drawRect(
                    b.left.toFloat(),
                    b.top.toFloat(),
                    b.right.toFloat(),
                    b.top + strokePx,
                    linePaint
                )
            }
        }

        override fun setAlpha(alpha: Int) {
            fillPaint.alpha = alpha
            linePaint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            fillPaint.colorFilter = colorFilter
            linePaint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private class LiquidGlassDrawable(
        private val density: Float,
        private val cornerDp: Float,
        private val fillTopColor: Int,
        private val fillMidColor: Int,
        private val fillBottomColor: Int,
        private val innerGlowTopColor: Int,
        private val innerGlowBottomColor: Int,
        private val borderTopColor: Int,
        private val borderMidColor: Int,
        private val borderBottomColor: Int,
        private val innerRimColor: Int
    ) : Drawable() {

        private val strokePx = (1f * density).coerceAtLeast(1f)
        private val rimStrokePx = (0.75f * density).coerceAtLeast(0.75f)

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = rimStrokePx
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
        }

        private val rect = RectF()
        private val rimRect = RectF()
        private val strokeRect = RectF()

        override fun onBoundsChange(bounds: Rect) {
            super.onBoundsChange(bounds)
            rect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
            val h = rect.height()
            if (rect.width() <= 0f || h <= 0f) return

            val halfStroke = strokePx * 0.5f
            strokeRect.set(
                rect.left + halfStroke,
                rect.top + halfStroke,
                rect.right - halfStroke,
                rect.bottom - halfStroke
            )
            val rimInset = strokePx + rimStrokePx * 0.5f
            rimRect.set(
                rect.left + rimInset,
                rect.top + rimInset,
                rect.right - rimInset,
                rect.bottom - rimInset
            )

            fillPaint.shader = LinearGradient(
                0f, rect.top, 0f, rect.bottom,
                intArrayOf(fillTopColor, fillMidColor, fillBottomColor),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            sheenPaint.shader = LinearGradient(
                0f, rect.top, 0f, rect.bottom,
                intArrayOf(innerGlowTopColor, Color.TRANSPARENT, innerGlowBottomColor),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
            rimPaint.shader = LinearGradient(
                0f, rimRect.top, 0f, rimRect.bottom,
                intArrayOf(innerRimColor, Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f),
                Shader.TileMode.CLAMP
            )
            strokePaint.shader = LinearGradient(
                0f, strokeRect.top, 0f, strokeRect.bottom,
                intArrayOf(borderTopColor, borderMidColor, borderBottomColor),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        override fun draw(canvas: Canvas) {
            val w = rect.width()
            val h = rect.height()
            if (w <= 0f || h <= 0f) return

            val radius = (cornerDp * density).coerceAtMost(minOf(w, h) * 0.5f)
            canvas.drawRoundRect(rect, radius, radius, fillPaint)
            canvas.drawRoundRect(rect, radius, radius, sheenPaint)

            val rimRadius = (radius - (strokePx + rimStrokePx * 0.5f)).coerceAtLeast(0f)
            canvas.drawRoundRect(rimRect, rimRadius, rimRadius, rimPaint)

            val strokeRadius = (radius - strokePx * 0.5f).coerceAtLeast(0f)
            canvas.drawRoundRect(strokeRect, strokeRadius, strokeRadius, strokePaint)
        }

        override fun getOutline(outline: Outline) {
            val w = bounds.width()
            val h = bounds.height()
            if (w > 0 && h > 0) {
                val radius = (cornerDp * density).coerceAtMost(minOf(w, h) * 0.5f)
                outline.setRoundRect(bounds, radius)
            }
        }

        override fun setAlpha(alpha: Int) {
            fillPaint.alpha = alpha
            sheenPaint.alpha = alpha
            rimPaint.alpha = alpha
            strokePaint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            fillPaint.colorFilter = colorFilter
            sheenPaint.colorFilter = colorFilter
            rimPaint.colorFilter = colorFilter
            strokePaint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /**
     * Recursively enforces Light/Dark text, icon, and hairline divider contrast regardless of
     * system theme overrides or Private mode so text never appears dark-on-dark.
     *
     * Views tagged with `"keep"` preserve their semantic/accent colors; views tagged with
     * `"secondary"` receive [secondaryText]; views tagged with `"divider"` receive [dividerColor].
     */
    fun applyTextAndIconTheme(
        root: View,
        primaryText: Int,
        secondaryText: Int,
        dividerColor: Int,
        skipIds: Set<Int> = emptySet()
    ) {
        if (root.id != View.NO_ID && root.id in skipIds) return
        if (root is WebView || root is ProgressBar || root is SeekBar ||
            root is SwitchCompat || root is MaterialSwitch || root is MaterialButtonToggleGroup
        ) {
            if (root is MaterialSwitch) {
                root.setTextColor(primaryText)
            }
            return
        }

        val tagStr = root.tag as? String
        if (tagStr == "keep") {
            if (root !is ViewGroup) return
        } else if (tagStr == "divider") {
            root.setBackgroundColor(dividerColor)
            return
        } else {
            when (root) {
                is EditText -> {
                    root.setTextColor(if (tagStr == "secondary") secondaryText else primaryText)
                    root.setHintTextColor(secondaryText)
                }
                is TextView -> {
                    root.setTextColor(if (tagStr == "secondary") secondaryText else primaryText)
                }
                is ImageView -> {
                    val tint = if (tagStr == "secondary") secondaryText else primaryText
                    root.imageTintList = ColorStateList.valueOf(tint)
                }
            }
        }

        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyTextAndIconTheme(root.getChildAt(i), primaryText, secondaryText, dividerColor, skipIds)
            }
        }
    }
}
