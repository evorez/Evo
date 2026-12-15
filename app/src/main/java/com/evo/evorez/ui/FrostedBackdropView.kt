package com.evo.evorez.ui

import android.content.Context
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
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import com.evo.evorez.PrefsManager

/**
 * True iOS-style frosted glass backdrop surface (API 31+ RenderEffect blur + saturation boost,
 * thin 12-18% tint, 1dp hairline border) with higher-alpha tint fallback on API < 31 and solid
 * zero-transparency theme surface support for Opaque mode.
 */
class FrostedBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    enum class BorderMode {
        ALL,
        TOP_EDGE_ONLY,
        BOTTOM_EDGE_ONLY,
        TOP_AND_SIDES,
        BOTTOM_AND_SIDES,
        NONE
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
            // M26: NaN survives coerceIn and would crash createBlurEffect mid-frame — sanitize first.
            val safeRadius = if (radiusPx.isFinite()) radiusPx.coerceIn(1f, 160f) else 28f
            if (existing != null && safeRadius == lastRadiusPx && saturation == lastSaturation) {
                return existing
            }
            return try {
                val blurFx = RenderEffect.createBlurEffect(safeRadius, safeRadius, Shader.TileMode.CLAMP)
                val cm = ColorMatrix().apply { setSaturation(saturation) }
                val satFx = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
                val chained = RenderEffect.createChainEffect(blurFx, satFx)
                cachedBlurSatEffect = chained
                cachedLiquidEffect = null
                lastRadiusPx = safeRadius
                lastSaturation = saturation
                chained
            } catch (_: Throwable) {
                // M26: any effect-creation failure degrades to identity instead of crashing the app.
                val identity = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(ColorMatrix()))
                cachedBlurSatEffect = identity
                cachedLiquidEffect = null
                lastRadiusPx = safeRadius
                lastSaturation = saturation
                identity
            }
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

    private var sourceLayout: BackdropSourceLayout? = null
    private var blurRequested = false
    private var blurAutoUpdateEnabled = true
    private var blurRadiusDp = 28f
    private var frostScale = 1f
    private var saturationBoost = 1.70f
    private var tintOverlayColor = Color.TRANSPARENT
    private var fallbackFillColor = Color.TRANSPARENT
    private var windowClearColor = Color.TRANSPARENT
    private var borderColor = Color.TRANSPARENT
    private var borderWidthDp = 1f
    private var borderMode = BorderMode.ALL
    private var topCornerDp = 24f
    private var bottomCornerDp = 24f
    private var liquidGlassEnabled = false
    private var refractionBezelDp = 18f
    private var refractionStrengthDp = 14f
    private var dispersionDp = 2.8f
    private var isDarkTheme = false
    private var isSheetGlass = false
    private var specularTopColor = Color.TRANSPARENT
    private var specularBottomColor = Color.TRANSPARENT
    private var innerDepthRimColor = Color.TRANSPARENT
    private var opaqueInnerGlowEnabled = false
    private var opaqueInnerGlowRingColor = Color.TRANSPARENT
    private var opaqueInnerGlowTopColor = Color.TRANSPARENT
    private var opaqueInnerGlowBottomColor = Color.TRANSPARENT
    private var cachedGlowGradLeft = Float.NaN
    private var cachedGlowGradTop = Float.NaN
    private var cachedGlowGradBottom = Float.NaN
    private var cachedGlowTopColor = 0
    private var cachedGlowBotColor = 0
    private var cachedGlowShader: LinearGradient? = null
    private val opaqueGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val opaqueRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val opaqueGlowRect = RectF()
    private val opaqueGlowPath = Path()
    private var cachedRimGradLeft = Float.NaN
    private var cachedRimGradRight = Float.NaN
    private var cachedRimGradTop = Float.NaN
    private var cachedRimGradBottom = Float.NaN
    private var cachedRimSpecTop = 0
    private var cachedRimSpecMid = 0
    private var cachedRimSpecBot = 0
    private var cachedRimShader: LinearGradient? = null

    private val srcLoc = IntArray(2)
    private val selfLoc = IntArray(2)
    private var lastTrackedX = Int.MIN_VALUE
    private var lastTrackedY = Int.MIN_VALUE

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shapePath = Path()
    private val morphClipPath = Path()
    private val shapeRect = RectF()
    private val borderRect = RectF()
    private val morphDrawRect = RectF()
    private var morphDrawBoundsActive = false
    private var morphCornerRadiusPx = 0f
    private var morphTouchExpandTopPx = 0f
    private val radii = FloatArray(8)
    private val progressDrawable = PillProgressBorderDrawable(
        density = resources.displayMetrics.density,
        topCornerDp = topCornerDp,
        bottomCornerDp = bottomCornerDp
    ).apply {
        onInvalidateCallback = { invalidate() }
    }

    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        if (isActiveBlur() && isShown) {
            val src = sourceLayout
            if (src != null) {
                src.getLocationInWindow(srcLoc)
                getLocationInWindow(selfLoc)
                val dx = selfLoc[0] - srcLoc[0]
                val dy = selfLoc[1] - srcLoc[1]
                if (dx != lastTrackedX || dy != lastTrackedY) {
                    lastTrackedX = dx
                    lastTrackedY = dy
                    invalidate()
                }
            }
        }
        true
    }
    private var preDrawAttached = false

    init {
        setWillNotDraw(false)
    }

    fun isActiveBlur(): Boolean {
        return blurRequested &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            sourceLayout != null
    }

    fun configureSurface(
        source: BackdropSourceLayout?,
        blurMode: Boolean,
        blurRadiusDp: Float = 28f,
        saturationBoost: Float = 1.70f,
        tintOverlayColor: Int,
        fallbackFillColor: Int,
        windowClearColor: Int,
        borderColor: Int,
        borderWidthDp: Float = 1f,
        borderMode: BorderMode = BorderMode.ALL,
        topCornerDp: Float = 24f,
        bottomCornerDp: Float = 24f,
        liquidGlassEnabled: Boolean = false,
        refractionBezelDp: Float = 18f,
        refractionStrengthDp: Float = 14f,
        dispersionDp: Float = 2.8f,
        isDarkTheme: Boolean = false,
        isSheetGlass: Boolean = false,
        specularTopColor: Int = Color.TRANSPARENT,
        specularBottomColor: Int = Color.TRANSPARENT,
        innerDepthRimColor: Int = Color.TRANSPARENT,
        opaqueInnerGlowEnabled: Boolean = false,
        opaqueInnerGlowRingColor: Int = Color.TRANSPARENT,
        opaqueInnerGlowTopColor: Int = Color.TRANSPARENT,
        opaqueInnerGlowBottomColor: Int = Color.TRANSPARENT
    ) {
        val oldSource = this.sourceLayout
        if (oldSource != null && oldSource !== source) {
            oldSource.unregisterObserver(this)
        }
        this.sourceLayout = source
        this.blurRequested = blurMode
        this.blurRadiusDp = blurRadiusDp
        frostScale = EvoThemeTokens.blurFrostScale(PrefsManager(context).evoBlurTransparency)
        this.saturationBoost = saturationBoost
        this.tintOverlayColor = tintOverlayColor
        this.fallbackFillColor = fallbackFillColor
        this.windowClearColor = windowClearColor
        this.borderColor = borderColor
        this.borderWidthDp = borderWidthDp
        this.borderMode = borderMode
        this.topCornerDp = topCornerDp
        this.bottomCornerDp = bottomCornerDp
        this.liquidGlassEnabled = liquidGlassEnabled
        this.refractionBezelDp = refractionBezelDp
        this.refractionStrengthDp = refractionStrengthDp
        this.dispersionDp = dispersionDp
        this.isDarkTheme = isDarkTheme
        this.isSheetGlass = isSheetGlass
        this.specularTopColor = specularTopColor
        this.specularBottomColor = specularBottomColor
        this.innerDepthRimColor = innerDepthRimColor
        this.opaqueInnerGlowEnabled = opaqueInnerGlowEnabled
        this.opaqueInnerGlowRingColor = opaqueInnerGlowRingColor
        this.opaqueInnerGlowTopColor = opaqueInnerGlowTopColor
        this.opaqueInnerGlowBottomColor = opaqueInnerGlowBottomColor
        this.cachedGlowGradLeft = Float.NaN
        this.cachedGlowGradTop = Float.NaN
        this.cachedGlowGradBottom = Float.NaN
        this.cachedGlowShader = null
        this.cachedRimGradLeft = Float.NaN
        this.cachedRimGradRight = Float.NaN
        this.cachedRimGradTop = Float.NaN
        progressDrawable.setCornerRadiiDp(topCornerDp, bottomCornerDp)

        if (source != null && blurMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            source.registerObserver(this)
        } else {
            source?.unregisterObserver(this)
        }

        updateOutlineAndClipping()
        syncPreDrawListener()
        invalidate()
    }

    fun setBackdropBlurPaused(paused: Boolean) {
        if (paused) {
            detachPreDrawListener()
        } else {
            syncPreDrawListener()
        }
        invalidate()
    }

    fun setBlurAutoUpdate(enabled: Boolean) {
        if (blurAutoUpdateEnabled == enabled) return
        blurAutoUpdateEnabled = enabled
        setBackdropBlurPaused(!enabled)
    }

    fun setCapsuleCornerRadiiDp(cornerDp: Float) {
        if (topCornerDp == cornerDp && bottomCornerDp == cornerDp) return
        topCornerDp = cornerDp
        bottomCornerDp = cornerDp
        progressDrawable.setCornerRadiiDp(cornerDp, cornerDp)
        if (!morphDrawBoundsActive) {
            invalidateOutline()
        }
        invalidate()
    }

    fun setMorphDrawBounds(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cornerRadiusPx: Float,
        touchExpandTopPx: Float = 0f
    ) {
        val clampedR = cornerRadiusPx.coerceAtLeast(0f)
        val clampedExpand = touchExpandTopPx.coerceAtLeast(0f)
        val changed = !morphDrawBoundsActive ||
            morphDrawRect.left != left ||
            morphDrawRect.top != top ||
            morphDrawRect.right != right ||
            morphDrawRect.bottom != bottom ||
            morphCornerRadiusPx != clampedR ||
            morphTouchExpandTopPx != clampedExpand
        morphDrawBoundsActive = true
        morphDrawRect.set(left, top, right, bottom)
        morphCornerRadiusPx = clampedR
        morphTouchExpandTopPx = clampedExpand
        if (clipToOutline) {
            clipToOutline = false
        }
        background?.let { bg ->
            val bL = left.toInt()
            val bT = top.toInt()
            val bR = right.toInt()
            val bB = bottom.toInt()
            if (bg.bounds.left != bL || bg.bounds.top != bT || bg.bounds.right != bR || bg.bounds.bottom != bB) {
                bg.setBounds(bL, bT, bR, bB)
            }
            if (bg is android.graphics.drawable.GradientDrawable) {
                bg.cornerRadius = clampedR
            }
        }
        if (changed) {
            invalidate()
            invalidateGlowAncestor()
        }
    }

    fun clearMorphDrawBounds() {
        if (!morphDrawBoundsActive) return
        morphDrawBoundsActive = false
        morphTouchExpandTopPx = 0f
        background?.let { bg ->
            if (width > 0 && height > 0) {
                bg.setBounds(0, 0, width, height)
            }
        }
        updateOutlineAndClipping()
        invalidate()
        invalidateGlowAncestor()
    }

    fun activeMorphCornerRadiusPx(): Float = morphCornerRadiusPx

    fun invalidateGlowAncestor() {
        var cur = parent as? View
        while (cur != null) {
            if (cur is ToolbarGlowFrameLayout) {
                cur.invalidate()
                return
            }
            cur = cur.parent as? View
        }
    }

    fun copyMorphHitRect(outRect: android.graphics.Rect): Boolean {
        if (!morphDrawBoundsActive || morphDrawRect.isEmpty) return false
        outRect.set(
            morphDrawRect.left.toInt(),
            morphDrawRect.top.toInt(),
            morphDrawRect.right.toInt(),
            morphDrawRect.bottom.toInt()
        )
        return !outRect.isEmpty
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (morphDrawBoundsActive && ev.actionMasked == MotionEvent.ACTION_DOWN) {
            val inX = ev.x >= morphDrawRect.left && ev.x <= morphDrawRect.right
            val inY = ev.y >= (morphDrawRect.top - morphTouchExpandTopPx) && ev.y <= morphDrawRect.bottom
            if (!inX || !inY) {
                return false
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun updateOutlineAndClipping() {
        if (morphDrawBoundsActive) {
            clipToOutline = false
            return
        }
        val density = resources.displayMetrics.density
        val topR = topCornerDp
        val bottomR = bottomCornerDp
        when {
            topR > 0f && bottomR > 0f && topR == bottomR -> {
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        if (view.width > 0 && view.height > 0) {
                            val currentTopR = this@FrostedBackdropView.topCornerDp
                            val isFullCapsule = currentTopR >= 900f
                            val effectiveR = if (isFullCapsule) {
                                minOf(view.width, view.height) * 0.5f
                            } else {
                                (currentTopR * density).coerceIn(0f, minOf(view.width, view.height) * 0.5f)
                            }
                            outline.setRoundRect(0, 0, view.width, view.height, effectiveR.coerceAtLeast(0f))
                        }
                    }
                }
                clipToOutline = true
            }
            topR > 0f && bottomR == 0f -> {
                val rPx = (topR * density).toInt().coerceAtLeast(1)
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        if (view.width > 0 && view.height > 0) {
                            outline.setRoundRect(0, 0, view.width, view.height + rPx, rPx.toFloat())
                        }
                    }
                }
                clipToOutline = true
            }
            topR == 0f && bottomR > 0f -> {
                val rPx = (bottomR * density).toInt().coerceAtLeast(1)
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        if (view.width > 0 && view.height > 0) {
                            outline.setRoundRect(0, -rPx, view.width, view.height, rPx.toFloat())
                        }
                    }
                }
                clipToOutline = true
            }
            else -> {
                outlineProvider = ViewOutlineProvider.BOUNDS
                clipToOutline = false
            }
        }
    }

    private fun syncPreDrawListener() {
        val shouldListen = isAttachedToWindow && isActiveBlur()
        if (shouldListen && !preDrawAttached) {
            viewTreeObserver.addOnPreDrawListener(preDrawListener)
            preDrawAttached = true
        } else if (!shouldListen && preDrawAttached) {
            if (viewTreeObserver.isAlive) {
                viewTreeObserver.removeOnPreDrawListener(preDrawListener)
            }
            preDrawAttached = false
        }
    }

    private fun detachPreDrawListener() {
        if (preDrawAttached) {
            if (viewTreeObserver.isAlive) {
                viewTreeObserver.removeOnPreDrawListener(preDrawListener)
            }
            preDrawAttached = false
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isActiveBlur()) {
            sourceLayout?.registerObserver(this)
        }
        syncPreDrawListener()
    }

    override fun onDetachedFromWindow() {
        detachPreDrawListener()
        sourceLayout?.unregisterObserver(this)
        super.onDetachedFromWindow()
    }

    private fun buildShapePath(rect: RectF, insetPx: Float, outPath: Path) {
        val density = resources.displayMetrics.density
        val maxR = minOf(rect.width() * 0.5f, rect.height() * 0.5f)
        if (morphDrawBoundsActive) {
            val r = (morphCornerRadiusPx - insetPx).coerceIn(0f, maxR)
            outPath.reset()
            outPath.addRoundRect(rect, r, r, Path.Direction.CW)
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
        outPath.reset()
        outPath.addRoundRect(rect, radii, Path.Direction.CW)
    }

    override fun draw(canvas: Canvas) {
        if (!morphDrawBoundsActive) {
            super.draw(canvas)
            return
        }
        val save = canvas.save()
        if (morphDrawRect.width() <= 0f || morphDrawRect.height() <= 0f) {
            canvas.clipRect(0f, 0f, 0f, 0f)
        } else {
            val maxR = minOf(morphDrawRect.width() * 0.5f, morphDrawRect.height() * 0.5f)
            val r = morphCornerRadiusPx.coerceIn(0f, maxR)
            morphClipPath.reset()
            morphClipPath.addRoundRect(morphDrawRect, r, r, Path.Direction.CW)
            canvas.clipPath(morphClipPath)
        }
        super.draw(canvas)
        canvas.restoreToCount(save)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val activeRect = if (morphDrawBoundsActive) {
            morphDrawRect
        } else {
            shapeRect.set(0f, 0f, w, h)
            shapeRect
        }
        if (activeRect.width() <= 0f || activeRect.height() <= 0f) return

        val density = resources.displayMetrics.density
        val renderer = api31Renderer
        val src = sourceLayout

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            blurRequested &&
            renderer != null &&
            src != null &&
            src.isAttachedToWindow &&
            src.isShown &&
            canvas.isHardwareAccelerated
        ) {
            val srcNode = src.getRenderNode()
            if (srcNode != null && src.width > 0 && src.height > 0 && srcNode.hasDisplayList()) {
                src.getLocationInWindow(srcLoc)
                getLocationInWindow(selfLoc)
                val offsetX = (selfLoc[0] - srcLoc[0]).toFloat()
                val offsetY = (selfLoc[1] - srcLoc[1]).toFloat()
                lastTrackedX = offsetX.toInt()
                lastTrackedY = offsetY.toInt()

                val effectiveBlurDp = blurRadiusDp * frostScale
                val radiusPx = (effectiveBlurDp * density).coerceIn(1f, 160f)
                val baseSaturation = if (liquidGlassEnabled) {
                    maxOf(saturationBoost, 1.62f)
                } else {
                    saturationBoost
                }
                val effectiveSaturation = 1f + (baseSaturation - 1f) * frostScale
                val maxR = minOf(activeRect.width() * 0.5f, activeRect.height() * 0.5f)
                val effTopR = if (morphDrawBoundsActive) {
                    morphCornerRadiusPx.coerceIn(0f, maxR)
                } else if (topCornerDp >= 900f) {
                    maxR
                } else {
                    (topCornerDp * density).coerceIn(0f, maxR)
                }
                val effBottomR = if (morphDrawBoundsActive) {
                    morphCornerRadiusPx.coerceIn(0f, maxR)
                } else if (bottomCornerDp >= 900f) {
                    maxR
                } else {
                    (bottomCornerDp * density).coerceIn(0f, maxR)
                }
                val (effect, usedShaderTint) = try {
                    renderer.ensureEffect(
                        radiusPx = radiusPx,
                        saturation = effectiveSaturation,
                        liquidGlass = liquidGlassEnabled,
                        rectL = offsetX + activeRect.left,
                        rectT = offsetY + activeRect.top,
                        rectR = offsetX + activeRect.right,
                        rectB = offsetY + activeRect.bottom,
                        topCornerPx = effTopR,
                        bottomCornerPx = effBottomR,
                        maxW = (src.width - 1).toFloat(),
                        maxH = (src.height - 1).toFloat(),
                        bezelPx = refractionBezelDp * density,
                        refractPx = refractionStrengthDp * density,
                        dispersionPx = dispersionDp * density,
                        tintColor = tintOverlayColor,
                        isDark = isDarkTheme,
                        isSheet = isSheetGlass,
                        rimGlow = opaqueInnerGlowEnabled || specularTopColor != Color.TRANSPARENT
                    )
                } catch (_: Throwable) {
                    // M26: never let effect creation crash the frame loop — plain blur fallback.
                    renderer.ensureBlurSatEffect(radiusPx, effectiveSaturation) to false
                }

                val bNode = renderer.blurNode
                var blurReady = false
                if (!renderer.isRecording) {
                    try {
                        if (blurAutoUpdateEnabled || !bNode.hasDisplayList()) {
                            bNode.setPosition(0, 0, src.width, src.height)
                            bNode.translationX = -offsetX
                            bNode.translationY = -offsetY

                            val rec = bNode.beginRecording()
                            renderer.isRecording = true
                            try {
                                if (windowClearColor != Color.TRANSPARENT) {
                                    rec.drawColor(windowClearColor)
                                }
                                rec.drawRenderNode(srcNode)
                            } finally {
                                renderer.isRecording = false
                                bNode.endRecording()
                            }
                            // Re-apply effect after position/translation updates so API 31 HWUI never caches stale offsets.
                            bNode.setRenderEffect(effect)
                            renderer.lastAppliedEffect = effect
                        } else {
                            bNode.translationX = -offsetX
                            bNode.translationY = -offsetY
                            if (effect !== renderer.lastAppliedEffect) {
                                bNode.setRenderEffect(effect)
                                renderer.lastAppliedEffect = effect
                            }
                        }
                        blurReady = bNode.hasDisplayList()
                    } catch (_: Throwable) {
                        blurReady = false
                    }
                }

                if (blurReady) {
                    val save = canvas.save()
                    try {
                        buildShapePath(activeRect, 0f, shapePath)
                        canvas.clipPath(shapePath)
                        canvas.drawRenderNode(bNode)
                        if (!usedShaderTint && tintOverlayColor != Color.TRANSPARENT) {
                            fillPaint.color = tintOverlayColor
                            canvas.drawRect(activeRect, fillPaint)
                        }
                        return
                    } catch (_: Throwable) {
                        // Fall through to fallbackFillColor below if HWUI RenderNode draw fails
                    } finally {
                        canvas.restoreToCount(save)
                    }
                }
            } else {
                postInvalidateOnAnimation()
            }
        }

        if (fallbackFillColor != Color.TRANSPARENT) {
            fillPaint.color = fallbackFillColor
            if (!morphDrawBoundsActive && topCornerDp == 0f && bottomCornerDp == 0f) {
                canvas.drawRect(activeRect, fillPaint)
            } else {
                buildShapePath(activeRect, 0f, shapePath)
                canvas.drawPath(shapePath, fillPaint)
            }
            if (opaqueInnerGlowEnabled) {
                drawOpaqueInnerGlow(canvas, activeRect, density)
            }
        }
    }

    private fun drawOpaqueInnerGlow(canvas: Canvas, activeRect: RectF, density: Float) {
        val w = activeRect.width()
        val h = activeRect.height()
        if (w <= 0f || h <= 0f) return

        val save = canvas.save()
        if (!morphDrawBoundsActive && topCornerDp == 0f && bottomCornerDp == 0f) {
            canvas.clipRect(activeRect)
        } else {
            buildShapePath(activeRect, 0f, shapePath)
            canvas.clipPath(shapePath)
        }

        if (opaqueInnerGlowTopColor != Color.TRANSPARENT || opaqueInnerGlowBottomColor != Color.TRANSPARENT) {
            if (cachedGlowShader == null ||
                cachedGlowGradLeft != activeRect.left ||
                cachedGlowGradTop != activeRect.top ||
                cachedGlowGradBottom != activeRect.bottom ||
                cachedGlowTopColor != opaqueInnerGlowTopColor ||
                cachedGlowBotColor != opaqueInnerGlowBottomColor
            ) {
                cachedGlowGradLeft = activeRect.left
                cachedGlowGradTop = activeRect.top
                cachedGlowGradBottom = activeRect.bottom
                cachedGlowTopColor = opaqueInnerGlowTopColor
                cachedGlowBotColor = opaqueInnerGlowBottomColor
                cachedGlowShader = LinearGradient(
                    0f,
                    activeRect.top,
                    0f,
                    activeRect.bottom,
                    intArrayOf(
                        opaqueInnerGlowTopColor,
                        Color.TRANSPARENT,
                        opaqueInnerGlowBottomColor
                    ),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            opaqueGlowPaint.shader = cachedGlowShader
            canvas.drawRect(activeRect, opaqueGlowPaint)
        }

        if (opaqueInnerGlowRingColor != Color.TRANSPARENT && borderMode != BorderMode.NONE) {
            val baseR = Color.red(opaqueInnerGlowRingColor)
            val baseG = Color.green(opaqueInnerGlowRingColor)
            val baseB = Color.blue(opaqueInnerGlowRingColor)
            val baseA = Color.alpha(opaqueInnerGlowRingColor)
            val flatBottom = !morphDrawBoundsActive && borderMode == BorderMode.TOP_AND_SIDES
            val flatTop = !morphDrawBoundsActive && borderMode == BorderMode.BOTTOM_AND_SIDES
            val edgePad = 10f * density
            val topOut = if (flatTop) activeRect.top - edgePad else activeRect.top
            val botOut = if (flatBottom) activeRect.bottom + edgePad else activeRect.bottom

            val ringOffsetsDp = floatArrayOf(0.8f, 1.9f, 3.2f, 4.8f)
            val ringWidthsDp = floatArrayOf(1.8f, 2.2f, 2.6f, 3.0f)
            val ringAlphas = floatArrayOf(1.0f, 0.58f, 0.30f, 0.14f)

            for (i in ringOffsetsDp.indices) {
                val insetPx = ringOffsetsDp[i] * density
                val alpha = (baseA * ringAlphas[i]).toInt().coerceIn(0, 255)
                if (alpha <= 0) continue
                opaqueRingPaint.color = Color.argb(alpha, baseR, baseG, baseB)
                opaqueRingPaint.strokeWidth = (ringWidthsDp[i] * density).coerceAtLeast(1f)
                opaqueGlowRect.set(
                    activeRect.left + insetPx,
                    if (flatTop) topOut else activeRect.top + insetPx,
                    activeRect.right - insetPx,
                    if (flatBottom) botOut else activeRect.bottom - insetPx
                )
                if (opaqueGlowRect.width() > 2f && opaqueGlowRect.height() > 2f) {
                    buildShapePath(opaqueGlowRect, insetPx, opaqueGlowPath)
                    canvas.drawPath(opaqueGlowPath, opaqueRingPaint)
                }
            }
        }

        canvas.restoreToCount(save)
    }

    fun setProgressAccentColor(color: Int) {
        progressDrawable.setAccentColor(color)
    }

    fun setLoadingProgress(progressPercent: Int) {
        progressDrawable.setProgress(progressPercent)
    }

    fun completeLoadingProgress() {
        progressDrawable.completeAndFadeOut()
    }

    fun clearLoadingProgress() {
        progressDrawable.clearImmediately()
    }

    override fun onDrawForeground(canvas: Canvas) {
        super.onDrawForeground(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val activeLeft = if (morphDrawBoundsActive) morphDrawRect.left else 0f
        val activeTop = if (morphDrawBoundsActive) morphDrawRect.top else 0f
        val activeRight = if (morphDrawBoundsActive) morphDrawRect.right else w
        val activeBottom = if (morphDrawBoundsActive) morphDrawRect.bottom else h
        val activeW = activeRight - activeLeft
        val activeH = activeBottom - activeTop
        if (activeW <= 0f || activeH <= 0f) return

        if (borderMode != BorderMode.NONE && borderColor != Color.TRANSPARENT) {
            val density = resources.displayMetrics.density
            val strokePx = ((if (liquidGlassEnabled || opaqueInnerGlowEnabled) maxOf(borderWidthDp, 0.85f) else borderWidthDp) * density)
                .coerceAtLeast(1f)
            val half = strokePx * 0.5f
            val useGradientRim = (liquidGlassEnabled || opaqueInnerGlowEnabled) && specularTopColor != Color.TRANSPARENT
            if (useGradientRim) {
                if (cachedRimGradLeft != activeLeft ||
                    cachedRimGradRight != activeRight ||
                    cachedRimGradTop != activeTop ||
                    cachedRimGradBottom != activeBottom ||
                    cachedRimSpecTop != specularTopColor ||
                    cachedRimSpecMid != borderColor ||
                    cachedRimSpecBot != specularBottomColor ||
                    cachedRimShader == null
                ) {
                    cachedRimGradLeft = activeLeft
                    cachedRimGradRight = activeRight
                    cachedRimGradTop = activeTop
                    cachedRimGradBottom = activeBottom
                    cachedRimSpecTop = specularTopColor
                    cachedRimSpecMid = borderColor
                    cachedRimSpecBot = specularBottomColor
                    cachedRimShader = LinearGradient(
                        activeLeft, activeTop, activeRight * 0.35f, activeBottom,
                        intArrayOf(specularTopColor, borderColor, specularBottomColor),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                borderPaint.shader = cachedRimShader
            } else {
                borderPaint.shader = null
            }

            when (borderMode) {
                BorderMode.TOP_EDGE_ONLY -> {
                    fillPaint.color = if (useGradientRim) specularTopColor else borderColor
                    canvas.drawRect(activeLeft, activeTop, activeRight, activeTop + strokePx, fillPaint)
                }
                BorderMode.BOTTOM_EDGE_ONLY -> {
                    fillPaint.color = if (useGradientRim) specularBottomColor else borderColor
                    canvas.drawRect(activeLeft, activeBottom - strokePx, activeRight, activeBottom, fillPaint)
                }
                BorderMode.TOP_AND_SIDES -> {
                    borderPaint.color = borderColor
                    borderPaint.strokeWidth = strokePx
                    val left = activeLeft + half
                    val top = activeTop + half
                    val right = activeRight - half
                    val bottom = activeBottom
                    val maxR = minOf((right - left) * 0.5f, (bottom - top) * 0.5f)
                    val r = if (morphDrawBoundsActive) {
                        (morphCornerRadiusPx - half).coerceIn(0f, maxR)
                    } else {
                        ((if (topCornerDp >= 900f) maxR else topCornerDp * density) - half).coerceIn(0f, maxR)
                    }
                    shapePath.reset()
                    shapePath.moveTo(left, bottom)
                    if (r > 0.5f) {
                        shapePath.lineTo(left, top + r)
                        borderRect.set(left, top, left + r * 2f, top + r * 2f)
                        shapePath.arcTo(borderRect, 180f, 90f, false)
                        shapePath.lineTo(right - r, top)
                        borderRect.set(right - r * 2f, top, right, top + r * 2f)
                        shapePath.arcTo(borderRect, 270f, 90f, false)
                        shapePath.lineTo(right, bottom)
                    } else {
                        shapePath.lineTo(left, top)
                        shapePath.lineTo(right, top)
                        shapePath.lineTo(right, bottom)
                    }
                    canvas.drawPath(shapePath, borderPaint)
                }
                BorderMode.BOTTOM_AND_SIDES -> {
                    borderPaint.color = borderColor
                    borderPaint.strokeWidth = strokePx
                    val left = activeLeft + half
                    val top = activeTop
                    val right = activeRight - half
                    val bottom = activeBottom - half
                    val maxR = minOf((right - left) * 0.5f, (bottom - top) * 0.5f)
                    val r = if (morphDrawBoundsActive) {
                        (morphCornerRadiusPx - half).coerceIn(0f, maxR)
                    } else {
                        ((if (bottomCornerDp >= 900f) maxR else bottomCornerDp * density) - half).coerceIn(0f, maxR)
                    }
                    shapePath.reset()
                    shapePath.moveTo(left, top)
                    if (r > 0.5f) {
                        shapePath.lineTo(left, bottom - r)
                        borderRect.set(left, bottom - r * 2f, left + r * 2f, bottom)
                        shapePath.arcTo(borderRect, 180f, -90f, false)
                        shapePath.lineTo(right - r, bottom)
                        borderRect.set(right - r * 2f, bottom - r * 2f, right, bottom)
                        shapePath.arcTo(borderRect, 90f, -90f, false)
                        shapePath.lineTo(right, top)
                    } else {
                        shapePath.lineTo(left, bottom)
                        shapePath.lineTo(right, bottom)
                        shapePath.lineTo(right, top)
                    }
                    canvas.drawPath(shapePath, borderPaint)
                }
                BorderMode.ALL -> {
                    if (liquidGlassEnabled && innerDepthRimColor != Color.TRANSPARENT) {
                        val depthInset = strokePx + 1.1f * density
                        borderPaint.shader = null
                        borderPaint.color = innerDepthRimColor
                        borderPaint.strokeWidth = (0.9f * density).coerceAtLeast(1f)
                        borderRect.set(
                            activeLeft + depthInset,
                            activeTop + depthInset,
                            activeRight - depthInset,
                            activeBottom - depthInset
                        )
                        buildShapePath(borderRect, depthInset, shapePath)
                        canvas.drawPath(shapePath, borderPaint)
                        if (useGradientRim) {
                            borderPaint.shader = cachedRimShader
                        }
                    }
                    borderPaint.color = borderColor
                    borderPaint.strokeWidth = strokePx
                    borderRect.set(activeLeft + half, activeTop + half, activeRight - half, activeBottom - half)
                    buildShapePath(borderRect, half, shapePath)
                    canvas.drawPath(shapePath, borderPaint)
                }
                BorderMode.NONE -> Unit
            }
        }
        if (morphDrawBoundsActive) {
            val density = resources.displayMetrics.density
            val cornerDp = (morphCornerRadiusPx / density).coerceAtLeast(0f)
            progressDrawable.setCornerRadiiDp(cornerDp, cornerDp)
            val save = canvas.save()
            canvas.translate(activeLeft, activeTop)
            progressDrawable.drawForSize(canvas, activeW.toInt(), activeH.toInt())
            canvas.restoreToCount(save)
        } else {
            progressDrawable.drawForSize(canvas, width, height)
        }
    }
}
