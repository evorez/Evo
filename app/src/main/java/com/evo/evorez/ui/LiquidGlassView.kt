package com.evo.evorez.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import androidx.annotation.RequiresApi
import com.evo.evorez.PrefsManager
import com.evo.evorez.R

/**
 * Floating address-bar glass surface with GENUINE backdrop sampling: on API 31+ it reads the
 * live hardware RenderNode of the page content behind the bar (BackdropSourceLayout) and
 * applies RenderEffect blur + saturation, adaptive translucent tint, luminous edge highlight
 * and one soft floating shadow. Where backdrop sampling is unavailable (pre-API-31, or
 * graphics quality = off) it degrades to a lightweight translucent tint over the page —
 * never a solid pill. Morph capsule clipping is inherited from MorphClipFrameLayout.
 */
class LiquidGlassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : MorphClipFrameLayout(context, attrs, defStyleAttr), BackdropSamplingView {

    companion object {
        const val MODE_ADAPTIVE = 0
        const val MODE_LIGHT = 1
        const val MODE_DARK = 2
        const val MODE_AMOLED = 3
        const val QUALITY_HIGH = 0
        const val QUALITY_BALANCED = 1
        const val QUALITY_OFF = 2
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private class Api31Renderer {
        val blurNode = RenderNode("EvoFrostedSurface")
        var isRecording = false
        var cachedBlurSatEffect: RenderEffect? = null
        var cachedLiquidEffect: RenderEffect? = null
        var lastAppliedEffect: RenderEffect? = null

        var lastRadiusPx: Float = -1f
        var lastSaturation: Float = -1f

        private var liquidShader: Any? = null
        private var liquidShaderFailed = false
        private var lastRectL = Float.NaN
        private var lastRectT = Float.NaN
        private var lastRectR = Float.NaN
        private var lastRectB = Float.NaN
        private var lastTopR = -1f
        private var lastBottomR = -1f
        private var lastMaxW = -1f
        private var lastMaxH = -1f
        private var lastBezelPx = -1f
        private var lastRefractPx = -1f
        private var lastDispPx = -1f
        private var lastTintColor = 0
        private var lastIsDark = false
        private var lastIsSheet = false
        private var lastRimGlow = true

        fun ensureBlurSatEffect(radiusPx: Float, saturation: Float): RenderEffect {
            val existing = cachedBlurSatEffect
            if (existing != null && radiusPx == lastRadiusPx && saturation == lastSaturation) {
                return existing
            }
            val blurFx = RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
            val cm = ColorMatrix().apply { setSaturation(saturation) }
            val satFx = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
            val chained = RenderEffect.createChainEffect(blurFx, satFx)
            cachedBlurSatEffect = chained
            cachedLiquidEffect = null
            lastRadiusPx = radiusPx
            lastSaturation = saturation
            return chained
        }

        fun ensureEffect(
            radiusPx: Float,
            saturation: Float,
            liquidGlass: Boolean,
            rectL: Float,
            rectT: Float,
            rectR: Float,
            rectB: Float,
            topCornerPx: Float,
            bottomCornerPx: Float,
            maxW: Float,
            maxH: Float,
            bezelPx: Float,
            refractPx: Float,
            dispersionPx: Float,
            tintColor: Int,
            isDark: Boolean,
            isSheet: Boolean,
            rimGlow: Boolean
        ): Pair<RenderEffect, Boolean> {
            val blurSatFx = ensureBlurSatEffect(radiusPx, saturation)
            if (!liquidGlass || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || liquidShaderFailed) {
                return blurSatFx to false
            }
            val existingLiquid = cachedLiquidEffect
            if (existingLiquid != null &&
                rectL == lastRectL &&
                rectT == lastRectT &&
                rectR == lastRectR &&
                rectB == lastRectB &&
                topCornerPx == lastTopR &&
                bottomCornerPx == lastBottomR &&
                maxW == lastMaxW &&
                maxH == lastMaxH &&
                bezelPx == lastBezelPx &&
                refractPx == lastRefractPx &&
                dispersionPx == lastDispPx &&
                tintColor == lastTintColor &&
                isDark == lastIsDark &&
                isSheet == lastIsSheet &&
                rimGlow == lastRimGlow
            ) {
                return existingLiquid to true
            }
            return try {
                val shader = (liquidShader as? RuntimeShader)
                    ?: RuntimeShader(LIQUID_GLASS_AGSL).also { liquidShader = it }
                shader.setFloatUniform("uRect", rectL, rectT, rectR, rectB)
                shader.setFloatUniform("uMaxBounds", maxW.coerceAtLeast(1f), maxH.coerceAtLeast(1f))
                shader.setFloatUniform("uCornerRadii", topCornerPx, bottomCornerPx)
                shader.setFloatUniform("uBezelWidth", bezelPx)
                shader.setFloatUniform("uRefractStrength", refractPx)
                shader.setFloatUniform("uDispersion", dispersionPx)
                shader.setFloatUniform("uIsDark", if (isDark) 1f else 0f)
                val a = Color.alpha(tintColor) / 255f
                val r = Color.red(tintColor) / 255f
                val g = Color.green(tintColor) / 255f
                val b = Color.blue(tintColor) / 255f
                shader.setFloatUniform("uTint", r, g, b, a)
                shader.setFloatUniform("uRimSpecAlpha", if (!rimGlow) 0f else if (isDark) 0.28f else 0.42f)
                shader.setFloatUniform("uCoreSoftenPx", if (isSheet) 0f else radiusPx * 0.36f)
                val liquidFx = RenderEffect.createRuntimeShaderEffect(shader, "backdrop")
                val chained = RenderEffect.createChainEffect(liquidFx, blurSatFx)
                cachedLiquidEffect = chained
                lastRectL = rectL
                lastRectT = rectT
                lastRectR = rectR
                lastRectB = rectB
                lastTopR = topCornerPx
                lastBottomR = bottomCornerPx
                lastMaxW = maxW
                lastMaxH = maxH
                lastBezelPx = bezelPx
                lastRefractPx = refractPx
                lastDispPx = dispersionPx
                lastTintColor = tintColor
                lastIsDark = isDark
                lastIsSheet = isSheet
                lastRimGlow = rimGlow
                chained to true
            } catch (_: Throwable) {
                liquidShaderFailed = true
                blurSatFx to false
            }
        }

        companion object {
            private const val LIQUID_GLASS_AGSL = """
                uniform shader backdrop;
                uniform float4 uRect;
                uniform float2 uMaxBounds;
                uniform float2 uCornerRadii;
                uniform float uBezelWidth;
                uniform float uRefractStrength;
                uniform float uDispersion;
                uniform float uIsDark;
                uniform float4 uTint;
                uniform float uRimSpecAlpha;
                uniform float uCoreSoftenPx;

                float sdRoundedBox(float2 p, float2 halfSize, float2 topBottomR) {
                    float r = (p.y < 0.0) ? topBottomR.x : topBottomR.y;
                    r = min(r, min(halfSize.x, halfSize.y));
                    float2 q = abs(p) - (halfSize - float2(r));
                    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
                }

                half4 main(float2 fragCoord) {
                    float2 rectSize = max(uRect.zw - uRect.xy, float2(2.0));
                    float2 center = 0.5 * (uRect.xy + uRect.zw);
                    float2 halfSize = 0.5 * rectSize;
                    float2 p = fragCoord - center;

                    float sd = sdRoundedBox(p, halfSize, uCornerRadii);
                    if (sd > 2.0) {
                        return half4(backdrop.eval(clamp(fragCoord, float2(0.0), uMaxBounds)));
                    }

                    float depth = max(-sd, 0.0);
                    float eps = 1.5;
                    float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, uCornerRadii)
                             - sdRoundedBox(p - float2(eps, 0.0), halfSize, uCornerRadii);
                    float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, uCornerRadii)
                             - sdRoundedBox(p - float2(0.0, eps), halfSize, uCornerRadii);
                    float2 grad = float2(dx, dy);
                    float gLen = length(grad);
                    float2 n = (gLen > 0.0001) ? (grad / gLen) : float2(0.0, -1.0);

                    float bezel = min(max(uBezelWidth, 1.0), min(halfSize.x, halfSize.y) * 0.72);
                    float t = clamp(1.0 - depth / bezel, 0.0, 1.0);
                    float lensSlope = sin(t * 1.5707963);

                    // Clean Apple App Store plano-convex lens refraction:
                    // - Smooth inward edge bending (-n) stays strictly inside behind-glass pixels
                    // - Gentle capsule dome magnification (-normP) curves lines across the whole pill
                    float2 normP = p / max(halfSize, float2(1.0));
                    float2 edgeBend = -n * (uRefractStrength * lensSlope * 0.85);
                    float2 domeMagnify = -normP * (uRefractStrength * 0.24 * (1.0 - t * 0.35));
                    float2 dispOffset = -n * (uDispersion * pow(t, 2.2));

                    float2 baseCoord = clamp(fragCoord + edgeBend + domeMagnify, float2(0.0), uMaxBounds);
                    float2 rCoord = clamp(baseCoord + dispOffset, float2(0.0), uMaxBounds);
                    float2 bCoord = clamp(baseCoord - dispOffset, float2(0.0), uMaxBounds);

                    half4 cR = backdrop.eval(rCoord);
                    half4 cG = backdrop.eval(baseCoord);
                    half4 cB = backdrop.eval(bCoord);
                    half3 refracted = half3(cR.r, cG.g, cB.b);

                    // Smooth interior softness while keeping curved rim refraction crisp
                    float coreMask = smoothstep(0.65, 0.08, t);
                    if (uCoreSoftenPx > 0.5 && coreMask > 0.02) {
                        float s = uCoreSoftenPx * coreMask;
                        half3 avgCore = (
                            backdrop.eval(clamp(baseCoord + float2(s, s), float2(0.0), uMaxBounds)).rgb +
                            backdrop.eval(clamp(baseCoord + float2(-s, s), float2(0.0), uMaxBounds)).rgb +
                            backdrop.eval(clamp(baseCoord + float2(s, -s), float2(0.0), uMaxBounds)).rgb +
                            backdrop.eval(clamp(baseCoord + float2(-s, -s), float2(0.0), uMaxBounds)).rgb
                        ) * half(0.25);
                        refracted = mix(refracted, avgCore, half(0.45 * coreMask));
                    }

                    // Translucent glass wash (25% tint)
                    half3 glassColor = mix(refracted, half3(uTint.rgb), half(uTint.a));

                    // Luminous internal bezel thickness bounce + Apple diagonal specular caustics
                    float glowMask = clamp(uRimSpecAlpha * 100.0, 0.0, 1.0);
                    float innerBounce = pow(t, 1.45) * (1.0 - pow(t, 3.2));
                    glassColor += half3(innerBounce * (uIsDark > 0.5 ? 0.055 : 0.085) * glowMask);

                    float diagTopLeft = clamp(-n.x * 0.52 - n.y * 0.85, 0.0, 1.0);
                    float diagBotRight = clamp(n.x * 0.52 + n.y * 0.85, 0.0, 1.0);
                    float rimMask = pow(t, 3.0);
                    float specular = rimMask * (pow(diagTopLeft, 1.45) + pow(diagBotRight, 1.8) * 0.62) * uRimSpecAlpha;
                    glassColor += half3(specular);

                    float upperSheen = clamp(1.0 - (p.y + halfSize.y) / max(rectSize.y * 0.48, 1.0), 0.0, 1.0);
                    glassColor += half3(upperSheen * upperSheen * (uIsDark > 0.5 ? 0.04 : 0.065) * glowMask);

                    return half4(clamp(glassColor, half3(0.0), half3(1.0)), half(1.0));
                }
            """
        }
    }

    private val api31Renderer: Api31Renderer? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Api31Renderer() else null

    private var backdropSource: BackdropSourceLayout? = null
    private var registered = false

    private var glassTransparency = 35
    private var glassBlurDp = 28f
    private var glassShadowPct = 50
    private var glassBorderPct = 60
    private var glassTintRgb = 0
    private var glassMode = MODE_ADAPTIVE
    private var glassQuality = QUALITY_HIGH
    private var glassTopCornerDp = 999f
    private var glassBottomCornerDp = 999f

    private val glassShape = Path()
    private val glassFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glassEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val srcLoc = IntArray(2)
    private val selfLoc = IntArray(2)

    /**
     * Whether this instance paints its glass surface at all. Exactly one layer is active
     * per mode: in the floating (top) layout the three pill surfaces are active and the
     * full-width wrapper stays visually transparent; in unified dock mode the wrapper is
     * the single surface and the inner pills stay silent. Kills ghost/nested layers.
     */
    var glassActive: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            if (!value) elevation = 0f
            invalidate()
        }

