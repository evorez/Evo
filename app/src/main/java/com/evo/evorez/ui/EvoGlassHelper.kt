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
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.PowerManager
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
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

    fun isPowerSaveMode(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isPowerSaveMode == true
    }

    fun isCrossWindowBlurEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        return try {
            wm?.isCrossWindowBlurEnabled == true
        } catch (_: Throwable) {
            false
        }
    }

    fun isBlurAllowed(context: Context, prefs: PrefsManager = PrefsManager(context)): Boolean {
        return !prefs.liteModeEnabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !isLowRamDevice(context) &&
            !isPowerSaveMode(context)
    }

    fun canUseRealBlur(context: Context, prefs: PrefsManager): Boolean {
        return prefs.globalSurfaceStyle.isBlurLike() &&
            prefs.glossyBlurEnabled &&
            isBlurAllowed(context, prefs)
    }

    fun canUseSheetSnapshotBlur(context: Context, prefs: PrefsManager): Boolean {
        return prefs.globalSurfaceStyle.isBlurLike() &&
            prefs.glassMode != PrefsManager.GlassMode.OFF &&
            isBlurAllowed(context, prefs)
    }

    fun sheetBlurRadiusDp(mode: PrefsManager.GlassMode): Float = when (mode) {
        PrefsManager.GlassMode.OFF -> 0f
        PrefsManager.GlassMode.SUBTLE -> 18f
        PrefsManager.GlassMode.STRONG -> 28f
    }

    fun sheetSaturationMultiplier(mode: PrefsManager.GlassMode): Float = when (mode) {
        PrefsManager.GlassMode.OFF -> 1.0f
        PrefsManager.GlassMode.SUBTLE -> 1.50f
        PrefsManager.GlassMode.STRONG -> 1.75f
    }

    fun overlayColor(context: Context, isDark: Boolean, isIncognito: Boolean = false): Int {
        // M29: sheets/toasts/bubbles follow the one transparency slider via frost.
        val frost = EvoThemeTokens.blurFrostScale(PrefsManager(context).evoBlurTransparency)
        fun a(v: Int): Int = (v * frost).toInt().coerceIn(0, 255)
        return when {
            isIncognito && !isDark -> Color.argb(a(176), 236, 234, 246)
            isIncognito -> Color.argb(a(184), 28, 22, 42)
            isDark -> Color.argb(a(179), 28, 28, 30)   // #1C1C1E ~70%
            else -> Color.argb(a(166), 255, 255, 255)    // White ~65%
        }
    }

    fun fallbackSolidTranslucentColor(isDark: Boolean, isIncognito: Boolean = false): Int {
        return when {
            isIncognito && !isDark -> Color.argb(236, 238, 236, 248)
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
     * Liquid Glass surface for Start Page containers and squircle tiles:
     * 15% white tint (#26FFFFFF) in dark mode; 72% white frosted tint (#B8FFFFFF) with subtle
     * hairline border (#1F000000) in light mode so cards never look muddy grey-blue.
     */
    fun makeStartPageGlassSurface(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 18f,
        accentColor: Int? = null,
        isIncognito: Boolean = false,
        fillOverride: Int? = null,
        borderColorOverride: Int? = null
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val strokePx = (1f * density).toInt().coerceAtLeast(1)
        val prefs = PrefsManager(context)
        val isOpaque = prefs.liteModeEnabled || prefs.globalSurfaceStyle == PrefsManager.SurfaceStyle.OPAQUE
        val frost = EvoThemeTokens.blurFrostScale(prefs.evoBlurTransparency)
        val fill = fillOverride ?: if (isOpaque) {
            when {
                isIncognito && !isDark -> Color.parseColor("#ECEAF6")
                isIncognito -> Color.parseColor("#1E192B")
                isDark -> Color.parseColor("#1C1C1E")
                else -> Color.parseColor("#FFFFFF")
            }
        } else {
            when {
                isIncognito && !isDark -> Color.argb((28 * frost).toInt(), 88, 66, 130)
                isIncognito -> Color.argb((40 * frost).toInt(), 175, 82, 222)
                isDark -> Color.argb((0x26 * frost).toInt(), 255, 255, 255)
                else -> Color.argb((0xB8 * frost).toInt(), 255, 255, 255)
            }
        }
        val stroke = borderColorOverride ?: when {
            accentColor != null -> Color.argb(
                110,
                Color.red(accentColor),
                Color.green(accentColor),
                Color.blue(accentColor)
            )
            isDark -> Color.parseColor("#30FFFFFF")
            else -> Color.parseColor("#1F000000")
        }
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerDp * density
            setColor(fill)
            setStroke(strokePx, stroke)
        }
    }

    /**
     * Flat translucent rounded drawable with 0.5dp hairline border and zero gradients,
     * or 100% solid opaque when Opaque mode / Lite Mode is active.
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
        val rawFill = fillOverride ?: fallbackSolidTranslucentColor(isDark, isIncognito)
        val prefs = PrefsManager(context)
        val fill = when {
            fillOverride != null -> rawFill
            prefs.liteModeEnabled || prefs.globalSurfaceStyle == PrefsManager.SurfaceStyle.OPAQUE ->
                ColorUtils.setAlphaComponent(rawFill, 255)
            else -> {
                // M29: base glass fill follows the transparency slider.
                val frost = EvoThemeTokens.blurFrostScale(prefs.evoBlurTransparency)
                ColorUtils.setAlphaComponent(rawFill, (Color.alpha(rawFill) * frost).toInt().coerceIn(0, 255))
            }
        }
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
     * Crisp grouped card drawable rendered inside a frosted glass menu sheet.
     * Kept lightly translucent so the colored blurred backdrop shows through around and inside cards.
     */
    fun makeMenuGroupCard(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 20f,
        accentColor: Int? = null,
        borderAlpha: Int = -1,
        isIncognito: Boolean = false
    ): Drawable {
        val prefs = PrefsManager(context)
        val useSolidMenuCards = prefs.liteModeEnabled ||
            prefs.menuSheetStyle == PrefsManager.SurfaceStyle.OPAQUE
        val fill = if (useSolidMenuCards) {
            when {
                isIncognito && !isDark -> Color.argb(246, 244, 242, 252)
                isIncognito -> Color.argb(244, 34, 26, 52)
                isDark -> Color.rgb(22, 22, 26)
                else -> Color.rgb(243, 244, 248)
            }
        } else {
            val frost = EvoThemeTokens.blurFrostScale(prefs.evoBlurTransparency)
            when {
                isIncognito && !isDark -> Color.argb((88 * frost).toInt(), 245, 243, 252)
                isIncognito -> Color.argb((74 * frost).toInt(), 48, 34, 72)
                isDark -> Color.argb((68 * frost).toInt(), 44, 44, 48)
                else -> Color.argb((54 * frost).toInt(), 255, 255, 255)
            }
        }
        val effectiveBorderAlpha = if (borderAlpha >= 0) borderAlpha else if (isDark) 38 else 24
        return makeGlassSurface(
            context = context,
            isDark = isDark,
            cornerDp = cornerDp,
            accentColor = accentColor,
            borderAlpha = effectiveBorderAlpha,
            isIncognito = isIncognito,
            fillOverride = fill
        )
    }

    data class OpaqueInnerGlowSpec(
        val ringColor: Int,
        val topGlowColor: Int,
        val bottomGlowColor: Int,
        val rimTopColor: Int,
        val rimMidColor: Int,
        val rimBotColor: Int
    )

    fun opaqueInnerGlowSpec(isDark: Boolean, isIncognito: Boolean = false): OpaqueInnerGlowSpec {
        return if (isDark) {
            OpaqueInnerGlowSpec(
                ringColor = if (isIncognito) Color.argb(86, 224, 200, 255) else Color.argb(86, 255, 255, 255),
                topGlowColor = if (isIncognito) Color.argb(40, 224, 200, 255) else Color.argb(40, 255, 255, 255),
                bottomGlowColor = if (isIncognito) Color.argb(22, 224, 200, 255) else Color.argb(22, 255, 255, 255),
                rimTopColor = if (isIncognito) Color.argb(176, 232, 212, 255) else Color.argb(172, 255, 255, 255),
                rimMidColor = if (isIncognito) Color.argb(92, 224, 200, 255) else Color.argb(92, 255, 255, 255),
                rimBotColor = if (isIncognito) Color.argb(78, 224, 200, 255) else Color.argb(78, 255, 255, 255)
            )
        } else {
            OpaqueInnerGlowSpec(
                ringColor = if (isIncognito) Color.argb(110, 248, 244, 255) else Color.argb(115, 255, 255, 255),
                topGlowColor = if (isIncognito) Color.argb(68, 248, 244, 255) else Color.argb(72, 255, 255, 255),
                bottomGlowColor = if (isIncognito) Color.argb(38, 248, 244, 255) else Color.argb(40, 255, 255, 255),
                rimTopColor = if (isIncognito) Color.argb(225, 248, 244, 255) else Color.argb(235, 255, 255, 255),
                rimMidColor = if (isIncognito) Color.argb(175, 248, 244, 255) else Color.argb(180, 255, 255, 255),
                rimBotColor = if (isIncognito) Color.argb(140, 248, 244, 255) else Color.argb(145, 255, 255, 255)
            )
        }
    }

    /**
     * Solid opaque surface drawable with the same feathered internal shadow/glow and crisp rim
     * used by Opaque FrostedBackdropViews (for ToolbarSettings preview and auxiliary BlurViews).
     */
    fun makeOpaqueInnerGlowDrawable(
        density: Float,
        fillColor: Int,
        isDark: Boolean,
        isIncognito: Boolean = false,
        topCornerDp: Float = 24f,
        bottomCornerDp: Float = 24f,
        innerGlowEnabled: Boolean = true
    ): Drawable {
        val spec = if (innerGlowEnabled) opaqueInnerGlowSpec(isDark, isIncognito) else null
        val ringColor = spec?.ringColor ?: Color.TRANSPARENT
        val topGlow = spec?.topGlowColor ?: Color.TRANSPARENT
        val botGlow = spec?.bottomGlowColor ?: Color.TRANSPARENT
        val plainRim = if (isDark) Color.argb(44, 255, 255, 255) else Color.argb(32, 0, 0, 0)
        val rimTop = spec?.rimTopColor ?: plainRim
        val rimMid = spec?.rimMidColor ?: plainRim
        val rimBot = spec?.rimBotColor ?: plainRim

        return object : Drawable() {
            private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = fillColor
            }
            private val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
            private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (0.9f * density).coerceAtLeast(1f)
            }
            private val rect = RectF()
            private val ringRect = RectF()
            private val path = Path()
            private val ringPath = Path()
            private val radii = FloatArray(8)

            private fun buildPath(r: RectF, insetPx: Float, out: Path) {
                val maxR = minOf(r.width() * 0.5f, r.height() * 0.5f)
                val tBase = if (topCornerDp >= 900f) maxR else topCornerDp * density
                val bBase = if (bottomCornerDp >= 900f) maxR else bottomCornerDp * density
                val tR = (tBase - insetPx).coerceIn(0f, maxR)
                val bR = (bBase - insetPx).coerceIn(0f, maxR)
                radii[0] = tR; radii[1] = tR
                radii[2] = tR; radii[3] = tR
                radii[4] = bR; radii[5] = bR
                radii[6] = bR; radii[7] = bR
                out.reset()
                out.addRoundRect(r, radii, Path.Direction.CW)
            }

            override fun onBoundsChange(bounds: Rect) {
                super.onBoundsChange(bounds)
                rect.set(bounds)
                if (rect.width() <= 0f || rect.height() <= 0f) return
                gradPaint.shader = LinearGradient(
                    0f, rect.top, 0f, rect.bottom,
                    intArrayOf(topGlow, Color.TRANSPARENT, botGlow),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
                rimPaint.shader = LinearGradient(
                    0f, rect.top, 0f, rect.bottom,
                    intArrayOf(rimTop, rimMid, rimBot),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }

            override fun draw(canvas: Canvas) {
                if (rect.width() <= 0f || rect.height() <= 0f) return
                buildPath(rect, 0f, path)
                canvas.drawPath(path, fillPaint)

                val flatBottom = bottomCornerDp == 0f && topCornerDp > 0f
                val flatTop = topCornerDp == 0f && bottomCornerDp > 0f

                if (innerGlowEnabled) {
                    val save = canvas.save()
                    canvas.clipPath(path)
                    canvas.drawRect(rect, gradPaint)

                    val baseR = Color.red(ringColor)
                    val baseG = Color.green(ringColor)
                    val baseB = Color.blue(ringColor)
                    val baseA = Color.alpha(ringColor)
                    val edgePad = 10f * density
                    val offsets = floatArrayOf(0.8f, 1.9f, 3.2f, 4.8f)
                    val widths = floatArrayOf(1.8f, 2.2f, 2.6f, 3.0f)
                    val alphas = floatArrayOf(1.0f, 0.58f, 0.30f, 0.14f)
                    for (i in offsets.indices) {
                        val inset = offsets[i] * density
                        val a = (baseA * alphas[i]).toInt().coerceIn(0, 255)
                        if (a <= 0) continue
                        ringPaint.color = Color.argb(a, baseR, baseG, baseB)
                        ringPaint.strokeWidth = (widths[i] * density).coerceAtLeast(1f)
                        ringRect.set(
                            rect.left + inset,
                            if (flatTop) rect.top - edgePad else rect.top + inset,
                            rect.right - inset,
                            if (flatBottom) rect.bottom + edgePad else rect.bottom - inset
                        )
                        if (ringRect.width() > 2f && ringRect.height() > 2f) {
                            buildPath(ringRect, inset, ringPath)
                            canvas.drawPath(ringPath, ringPaint)
                        }
                    }
                    canvas.restoreToCount(save)
                }

                val half = rimPaint.strokeWidth * 0.5f
                ringRect.set(
                    rect.left + half,
                    if (flatTop) rect.top - rimPaint.strokeWidth else rect.top + half,
                    rect.right - half,
                    if (flatBottom) rect.bottom + rimPaint.strokeWidth else rect.bottom - half
                )
                buildPath(ringRect, half, ringPath)
                canvas.drawPath(ringPath, rimPaint)
            }

            override fun setAlpha(alpha: Int) {
                fillPaint.alpha = alpha
                gradPaint.alpha = alpha
                rimPaint.alpha = alpha
                invalidateSelf()
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                fillPaint.colorFilter = colorFilter
                gradPaint.colorFilter = colorFilter
                rimPaint.colorFilter = colorFilter
                invalidateSelf()
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    /**
     * Clean sheet glass tint + subtle top-to-bottom specular border.
     * - Blurred/glass mode: single tint layer capped at 12-18% (accent or neutral) so backdrop
     *   colors stay clearly visible in both Light and Dark themes.
     * - OFF / non-blur fallback mode: translucent or solid surface using the same accent + border.
     */
    fun makeSheetGlassOverlayDrawable(
        context: Context,
        cornerDp: Float = 28f,
        isDark: Boolean,
        isIncognito: Boolean,
        accentColor: Int,
        tintMode: PrefsManager.GlassTintMode,
        glassMode: PrefsManager.GlassMode,
        isFallbackSurface: Boolean
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val effectiveAccent = if (isIncognito) {
            Color.parseColor(if (isDark) "#AF52DE" else "#7C3AED")
        } else {
            accentColor
        }
        val neutralBase = when {
            isIncognito && !isDark -> Color.rgb(236, 234, 246)
            isIncognito -> Color.rgb(24, 18, 38)
            isDark -> Color.rgb(16, 16, 20)
            else -> Color.rgb(242, 244, 248)
        }

        val fillColor = if (glassMode == PrefsManager.GlassMode.OFF) {
            val blended = if (tintMode == PrefsManager.GlassTintMode.ACCENT || isIncognito) {
                ColorUtils.blendARGB(neutralBase, effectiveAccent, if (isDark) 0.14f else 0.08f)
            } else {
                neutralBase
            }
            ColorUtils.setAlphaComponent(blended, 246)
        } else if (isFallbackSurface) {
            val fallbackAlpha = if (isDark) 168 else 156
            val blended = if (tintMode == PrefsManager.GlassTintMode.ACCENT || isIncognito) {
                ColorUtils.blendARGB(neutralBase, effectiveAccent, if (isDark) 0.18f else 0.10f)
            } else {
                neutralBase
            }
            ColorUtils.setAlphaComponent(blended, fallbackAlpha)
        } else {
            // Single tint layer capped at 12-18% (alpha 38..44 / 255 = 14.9%..17.3%)
            if (tintMode == PrefsManager.GlassTintMode.ACCENT || isIncognito) {
                ColorUtils.setAlphaComponent(effectiveAccent, if (isDark) 44 else 32)
            } else {
                ColorUtils.setAlphaComponent(neutralBase, if (isDark) 44 else 38)
            }
        }

        return SheetGlassOverlayDrawable(
            density = density,
            cornerDp = cornerDp,
            fillColor = fillColor,
            borderTopColor = if (isDark) Color.argb(77, 255, 255, 255) else Color.argb(92, 255, 255, 255),
            borderBottomColor = if (isDark) Color.argb(13, 255, 255, 255) else Color.argb(16, 255, 255, 255)
        )
    }

    private class SheetGlassOverlayDrawable(
        private val density: Float,
        private val cornerDp: Float,
        fillColor: Int,
        private val borderTopColor: Int,
        private val borderBottomColor: Int
    ) : Drawable() {
        private val strokePx = (1.0f * density).coerceAtLeast(1f)
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColor
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
        }
        private val path = Path()
        private val rectF = RectF()
        private val strokeRectF = RectF()

        override fun onBoundsChange(bounds: Rect) {
            super.onBoundsChange(bounds)
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            if (w <= 0f || h <= 0f) return
            borderPaint.shader = LinearGradient(
                0f, bounds.top.toFloat(),
                0f, bounds.bottom.toFloat(),
                borderTopColor,
                borderBottomColor,
                Shader.TileMode.CLAMP
            )
        }

        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            if (w <= 0f || h <= 0f) return
            val radius = (cornerDp * density).coerceAtMost(minOf(w * 0.5f, h))
            val radii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)

            rectF.set(bounds)
            path.reset()
            path.addRoundRect(rectF, radii, Path.Direction.CW)
            canvas.drawPath(path, fillPaint)

            val halfStroke = strokePx * 0.5f
            strokeRectF.set(
                bounds.left + halfStroke,
                bounds.top + halfStroke,
                bounds.right - halfStroke,
                bounds.bottom + strokePx
            )
            path.reset()
            path.addRoundRect(strokeRectF, radii, Path.Direction.CW)
            canvas.drawPath(path, borderPaint)
        }

        override fun getOutline(outline: Outline) {
            val w = bounds.width()
            val h = bounds.height()
            if (w > 0 && h > 0) {
                val radius = (cornerDp * density).toInt().coerceAtLeast(1)
                outline.setRoundRect(0, 0, w, h + radius, radius.toFloat())
            }
        }

        override fun setAlpha(alpha: Int) {
            fillPaint.alpha = alpha
            borderPaint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            fillPaint.colorFilter = colorFilter
            borderPaint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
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

    private val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val outerEdgeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outerGlowPath = Path()
    private val outerGlowRect = RectF()
    private val outerGlowRadii = FloatArray(8)

    fun drawRoundedWhiteOuterGlow(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        topCornerPx: Float,
        bottomCornerPx: Float,
        radiusPx: Float,
        maxAlpha: Int = 140
    ) {
        if (right <= left || bottom <= top || radiusPx <= 0.5f || maxAlpha <= 0) return
        val steps = 10
        val strokeW = (radiusPx / 4.2f).coerceAtLeast(2f)
        outerGlowPaint.strokeWidth = strokeW

        for (i in 0 until steps) {
            val t = i.toFloat() / (steps - 1).toFloat()
            val expand = t * radiusPx
            val falloff = (1f - t) * (1f - t)
            val alpha = (maxAlpha * falloff).toInt().coerceIn(0, 255)
            if (alpha <= 0) continue
            outerGlowPaint.color = Color.argb(alpha, 255, 255, 255)

            val tR = if (topCornerPx > 0f) topCornerPx + expand else 0f
            val bR = if (bottomCornerPx > 0f) bottomCornerPx + expand else 0f
            outerGlowRadii[0] = tR; outerGlowRadii[1] = tR
            outerGlowRadii[2] = tR; outerGlowRadii[3] = tR
            outerGlowRadii[4] = bR; outerGlowRadii[5] = bR
            outerGlowRadii[6] = bR; outerGlowRadii[7] = bR

            outerGlowRect.set(
                left - expand,
                top - expand,
                right + expand,
                bottom + expand
            )
            outerGlowPath.reset()
            outerGlowPath.addRoundRect(outerGlowRect, outerGlowRadii, Path.Direction.CW)
            canvas.drawPath(outerGlowPath, outerGlowPaint)
        }
    }

    fun drawEdgeWhiteOuterGlow(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        isTopEdge: Boolean,
        radiusPx: Float,
        maxAlpha: Int = 135
    ) {
        if (right <= left || bottom <= top || radiusPx <= 0.5f || maxAlpha <= 0) return
        val startColor = Color.argb(maxAlpha.coerceIn(0, 255), 255, 255, 255)
        val midColor = Color.argb((maxAlpha * 0.40f).toInt().coerceIn(0, 255), 255, 255, 255)
        if (isTopEdge) {
            outerEdgeGlowPaint.shader = LinearGradient(
                0f, bottom, 0f, bottom + radiusPx,
                intArrayOf(startColor, midColor, Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(left, bottom, right, bottom + radiusPx, outerEdgeGlowPaint)
        } else {
            outerEdgeGlowPaint.shader = LinearGradient(
                0f, top, 0f, top - radiusPx,
                intArrayOf(startColor, midColor, Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(left, top - radiusPx, right, top, outerEdgeGlowPaint)
        }
    }

    fun applySoftShadow(view: View, cornerElevationDp: Float = 3f, isDark: Boolean = true) {
        val clampedDp = cornerElevationDp.coerceAtLeast(0f)
        val density = view.resources.displayMetrics.density
        if (!isDark) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                view.elevation = clampedDp * density
                view.outlineAmbientShadowColor = Color.TRANSPARENT
                view.outlineSpotShadowColor = Color.TRANSPARENT
            } else {
                view.elevation = 0f
            }
            return
        }
        view.elevation = clampedDp * density
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (clampedDp <= 0f) {
                view.outlineAmbientShadowColor = Color.TRANSPARENT
                view.outlineSpotShadowColor = Color.TRANSPARENT
            } else {
                view.outlineAmbientShadowColor = Color.argb(26, 0, 0, 0)
                view.outlineSpotShadowColor = Color.argb(36, 0, 0, 0)
            }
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
        topCornersOnly: Boolean = false,
        blurRadiusDp: Float = BLUR_RADIUS_DP
    ) {
        val context = blurView.context
        val effectiveBlurEnabled = blurEnabled && isBlurAllowed(context)
        val frost = EvoThemeTokens.blurFrostScale(PrefsManager(context).evoBlurTransparency)
        val clampedRadius = (blurRadiusDp * frost).coerceIn(1f, 25f)
        if (effectiveBlurEnabled) {
            try {
                val alreadySetup = blurView.getTag(R.id.tag_blur_initialized) == true
                if (!alreadySetup) {
                    val facade = blurView.setupWith(target)
                        .setBlurRadius(clampedRadius)
                        .setBlurAutoUpdate(true)
                    if (windowBackground != null) {
                        facade.setFrameClearDrawable(windowBackground)
                    }
                    blurView.setTag(R.id.tag_blur_initialized, true)
                }
                blurView.setBlurEnabled(true)
                blurView.setBlurAutoUpdate(true)
                blurView.setBlurRadius(clampedRadius)
                blurView.setOverlayColor(overlayColor(context, isDark, isIncognito))
                blurView.background = makeBlurOutlineDrawable(
                    context = context,
                    isDark = isDark,
                    cornerDp = cornerDp,
                    accentColor = accentColor,
                    borderAlpha = borderAlpha,
                    leftCornersOnly = leftCornersOnly,
                    topCornersOnly = topCornersOnly
                )
            } catch (_: Throwable) {
                // M26: blur library failure must never crash — degrade to the static glass surface.
                try {
                    blurView.setBlurEnabled(false)
                } catch (_: Throwable) {
                    // ignore — already in a degraded state
                }
                blurView.setTag(R.id.tag_blur_initialized, false)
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
        } else {
            blurView.setBlurAutoUpdate(false)
            blurView.setBlurEnabled(false)
            blurView.setOverlayColor(Color.TRANSPARENT)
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
        applySoftShadow(blurView, if (isDark) shadowDp else 0f, isDark = isDark)
    }

    fun canUseBarBackdropBlur(context: Context): Boolean {
        return isBlurAllowed(context)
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
        isAccentSideButton: Boolean = false,
        topCornerDp: Float = cornerDp,
        bottomCornerDp: Float = cornerDp
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val strokePx = (1f * density).toInt().coerceAtLeast(1)
        val topPx = topCornerDp * density
        val bottomPx = bottomCornerDp * density

        val (fill, stroke) = if (isAccentSideButton && accentColor != null) {
            val lum = ColorUtils.calculateLuminance(accentColor)
            val solidFill = when {
                !isIncognito && lum > 0.80 -> Color.parseColor("#E5E5EA")
                !isIncognito && lum < 0.05 -> Color.parseColor("#1C1C1E")
                else -> ColorUtils.blendARGB(
                    Color.parseColor(if (isDark) "#101016" else "#F4F2FA"),
                    accentColor,
                    if (isDark) 0.82f else 0.22f
                )
            }
            val solidStroke = if (isDark) Color.argb(46, 255, 255, 255) else Color.argb(32, 0, 0, 0)
            solidFill to solidStroke
        } else {
            val solidFill = when {
                isIncognito && !isDark -> Color.parseColor("#ECEAF4")
                isIncognito -> Color.parseColor("#241B35")
                isDark -> Color.parseColor("#1C1C1E")
                else -> Color.parseColor("#FFFFFF")
            }
            val solidStroke = if (isDark) Color.argb(38, 255, 255, 255) else Color.argb(32, 0, 0, 0)
            solidFill to solidStroke
        }

        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            if (topPx == bottomPx) {
                cornerRadius = topPx
            } else {
                cornerRadii = floatArrayOf(
                    topPx, topPx,
                    topPx, topPx,
                    bottomPx, bottomPx,
                    bottomPx, bottomPx
                )
            }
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
        isLiveBlur: Boolean = false,
        topCornerDp: Float = cornerDp,
        bottomCornerDp: Float = cornerDp
    ): Drawable {
        val density = context.resources.displayMetrics.density

        if (isAccentSideButton && accentColor != null) {
            val (topRgb, midRgb, bottomRgb) = sideButtonTintPalette(isDark, accentColor, isIncognito)
            val aBoost = if (isLiveBlur) -10 else 0
            return LiquidGlassDrawable(
                density = density,
                topCornerDp = topCornerDp,
                bottomCornerDp = bottomCornerDp,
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
                topCornerDp = topCornerDp,
                bottomCornerDp = bottomCornerDp,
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
                topCornerDp = topCornerDp,
                bottomCornerDp = bottomCornerDp,
                fillTopColor = Color.argb((128 + pillBoost).coerceIn(82, 140), if (isIncognito) 246 else 255, if (isIncognito) 244 else 255, 255),
                fillMidColor = Color.argb((108 + pillBoost).coerceIn(74, 126), if (isIncognito) 236 else 240, if (isIncognito) 232 else 244, if (isIncognito) 248 else 250),
                fillBottomColor = Color.argb((120 + pillBoost).coerceIn(80, 134), if (isIncognito) 224 else 224, if (isIncognito) 218 else 230, if (isIncognito) 242 else 240),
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
        shadowDp: Float = 5f,
        topCornerDp: Float = cornerDp,
        bottomCornerDp: Float = cornerDp
    ) {
        val context = blurView.context
        val blurAllowed = isBlurAllowed(context)
        val liteMode = PrefsManager(context).liteModeEnabled
        val effectiveMode = when {
            liteMode -> PrefsManager.GlassBarMode.OFF
            mode == PrefsManager.GlassBarMode.OFF -> PrefsManager.GlassBarMode.OFF
            allowLiveBlur && blurAllowed -> PrefsManager.GlassBarMode.LIQUID_GLASS
            else -> PrefsManager.GlassBarMode.LIQUID_GLASS
        }

        when (effectiveMode) {
            PrefsManager.GlassBarMode.LIQUID_GLASS -> {
                if (allowLiveBlur && blurAllowed) {
                    try {
                        val alreadySetup = blurView.getTag(R.id.tag_blur_initialized) == true
                        if (!alreadySetup) {
                            val facade = blurView.setupWith(target, 2f, false)
                                .setBlurRadius(25f * EvoThemeTokens.blurFrostScale(PrefsManager(blurView.context).evoBlurTransparency))
                                .setBlurAutoUpdate(true)
                            if (windowBackground != null) {
                                facade.setFrameClearDrawable(windowBackground)
                            }
                            blurView.setTag(R.id.tag_blur_initialized, true)
                        }
                        blurView.setBlurAutoUpdate(true)
                        blurView.setBlurEnabled(true)
                        blurView.setBlurRadius(25f * EvoThemeTokens.blurFrostScale(PrefsManager(blurView.context).evoBlurTransparency))
                        blurView.setOverlayColor(Color.TRANSPARENT)
                    } catch (_: Throwable) {
                        // M27: BlurView setup/enable must never crash — degrade to static glass.
                        try {
                            blurView.setBlurEnabled(false)
                        } catch (_: Throwable) {
                            // ignore
                        }
                        blurView.setTag(R.id.tag_blur_initialized, false)
                    }
                } else {
                    if (blurView.getTag(R.id.tag_blur_initialized) == true) {
                        blurView.setBlurAutoUpdate(false)
                    }
                    blurView.setBlurEnabled(false)
                }
                blurView.background = makeLiquidGlassDrawable(
                    context = context,
                    isDark = isDark,
                    cornerDp = cornerDp,
                    isIncognito = isIncognito,
                    accentColor = accentColor,
                    isAccentSideButton = isAccentSideButton,
                    isLiveBlur = allowLiveBlur && blurAllowed,
                    topCornerDp = topCornerDp,
                    bottomCornerDp = bottomCornerDp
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
                    isAccentSideButton = isAccentSideButton,
                    topCornerDp = topCornerDp,
                    bottomCornerDp = bottomCornerDp
                )
            }
        }

        val density = blurView.resources.displayMetrics.density
        if (topCornerDp > 0f && bottomCornerDp == 0f) {
            val radiusPx = (topCornerDp * density).toInt().coerceAtLeast(1)
            blurView.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setRoundRect(0, 0, view.width, view.height + radiusPx, radiusPx.toFloat())
                    }
                }
            }
        } else if (topCornerDp == 0f && bottomCornerDp > 0f) {
            val radiusPx = (bottomCornerDp * density).toInt().coerceAtLeast(1)
            blurView.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setRoundRect(0, -radiusPx, view.width, view.height, radiusPx.toFloat())
                    }
                }
            }
        } else {
            blurView.outlineProvider = ViewOutlineProvider.BACKGROUND
        }
        blurView.clipToOutline = true
        val effectiveShadow = if (effectiveMode == PrefsManager.GlassBarMode.OFF) 3f else shadowDp
        blurView.elevation = if (!isDark && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) 0f else effectiveShadow * density
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (isDark) {
                blurView.outlineAmbientShadowColor = Color.argb(60, 0, 0, 0)
                blurView.outlineSpotShadowColor = Color.argb(96, 0, 0, 0)
            } else {
                blurView.outlineAmbientShadowColor = Color.TRANSPARENT
                blurView.outlineSpotShadowColor = Color.TRANSPARENT
            }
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
        isIncognito: Boolean = false,
        topCornerDp: Float = 0f,
        bottomCornerDp: Float = 0f
    ) {
        val context = blurView.context
        val blurAllowed = isBlurAllowed(context)
        val liteMode = PrefsManager(context).liteModeEnabled
        val effectiveMode = when {
            liteMode -> PrefsManager.GlassBarMode.OFF
            mode == PrefsManager.GlassBarMode.OFF -> PrefsManager.GlassBarMode.OFF
            else -> PrefsManager.GlassBarMode.LIQUID_GLASS
        }
        val useLive = effectiveMode == PrefsManager.GlassBarMode.LIQUID_GLASS && allowLiveBlur && blurAllowed

        val density = context.resources.displayMetrics.density
        val fillColor = when (effectiveMode) {
            PrefsManager.GlassBarMode.LIQUID_GLASS -> if (useLive) {
                when {
                    isIncognito && !isDark -> Color.argb(64, 240, 238, 250)
                    isIncognito -> Color.argb(64, 28, 22, 42)
                    isDark -> Color.argb(64, 22, 22, 26)
                    else -> Color.argb(64, 246, 248, 252)
                }
            } else {
                when {
                    isIncognito && !isDark -> Color.argb(222, 242, 240, 250)
                    isIncognito -> Color.argb(214, 26, 20, 40)
                    isDark -> Color.argb(214, 24, 24, 28)
                    else -> Color.argb(222, 248, 250, 253)
                }
            }
            PrefsManager.GlassBarMode.OFF -> when {
                isIncognito && !isDark -> Color.parseColor("#ECEAF4")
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

        if (useLive) {
            try {
                val alreadySetup = blurView.getTag(R.id.tag_blur_initialized) == true
                if (!alreadySetup) {
                    val facade = blurView.setupWith(target, 2f, false)
                        .setBlurRadius(25f * EvoThemeTokens.blurFrostScale(PrefsManager(blurView.context).evoBlurTransparency))
                        .setBlurAutoUpdate(true)
                    if (windowBackground != null) {
                        facade.setFrameClearDrawable(windowBackground)
                    }
                    blurView.setTag(R.id.tag_blur_initialized, true)
                }
                blurView.setBlurAutoUpdate(true)
                blurView.setBlurEnabled(true)
                blurView.setBlurRadius(25f * EvoThemeTokens.blurFrostScale(PrefsManager(blurView.context).evoBlurTransparency))
                blurView.setOverlayColor(Color.TRANSPARENT)
            } catch (_: Throwable) {
                // M27: BlurView setup/enable must never crash — degrade to static glass.
                try {
                    blurView.setBlurEnabled(false)
                } catch (_: Throwable) {
                    // ignore
                }
                blurView.setTag(R.id.tag_blur_initialized, false)
            }
        } else {
            if (blurView.getTag(R.id.tag_blur_initialized) == true) {
                blurView.setBlurAutoUpdate(false)
            }
            blurView.setBlurEnabled(false)
        }

        if (topCornerDp > 0f || bottomCornerDp > 0f) {
            blurView.background = when (effectiveMode) {
                PrefsManager.GlassBarMode.OFF -> makeSolidBarDrawable(
                    context = context,
                    isDark = isDark,
                    cornerDp = maxOf(topCornerDp, bottomCornerDp),
                    isIncognito = isIncognito,
                    topCornerDp = topCornerDp,
                    bottomCornerDp = bottomCornerDp
                )
                PrefsManager.GlassBarMode.LIQUID_GLASS -> makeLiquidGlassDrawable(
                    context = context,
                    isDark = isDark,
                    cornerDp = maxOf(topCornerDp, bottomCornerDp),
                    isIncognito = isIncognito,
                    isLiveBlur = useLive,
                    topCornerDp = topCornerDp,
                    bottomCornerDp = bottomCornerDp
                )
            }
        } else {
            blurView.background = FlushDockDrawable(
                density = density,
                fillColor = fillColor,
                hairlineColor = hairlineColor,
                borderAtBottom = isTopEdge,
                topCornerDp = 0f,
                bottomCornerDp = 0f
            )
        }
        if (topCornerDp > 0f && bottomCornerDp == 0f) {
            val radiusPx = (topCornerDp * density).toInt().coerceAtLeast(1)
            blurView.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setRoundRect(0, 0, view.width, view.height + radiusPx, radiusPx.toFloat())
                    }
                }
            }
            blurView.clipToOutline = true
        } else if (topCornerDp == 0f && bottomCornerDp > 0f) {
            val radiusPx = (bottomCornerDp * density).toInt().coerceAtLeast(1)
            blurView.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setRoundRect(0, -radiusPx, view.width, view.height, radiusPx.toFloat())
                    }
                }
            }
            blurView.clipToOutline = true
        } else {
            blurView.outlineProvider = ViewOutlineProvider.BACKGROUND
            blurView.clipToOutline = false
        }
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
    ): Drawable? {
        if (mode == PrefsManager.GlassBarMode.OFF) {
            return null
        }
        val fill = when {
            isIncognito && !isDark -> Color.argb(138, 242, 238, 252)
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
        private val density: Float,
        fillColor: Int,
        hairlineColor: Int,
        private val borderAtBottom: Boolean,
        private val topCornerDp: Float = 0f,
        private val bottomCornerDp: Float = 0f
    ) : Drawable() {
        private val strokePx = (0.65f * density).coerceAtLeast(1f)
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColor
        }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = hairlineColor
        }
        private val borderStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = hairlineColor
        }
        private val path = Path()
        private val rectF = RectF()
        private val strokeRectF = RectF()

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return

            if (topCornerDp == 0f && bottomCornerDp == 0f) {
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
                return
            }

            val maxR = minOf(w * 0.5f, h)
            val topR = (topCornerDp * density).coerceAtMost(maxR)
            val bottomR = (bottomCornerDp * density).coerceAtMost(maxR)
            val radii = floatArrayOf(topR, topR, topR, topR, bottomR, bottomR, bottomR, bottomR)
            rectF.set(b)
            path.reset()
            path.addRoundRect(rectF, radii, Path.Direction.CW)
            canvas.drawPath(path, fillPaint)

            val half = strokePx * 0.5f
            val flatBottom = bottomCornerDp == 0f && topCornerDp > 0f
            val flatTop = topCornerDp == 0f && bottomCornerDp > 0f
            strokeRectF.set(
                b.left - strokePx,
                if (flatTop) b.top - strokePx else b.top + half,
                b.right + strokePx,
                if (flatBottom) b.bottom + strokePx else b.bottom - half
            )
            path.reset()
            path.addRoundRect(strokeRectF, radii, Path.Direction.CW)
            canvas.drawPath(path, borderStrokePaint)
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
        private val topCornerDp: Float,
        private val bottomCornerDp: Float,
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
        private val path = Path()
        private val fillRadii = FloatArray(8)
        private val rimRadii = FloatArray(8)
        private val strokeRadii = FloatArray(8)

        override fun onBoundsChange(bounds: Rect) {
            super.onBoundsChange(bounds)
            rect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
            val h = rect.height()
            if (rect.width() <= 0f || h <= 0f) return

            val halfStroke = strokePx * 0.5f
            val flatBottom = bottomCornerDp == 0f && topCornerDp > 0f
            val flatTop = topCornerDp == 0f && bottomCornerDp > 0f
            strokeRect.set(
                rect.left + halfStroke,
                if (flatTop) rect.top - strokePx else rect.top + halfStroke,
                rect.right - halfStroke,
                if (flatBottom) rect.bottom + strokePx else rect.bottom - halfStroke
            )
            val rimInset = strokePx + rimStrokePx * 0.5f
            rimRect.set(
                rect.left + rimInset,
                if (flatTop) rect.top - rimStrokePx else rect.top + rimInset,
                rect.right - rimInset,
                if (flatBottom) rect.bottom + rimStrokePx else rect.bottom - rimInset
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

        private fun setRadii(arr: FloatArray, topR: Float, bottomR: Float) {
            arr[0] = topR; arr[1] = topR
            arr[2] = topR; arr[3] = topR
            arr[4] = bottomR; arr[5] = bottomR
            arr[6] = bottomR; arr[7] = bottomR
        }

        override fun draw(canvas: Canvas) {
            val w = rect.width()
            val h = rect.height()
            if (w <= 0f || h <= 0f) return

            if (topCornerDp == bottomCornerDp) {
                val radius = (topCornerDp * density).coerceAtMost(minOf(w, h) * 0.5f)
                canvas.drawRoundRect(rect, radius, radius, fillPaint)
                canvas.drawRoundRect(rect, radius, radius, sheenPaint)

                val rimRadius = (radius - (strokePx + rimStrokePx * 0.5f)).coerceAtLeast(0f)
                canvas.drawRoundRect(rimRect, rimRadius, rimRadius, rimPaint)

                val strokeRadius = (radius - strokePx * 0.5f).coerceAtLeast(0f)
                canvas.drawRoundRect(strokeRect, strokeRadius, strokeRadius, strokePaint)
                return
            }

            val maxR = minOf(w * 0.5f, h)
            val topR = (topCornerDp * density).coerceAtMost(maxR)
            val bottomR = (bottomCornerDp * density).coerceAtMost(maxR)
            setRadii(fillRadii, topR, bottomR)
            path.reset()
            path.addRoundRect(rect, fillRadii, Path.Direction.CW)
            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, sheenPaint)

            val rimSubtract = strokePx + rimStrokePx * 0.5f
            val rimTopR = if (topR > 0f) (topR - rimSubtract).coerceAtLeast(0f) else 0f
            val rimBottomR = if (bottomR > 0f) (bottomR - rimSubtract).coerceAtLeast(0f) else 0f
            setRadii(rimRadii, rimTopR, rimBottomR)
            path.reset()
            path.addRoundRect(rimRect, rimRadii, Path.Direction.CW)
            canvas.drawPath(path, rimPaint)

            val strokeSubtract = strokePx * 0.5f
            val strokeTopR = if (topR > 0f) (topR - strokeSubtract).coerceAtLeast(0f) else 0f
            val strokeBottomR = if (bottomR > 0f) (bottomR - strokeSubtract).coerceAtLeast(0f) else 0f
            setRadii(strokeRadii, strokeTopR, strokeBottomR)
            path.reset()
            path.addRoundRect(strokeRect, strokeRadii, Path.Direction.CW)
            canvas.drawPath(path, strokePaint)
        }

        override fun getOutline(outline: Outline) {
            val w = bounds.width()
            val h = bounds.height()
            if (w <= 0 || h <= 0) return
            val maxR = minOf(w * 0.5f, h.toFloat())
            val topR = (topCornerDp * density).coerceAtMost(maxR)
            val bottomR = (bottomCornerDp * density).coerceAtMost(maxR)
            when {
                topR == bottomR -> outline.setRoundRect(bounds, topR)
                bottomR == 0f && topR > 0f -> {
                    outline.setRoundRect(0, 0, w, h + topR.toInt().coerceAtLeast(1), topR)
                }
                topR == 0f && bottomR > 0f -> {
                    outline.setRoundRect(0, -bottomR.toInt().coerceAtLeast(1), w, h, bottomR)
                }
                else -> outline.setRoundRect(bounds, minOf(topR, bottomR))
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

    fun applyFrostedBackdropSurface(
        view: FrostedBackdropView,
        backdropSource: BackdropSourceLayout?,
        style: PrefsManager.SurfaceStyle,
        isDark: Boolean,
        isIncognito: Boolean,
        opaqueSurfaceColor: Int,
        blurRadiusDp: Float = 28f,
        topCornerRadiusDp: Float = 24f,
        bottomCornerRadiusDp: Float = 24f,
        borderMode: FrostedBackdropView.BorderMode = FrostedBackdropView.BorderMode.ALL,
        accentTintColor: Int? = null
    ) {
        val prefs = PrefsManager(view.context)
        val tintedOpaque = if (accentTintColor != null && !isIncognito) {
            EvoThemeTokens.tintedOpaqueFill(opaqueSurfaceColor, accentTintColor, isDark)
        } else {
            opaqueSurfaceColor
        }
        val solidOpaque = Color.argb(
            255,
            Color.red(tintedOpaque),
            Color.green(tintedOpaque),
            Color.blue(tintedOpaque)
        )

        val blurAlpha = EvoThemeTokens.blurTintAlpha(prefs)
        val blurTint = when {
            isIncognito && !isDark -> Color.argb(blurAlpha, 232, 228, 248)
            isIncognito -> Color.argb(blurAlpha, 34, 24, 56)
            isDark -> Color.argb(blurAlpha, 24, 24, 28)
            else -> Color.argb(blurAlpha, 255, 255, 255)
        }
        val blendedBlurTint = if (accentTintColor != null && !isIncognito) {
            val r = (Color.red(blurTint) * 0.80f + Color.red(accentTintColor) * 0.20f).toInt().coerceIn(0, 255)
            val g = (Color.green(blurTint) * 0.80f + Color.green(accentTintColor) * 0.20f).toInt().coerceIn(0, 255)
            val b = (Color.blue(blurTint) * 0.80f + Color.blue(accentTintColor) * 0.20f).toInt().coerceIn(0, 255)
            Color.argb(Color.alpha(blurTint), r, g, b)
        } else {
            blurTint
        }

        val fallbackTint = when {
            isIncognito && !isDark -> Color.argb(232, 236, 234, 246)
            isIncognito -> Color.argb(232, 26, 20, 42)
            isDark -> Color.argb(230, 28, 28, 30)
            else -> Color.argb(230, 255, 255, 255)
        }

        val borderColor = when {
            style == PrefsManager.SurfaceStyle.OPAQUE && accentTintColor != null && !isIncognito -> {
                EvoThemeTokens.tintedOpaqueStroke(accentTintColor, isDark)
            }
            style == PrefsManager.SurfaceStyle.OPAQUE -> {
                if (isDark) Color.argb(44, 255, 255, 255) else Color.argb(150, 255, 255, 255)
            }
            isDark -> Color.parseColor("#20FFFFFF")
            else -> Color.argb(190, 255, 255, 255)
        }

        val windowClear = when {
            style == PrefsManager.SurfaceStyle.OPAQUE -> solidOpaque
            isIncognito && !isDark -> Color.parseColor("#E8E8EE")
            isIncognito -> Color.parseColor("#121118")
            isDark -> Color.BLACK
            else -> Color.WHITE
        }

        val isBlurRequested = style.isBlurLike()
        val liteMode = prefs.liteModeEnabled
        val canHardwareBlur = isBlurRequested && isBlurAllowed(view.context)
        val useOpaqueFallback = style == PrefsManager.SurfaceStyle.OPAQUE || liteMode
        val useOpaqueInnerGlow = (style == PrefsManager.SurfaceStyle.OPAQUE || useOpaqueFallback) &&
            prefs.opaqueRimGlowEnabled
        val opaqueSpec = if (useOpaqueInnerGlow) opaqueInnerGlowSpec(isDark, isIncognito) else null

        val opaqueRingColor = opaqueSpec?.ringColor ?: Color.TRANSPARENT
        val opaqueTopGlow = opaqueSpec?.topGlowColor ?: Color.TRANSPARENT
        val opaqueBotGlow = opaqueSpec?.bottomGlowColor ?: Color.TRANSPARENT
        val opaqueSpecTop = opaqueSpec?.rimTopColor ?: Color.TRANSPARENT
        val opaqueSpecBot = opaqueSpec?.rimBotColor ?: Color.TRANSPARENT
        val effectiveBorderColor = when {
            opaqueSpec != null && accentTintColor != null && !isIncognito ->
                EvoThemeTokens.tintedOpaqueStroke(accentTintColor, isDark)
            opaqueSpec != null -> opaqueSpec.rimMidColor
            else -> borderColor
        }

        view.configureSurface(
            source = if (canHardwareBlur) backdropSource else null,
            blurMode = canHardwareBlur,
            blurRadiusDp = blurRadiusDp,
            saturationBoost = 1.72f,
            tintOverlayColor = if (useOpaqueFallback) Color.TRANSPARENT else blendedBlurTint,
            fallbackFillColor = if (useOpaqueFallback) solidOpaque else fallbackTint,
            windowClearColor = windowClear,
            borderColor = effectiveBorderColor,
            borderWidthDp = if (useOpaqueInnerGlow) 0.9f else 0.75f,
            borderMode = borderMode,
            topCornerDp = topCornerRadiusDp,
            bottomCornerDp = bottomCornerRadiusDp,
            specularTopColor = opaqueSpecTop,
            specularBottomColor = opaqueSpecBot,
            opaqueInnerGlowEnabled = useOpaqueInnerGlow,
            opaqueInnerGlowRingColor = opaqueRingColor,
            opaqueInnerGlowTopColor = opaqueTopGlow,
            opaqueInnerGlowBottomColor = opaqueBotGlow
        )
    }

    fun applyBrandLogoSurface(
        imageView: ImageView,
        isDark: Boolean,
        cornerDp: Float = 8f,
        padHdp: Float = 6f,
        padVdp: Float = 3f
    ) {
        imageView.imageTintList = null
        if (isDark) {
            imageView.background = null
            imageView.setPadding(0, 0, 0, 0)
        } else {
            val d = imageView.resources.displayMetrics.density
            val padH = (padHdp * d).toInt().coerceAtLeast(1)
            val padV = (padVdp * d).toInt().coerceAtLeast(1)
            imageView.setPadding(padH, padV, padH, padV)
            imageView.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = cornerDp * d
                setColor(Color.argb(236, 20, 22, 27))
                setStroke((1f * d).toInt().coerceAtLeast(1), Color.argb(38, 0, 0, 0))
            }
        }
    }
}
