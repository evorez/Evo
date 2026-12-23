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

/**
 * Evo solid surface helper: rounded fills, hairline borders, rim glow, and soft shadows.
 * WebView page rendering stays untouched.
 */
object SurfaceHelper {

    val EMERALD_SECURITY: Int = Color.parseColor("#10B981")


    fun isLowRamDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return am?.isLowRamDevice == true
    }

    fun isPowerSaveMode(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isPowerSaveMode == true
    }

    fun fallbackSolidTranslucentColor(isDark: Boolean, isIncognito: Boolean = false): Int {
        return when {
            isIncognito && !isDark -> Color.argb(236, 238, 236, 248)
            isIncognito -> Color.argb(234, 26, 20, 40)
            isDark -> Color.argb(232, 28, 28, 30)   // #1C1C1E solid translucent fallback
            else -> Color.argb(232, 255, 255, 255)    // White solid translucent fallback
        }
    }

    /** The address-bar surface fill — the texture every element copies. */
    fun barOpaqueColor(isDark: Boolean, isIncognito: Boolean = false): Int {
        return when {
            isIncognito && !isDark -> Color.parseColor("#ECEAF4")
            isIncognito -> Color.parseColor("#1C1928")
            isDark -> Color.BLACK
            else -> Color.WHITE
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
     * Solid surface for Start Page containers and squircle tiles with subtle hairline border.
     */
    fun makeStartPageSurface(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 18f,
        accentColor: Int? = null,
        isIncognito: Boolean = false,
        fillOverride: Int? = null,
        borderColorOverride: Int? = null
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val rawFill = fillOverride ?: barOpaqueColor(isDark, isIncognito)
        val fill = if (fillOverride == null) {
            Color.argb(255, Color.red(rawFill), Color.green(rawFill), Color.blue(rawFill))
        } else {
            rawFill
        }
        return makeOpaqueInnerGlowDrawable(
            density = density,
            fillColor = fill,
            isDark = isDark,
            isIncognito = isIncognito,
            topCornerDp = cornerDp,
            bottomCornerDp = cornerDp,
            innerGlowEnabled = PrefsManager(context).opaqueRimGlowEnabled
        )
    }

    /**
     * Flat rounded surface drawable with 0.5dp hairline border and zero gradients.
     */
    fun makeSurface(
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
        val rawFill = fillOverride ?: barOpaqueColor(isDark, isIncognito)
        val fill = if (fillOverride == null) {
            Color.argb(255, Color.red(rawFill), Color.green(rawFill), Color.blue(rawFill))
        } else {
            rawFill
        }
        return makeOpaqueInnerGlowDrawable(
            density = density,
            fillColor = fill,
            isDark = isDark,
            isIncognito = isIncognito,
            topCornerDp = cornerDp,
            bottomCornerDp = cornerDp,
            leftCornersOnly = leftCornersOnly,
            topCornersOnly = topCornersOnly,
            innerGlowEnabled = PrefsManager(context).opaqueRimGlowEnabled
        )
    }

    /**
     * Crisp grouped card drawable for menu sheets.
     */
    fun makeMenuGroupCard(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 20f,
        accentColor: Int? = null,
        borderAlpha: Int = -1,
        isIncognito: Boolean = false
    ): Drawable {
        return makeSurface(
            context = context,
            isDark = isDark,
            cornerDp = cornerDp,
            isIncognito = isIncognito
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
     * Solid opaque surface drawable with feathered internal shadow/glow and crisp rim.
     */
    fun makeOpaqueInnerGlowDrawable(
        density: Float,
        fillColor: Int,
        isDark: Boolean,
        isIncognito: Boolean = false,
        topCornerDp: Float = 24f,
        bottomCornerDp: Float = 24f,
        innerGlowEnabled: Boolean = true,
        leftCornersOnly: Boolean = false,
        topCornersOnly: Boolean = false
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
                if (leftCornersOnly || topCornersOnly) {
                    val base = if (topCornerDp >= 900f) maxR else topCornerDp * density
                    val rr = (base - insetPx).coerceIn(0f, maxR)
                    val arr = cornerRadiiArray(rr, leftCornersOnly, topCornersOnly)
                    out.reset()
                    if (arr != null) {
                        out.addRoundRect(r, arr, Path.Direction.CW)
                    } else {
                        out.addRoundRect(r, rr, rr, Path.Direction.CW)
                    }
                    return
                }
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

            override fun getOutline(outline: android.graphics.Outline) {
                val b = bounds
                if (b.width() <= 0 || b.height() <= 0) return
                val r = if (leftCornersOnly || topCornersOnly) {
                    0f
                } else {
                    val maxR = minOf(b.width(), b.height()) * 0.5f
                    val byCorner = if (topCornerDp >= 900f || bottomCornerDp >= 900f) {
                        maxR
                    } else {
                        minOf(topCornerDp, bottomCornerDp) * density
                    }
                    byCorner.coerceIn(0f, maxR)
                }
                outline.setRoundRect(b.left, b.top, b.right, b.bottom, r)
            }
        }
    }

    /**
     * Hairline border-only rounded outline paint helpers.
     */
    private val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val outerEdgeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outerGlowPath = Path()
    private val outerGlowRect = RectF()
    private val outerGlowRadii = FloatArray(8)

    fun drawRoundedOuterGlow(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        topCornerPx: Float,
        bottomCornerPx: Float,
        radiusPx: Float,
        maxAlpha: Int = 140,
        isDark: Boolean = true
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
            outerGlowPaint.color =
                if (isDark) Color.argb(alpha, 255, 255, 255) else Color.argb(alpha, 0, 0, 0)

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

    fun drawEdgeOuterGlow(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        isTopEdge: Boolean,
        radiusPx: Float,
        maxAlpha: Int = 135,
        isDark: Boolean = true
    ) {
        if (right <= left || bottom <= top || radiusPx <= 0.5f || maxAlpha <= 0) return
        val glowRgb = if (isDark) 255 else 0
        val startColor = Color.argb(maxAlpha.coerceIn(0, 255), glowRgb, glowRgb, glowRgb)
        val midColor = Color.argb((maxAlpha * 0.40f).toInt().coerceIn(0, 255), glowRgb, glowRgb, glowRgb)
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

    /** Which corners of a surface frame carry the rounded mask. */
    enum class CornerMask { ALL, TOP_AND_SIDES, BOTTOM_AND_SIDES, NONE }

    /**
     * Renders a solid surface frame: opaque fill with hairline border + rim glow,
     * rounded outline clipping, and a soft shadow.
     */
    fun applySurfaceFrame(
        view: View,
        isDark: Boolean,
        isIncognito: Boolean,
        opaqueSurfaceColor: Int,
        topCornerRadiusDp: Float = 24f,
        bottomCornerRadiusDp: Float = 24f,
        borderMode: CornerMask = CornerMask.ALL,
        accentTintColor: Int? = null
    ) {
        val density = view.resources.displayMetrics.density
        val tinted = if (accentTintColor != null && !isIncognito) {
            EvoThemeTokens.tintedOpaqueFill(opaqueSurfaceColor, accentTintColor, isDark)
        } else {
            opaqueSurfaceColor
        }
        val fill = Color.argb(255, Color.red(tinted), Color.green(tinted), Color.blue(tinted))
        val glowEnabled = PrefsManager(view.context).opaqueRimGlowEnabled
        view.background = makeOpaqueInnerGlowDrawable(
            density = density,
            fillColor = fill,
            isDark = isDark,
            isIncognito = isIncognito,
            topCornerDp = topCornerRadiusDp,
            bottomCornerDp = bottomCornerRadiusDp,
            innerGlowEnabled = glowEnabled
        )
        val rT = topCornerRadiusDp * density
        val rB = bottomCornerRadiusDp * density
        val radius = when (borderMode) {
            CornerMask.TOP_AND_SIDES -> rT
            CornerMask.BOTTOM_AND_SIDES -> rB
            CornerMask.NONE -> 0f
            CornerMask.ALL -> minOf(rT, rB)
        }
        view.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: View, o: android.graphics.Outline) {
                if (v.width > 0 && v.height > 0) {
                    val maxR = minOf(v.width, v.height) / 2f
                    o.setRoundRect(0, 0, v.width, v.height, radius.coerceAtMost(maxR))
                }
            }
        }
        view.clipToOutline = true
        applySoftShadow(view, if (isDark) 0f else 4f, isDark = isDark)
    }

    fun applySoftShadow(view: View, cornerElevationDp: Float = 3f, isDark: Boolean = true) {
        if (view is LiquidGlassView) return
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
     * Secondary text/icon tint inside the floating address pill so placeholders
     * and icons maintain high contrast over both bright and dark pages.
     */
    fun secondarySurfaceColor(isDark: Boolean): Int {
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
     * Computes light vs dark icon directly from the composited tint luminance/contrast.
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
     * Solid bar drawable (zero translucency).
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