    /** Per-view corner shape (dock edges vs full capsule). Capsule =999. */
    fun setGlassCorners(topDp: Float, bottomDp: Float) {
        if (!glassActive) return
        if (glassTopCornerDp == topDp && glassBottomCornerDp == bottomDp) return
        glassTopCornerDp = topDp
        glassBottomCornerDp = bottomDp
        updateGlassOutline()
        invalidate()
    }

    /** Reads the Floating Address Bar preferences and applies shape/shadow/outline. */
    fun configureFromPrefs() {
        if (!glassActive) {
            elevation = 0f
            return
        }
        val prefs = PrefsManager(context)
        glassTransparency = prefs.fbGlassTransparency
        glassBlurDp = prefs.fbBlurRadiusDp
        glassShadowPct = prefs.fbShadowIntensity
        glassBorderPct = prefs.fbBorderHighlight
        glassTintRgb = prefs.fbTintColor
        glassMode = prefs.fbMode
        glassQuality = prefs.fbQuality
        applyShadowFromPrefs()
        updateGlassOutline()
        invalidate()
    }

    private fun applyShadowFromPrefs() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            elevation = 0f
            return
        }
        if (glassShadowPct <= 0) {
            elevation = 0f
            outlineAmbientShadowColor = Color.TRANSPARENT
            outlineSpotShadowColor = Color.TRANSPARENT
            return
        }
        val density = resources.displayMetrics.density
        elevation = (glassShadowPct / 100f) * 10f * density
        val ambientA = (glassShadowPct * 1.1f).toInt().coerceIn(0, 140)
        val spotA = (glassShadowPct * 1.7f).toInt().coerceIn(0, 190)
        outlineAmbientShadowColor = Color.argb(ambientA, 0, 0, 0)
        outlineSpotShadowColor = Color.argb(spotA, 0, 0, 0)
    }

    private fun resolveGlassDark(): Boolean = when (glassMode) {
        MODE_LIGHT -> false
        MODE_DARK, MODE_AMOLED -> true
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    /** ARGB tint: transparency percent over mode-aware base color. */
    private fun tintColor(): Int {
        val alpha = ((100 - glassTransparency) * 255 / 100).coerceIn(8, 255)
        val rgb = when {
            glassTintRgb != 0 -> glassTintRgb
            glassMode == MODE_AMOLED -> 0x000000
            resolveGlassDark() -> 0x202124
            else -> 0xF5F5F7
        }
        return Color.argb(alpha, Color.red(rgb), Color.green(rgb), Color.blue(rgb))
    }

    private fun cornerPxFor(rect: RectF, top: Boolean): Float {
        if (isMorphClipping()) return activeMorphCornerRadiusPx()
        val maxR = minOf(rect.width() * 0.5f, rect.height() * 0.5f)
        val dp = if (top) glassTopCornerDp else glassBottomCornerDp
        return if (dp >= 900f) maxR else (dp * resources.displayMetrics.density).coerceIn(0f, maxR)
    }

    private fun buildGlassShape(rect: RectF, insetPx: Float, out: Path) {
        val density = resources.displayMetrics.density
        val maxR = minOf(rect.width() * 0.5f, rect.height() * 0.5f)
        out.reset()
        if (isMorphClipping()) {
            val r = (activeMorphCornerRadiusPx() - insetPx).coerceIn(0f, maxR)
            val l = rect.left + insetPx
            val t = rect.top + insetPx
            val rr = rect.right - insetPx
            val b = rect.bottom - insetPx
            if (rr <= l || b <= t) {
                out.addRect(0f, 0f, 0f, 0f, Path.Direction.CW)
            } else {
                out.addRoundRect(l, t, rr, b, r, r, Path.Direction.CW)
            }
            return
        }
        val tBase = if (glassTopCornerDp >= 900f) maxR else glassTopCornerDp * density
        val bBase = if (glassBottomCornerDp >= 900f) maxR else glassBottomCornerDp * density
        val tR = (tBase - insetPx).coerceIn(0f, maxR)
        val bR = (bBase - insetPx).coerceIn(0f, maxR)
        val l = rect.left + insetPx
        val t = rect.top + insetPx
        val rr = rect.right - insetPx
        val b = rect.bottom - insetPx
        if (rr <= l || b <= t) {
            out.addRect(0f, 0f, 0f, 0f, Path.Direction.CW)
            return
        }
        val radii = floatArrayOf(tR, tR, tR, tR, bR, bR, bR, bR)
        out.addRoundRect(l, t, rr, b, radii, Path.Direction.CW)
    }

    /**
     * Blur unavailable/failed → frosted fallback: the same tint forced to at least 70%
     * opacity so the surface is ALWAYS visibly defined (never an invisible toolbar).
     */
    private fun frostedFillColor(): Int {
        val c = tintColor()
        val alpha = Color.alpha(c).coerceAtLeast(178)
        return Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
    }

    /** Phase4 debug: one-line status pushed to the on-screen overlay (active surfaces only). */
    var debugSink: ((String) -> Unit)? = null
    private var lastDebugLine = ""

    private fun reportDebug(blurActive: Boolean) {
        val sink = debugSink ?: return
        val src = backdropSource
        val sampling = src != null && src.isAttachedToWindow && src.isShown
        val tintPct = Color.alpha(tintColor()) * 100 / 255
        val q = when (glassQuality) {
            QUALITY_OFF -> "O"
            QUALITY_BALANCED -> "B"
            else -> "H"
        }
        val line = "src=" + (if (sampling) "on" else "OFF") +
            " blur=" + (if (blurActive) "on" else "off") +
            " fb=" + (if (blurActive) "-" else "on") +
            " tint=$tintPct% q=$q"
        if (line == lastDebugLine) return
        lastDebugLine = line
        sink(line)
    }

    private fun drawEdgeHighlight(canvas: Canvas, rect: RectF) {
        if (glassBorderPct <= 0) return
        val density = resources.displayMetrics.density
        val a = (glassBorderPct * 1.5f).toInt().coerceIn(0, 150)
        glassEdge.strokeWidth = (0.9f * density).coerceAtLeast(1f)
        glassEdge.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            intArrayOf(
                Color.argb(a, 255, 255, 255),
                Color.argb((a * 0.35f).toInt(), 255, 255, 255),
                Color.argb((a * 0.10f).toInt(), 255, 255, 255)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        buildGlassShape(rect, glassEdge.strokeWidth * 0.5f, glassShape)
        canvas.drawPath(glassShape, glassEdge)
        glassEdge.shader = null
    }

    override fun isActiveBlur(): Boolean =
        glassActive && isAttachedToWindow && isShown &&
            glassQuality != QUALITY_OFF && api31Renderer != null

    // ---- Finger-following horizontal swipe (tab switching) + elastic press feedback ----
    /** dx in px, phase: 0 = grab, 1 = move, 2 = release/cancel. */
    var horizontalSwipeListener: ((dx: Float, phase: Int) -> Unit)? = null
    private var swipeStartX = 0f
    private var swipeStartY = 0f
    private var swipeActive = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                swipeStartX = ev.x
                swipeStartY = ev.y
                swipeActive = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!swipeActive && horizontalSwipeListener != null && findFocus() == null) {
                    val dx = ev.x - swipeStartX
                    val dy = ev.y - swipeStartY
                    val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
                    if (kotlin.math.abs(dx) > slop * 2 && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.5f) {
                        swipeActive = true
                        horizontalSwipeListener?.invoke(dx, 0)
                        return true
                    }
                }
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (swipeActive) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    horizontalSwipeListener?.invoke(ev.x - swipeStartX, 1)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    horizontalSwipeListener?.invoke(ev.x - swipeStartX, 2)
                    swipeActive = false
                    return true
                }
            }
        }
        return super.onTouchEvent(ev)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animate().scaleX(0.97f).scaleY(0.97f).setDuration(90L).start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                animate().scaleX(1f).scaleY(1f).setDuration(220L)
                    .setInterpolator(android.view.animation.OvershootInterpolator(1.3f)).start()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!registered) {
            val src = rootView.findViewById<BackdropSourceLayout>(R.id.browserBackdropSource)
            if (src != null) {
                backdropSource = src
                src.registerObserver(this)
                registered = true
            }
        }
        configureFromPrefs()
    }

    override fun onDetachedFromWindow() {
        backdropSource?.unregisterObserver(this)
        backdropSource = null
        registered = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (!glassActive) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val morphRect = currentMorphRect()
        val activeRect = if (morphRect != null && morphRect.width() > 0f && morphRect.height() > 0f) {
            morphRect
        } else {
            RectF(0f, 0f, w, h)
        }
        val density = resources.displayMetrics.density
        val renderer = api31Renderer
        val src = backdropSource

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            renderer != null &&
            glassQuality != QUALITY_OFF &&
            src != null &&
            src.isAttachedToWindow &&
            src.isShown &&
            canvas.isHardwareAccelerated
        ) {
            val srcNode = src.getRenderNode()
            if (srcNode != null && src.width > 0 && src.height > 0 && srcNode.hasDisplayList()) {
                var drewSample = false
                try {
                    src.getLocationInWindow(srcLoc)
                    getLocationInWindow(selfLoc)
                    val offsetX = (selfLoc[0] - srcLoc[0]).toFloat()
                    val offsetY = (selfLoc[1] - srcLoc[1]).toFloat()

                    val radiusPx = (glassBlurDp * density).coerceIn(1f, 160f)
                    val (effect, usedShaderTint) = renderer.ensureEffect(
                        radiusPx = radiusPx,
                        saturation = 1.18f,
                        liquidGlass = glassQuality == QUALITY_HIGH,
                        rectL = activeRect.left,
                        rectT = activeRect.top,
                        rectR = activeRect.right,
                        rectB = activeRect.bottom,
                        topCornerPx = cornerPxFor(activeRect, top = true),
                        bottomCornerPx = cornerPxFor(activeRect, top = false),
                        maxW = (src.width - 1).toFloat(),
                        maxH = (src.height - 1).toFloat(),
                        bezelPx = (0.4f + glassBorderPct / 100f * 1.2f) * density,
                        refractPx = (glassBorderPct / 100f * 3f) * density,
                        dispersionPx = 0.6f * density,
                        tintColor = tintColor(),
                        isDark = resolveGlassDark(),
                        isSheet = false,
                        rimGlow = glassBorderPct > 0
                    )

                    val bNode = renderer.blurNode
                    var blurReady = false
                    if (!renderer.isRecording) {
                        try {
                            bNode.setPosition(0, 0, src.width, src.height)
                            bNode.translationX = -offsetX
                            bNode.translationY = -offsetY
                            val rec = bNode.beginRecording()
                            renderer.isRecording = true
                            try {
                                rec.drawRenderNode(srcNode)
                            } finally {
                                renderer.isRecording = false
                                bNode.endRecording()
                            }
                            bNode.setRenderEffect(effect)
                            renderer.lastAppliedEffect = effect
                            blurReady = bNode.hasDisplayList()
                        } catch (_: Throwable) {
                            blurReady = false
                        }
                    }

                    if (blurReady) {
                        val save = canvas.save()
                        try {
                            buildGlassShape(activeRect, 0f, glassShape)
                            canvas.clipPath(glassShape)
                            canvas.drawRenderNode(bNode)
                            if (!usedShaderTint) {
                                glassFill.color = tintColor()
                                canvas.drawRect(activeRect, glassFill)
                            }
                            drawEdgeHighlight(canvas, activeRect)
                            drewSample = true
                        } catch (_: Throwable) {
                            drewSample = false
                        } finally {
                            canvas.restoreToCount(save)
                        }
                    }
                } catch (_: Throwable) {
                    drewSample = false
                }
                if (drewSample) {
                    reportDebug(true)
                    return
                }
            } else {
                postInvalidateOnAnimation()
            }
        }

        // Frosted fallback: sufficiently opaque so failed sampling never hides the toolbar.
        val save = canvas.save()
        try {
            buildGlassShape(activeRect, 0f, glassShape)
            canvas.clipPath(glassShape)
            glassFill.color = frostedFillColor()
            canvas.drawRect(activeRect, glassFill)
            drawEdgeHighlight(canvas, activeRect)
        } finally {
            canvas.restoreToCount(save)
        }
        reportDebug(false)
    }

    private fun updateGlassOutline() {
        if (isMorphClipping()) return
        val density = resources.displayMetrics.density
        val rT = if (glassTopCornerDp >= 900f) Float.MAX_VALUE else glassTopCornerDp * density
        val rB = if (glassBottomCornerDp >= 900f) Float.MAX_VALUE else glassBottomCornerDp * density
        val radius = minOf(rT, rB)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                if (v.width > 0 && v.height > 0) {
                    val maxR = minOf(v.width, v.height) / 2f
                    val r = if (radius == Float.MAX_VALUE) maxR else radius.coerceAtMost(maxR)
                    outline.setRoundRect(0, 0, v.width, v.height, r)
                }
            }
        }
        clipToOutline = true
    }
}
