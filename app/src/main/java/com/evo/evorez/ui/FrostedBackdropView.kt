package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.annotation.RequiresApi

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
        var cachedEffect: RenderEffect? = null
        var lastRadiusPx: Float = -1f
        var lastSaturation: Float = -1f

        fun ensureEffect(radiusPx: Float, saturation: Float): RenderEffect {
            val existing = cachedEffect
            if (existing != null && radiusPx == lastRadiusPx && saturation == lastSaturation) {
                return existing
            }
            val blurFx = RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
            val cm = ColorMatrix().apply { setSaturation(saturation) }
            val satFx = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
            val chained = RenderEffect.createChainEffect(blurFx, satFx)
            cachedEffect = chained
            lastRadiusPx = radiusPx
            lastSaturation = saturation
            return chained
        }
    }

    private val api31Renderer: Api31Renderer? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Api31Renderer() else null

    private var sourceLayout: BackdropSourceLayout? = null
    private var blurRequested = false
    private var blurAutoUpdateEnabled = true
    private var blurRadiusDp = 28f
    private var saturationBoost = 1.70f
    private var tintOverlayColor = Color.TRANSPARENT
    private var fallbackFillColor = Color.TRANSPARENT
    private var windowClearColor = Color.TRANSPARENT
    private var borderColor = Color.TRANSPARENT
    private var borderWidthDp = 1f
    private var borderMode = BorderMode.ALL
    private var topCornerDp = 24f
    private var bottomCornerDp = 24f

    private val srcLoc = IntArray(2)
    private val selfLoc = IntArray(2)
    private var lastTrackedX = Int.MIN_VALUE
    private var lastTrackedY = Int.MIN_VALUE

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shapePath = Path()
    private val shapeRect = RectF()
    private val borderRect = RectF()
    private val radii = FloatArray(8)
    private val progressDrawable = PillProgressBorderDrawable(
        density = resources.displayMetrics.density,
        topCornerDp = topCornerDp,
        bottomCornerDp = bottomCornerDp
    ).apply {
        onInvalidateCallback = { invalidate() }
    }

    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        if (isActiveBlur() && visibility == View.VISIBLE) {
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
        bottomCornerDp: Float = 24f
    ) {
        val oldSource = this.sourceLayout
        if (oldSource != null && oldSource !== source) {
            oldSource.unregisterObserver(this)
        }
        this.sourceLayout = source
        this.blurRequested = blurMode
        this.blurRadiusDp = blurRadiusDp
        this.saturationBoost = saturationBoost
        this.tintOverlayColor = tintOverlayColor
        this.fallbackFillColor = fallbackFillColor
        this.windowClearColor = windowClearColor
        this.borderColor = borderColor
        this.borderWidthDp = borderWidthDp
        this.borderMode = borderMode
        this.topCornerDp = topCornerDp
        this.bottomCornerDp = bottomCornerDp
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
        invalidateOutline()
        invalidate()
    }

    private fun updateOutlineAndClipping() {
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
                                (currentTopR * density).coerceAtMost(minOf(view.width, view.height) * 0.5f)
                            }
                            outline.setRoundRect(0, 0, view.width, view.height, effectiveR)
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

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val density = resources.displayMetrics.density
        val renderer = api31Renderer
        val src = sourceLayout

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            blurRequested &&
            renderer != null &&
            src != null &&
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

                val radiusPx = (blurRadiusDp * density).coerceIn(1f, 160f)
                val effect = renderer.ensureEffect(radiusPx, saturationBoost)

                val bNode = renderer.blurNode
                if (blurAutoUpdateEnabled || !bNode.hasDisplayList()) {
                    bNode.setPosition(0, 0, src.width, src.height)
                    bNode.translationX = -offsetX
                    bNode.translationY = -offsetY

                    val rec = bNode.beginRecording()
                    if (windowClearColor != Color.TRANSPARENT) {
                        rec.drawColor(windowClearColor)
                    }
                    rec.drawRenderNode(srcNode)
                    bNode.endRecording()
                    // Re-apply effect after position/translation updates so API 31 HWUI never caches stale offsets.
                    bNode.setRenderEffect(effect)
                } else {
                    bNode.translationX = -offsetX
                    bNode.translationY = -offsetY
                }

                canvas.save()
                shapeRect.set(0f, 0f, w, h)
                buildShapePath(shapeRect, 0f, shapePath)
                canvas.clipPath(shapePath)
                canvas.drawRenderNode(bNode)
                if (tintOverlayColor != Color.TRANSPARENT) {
                    fillPaint.color = tintOverlayColor
                    canvas.drawRect(0f, 0f, w, h, fillPaint)
                }
                canvas.restore()
                return
            } else {
                postInvalidateOnAnimation()
            }
        }

        if (fallbackFillColor != Color.TRANSPARENT) {
            fillPaint.color = fallbackFillColor
            if (topCornerDp == 0f && bottomCornerDp == 0f) {
                canvas.drawRect(0f, 0f, w, h, fillPaint)
            } else {
                shapeRect.set(0f, 0f, w, h)
                buildShapePath(shapeRect, 0f, shapePath)
                canvas.drawPath(shapePath, fillPaint)
            }
        }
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
        if (borderMode != BorderMode.NONE && borderColor != Color.TRANSPARENT) {
            val density = resources.displayMetrics.density
            val strokePx = (borderWidthDp * density).coerceAtLeast(1f)
            val half = strokePx * 0.5f

            when (borderMode) {
                BorderMode.TOP_EDGE_ONLY -> {
                    fillPaint.color = borderColor
                    canvas.drawRect(0f, 0f, w, strokePx, fillPaint)
                }
                BorderMode.BOTTOM_EDGE_ONLY -> {
                    fillPaint.color = borderColor
                    canvas.drawRect(0f, h - strokePx, w, h, fillPaint)
                }
                BorderMode.TOP_AND_SIDES -> {
                    borderPaint.color = borderColor
                    borderPaint.strokeWidth = strokePx
                    borderRect.set(half, half, w - half, h + strokePx)
                    buildShapePath(borderRect, half, shapePath)
                    canvas.drawPath(shapePath, borderPaint)
                }
                BorderMode.BOTTOM_AND_SIDES -> {
                    borderPaint.color = borderColor
                    borderPaint.strokeWidth = strokePx
                    borderRect.set(half, -strokePx, w - half, h - half)
                    buildShapePath(borderRect, half, shapePath)
                    canvas.drawPath(shapePath, borderPaint)
                }
                BorderMode.ALL -> {
                    borderPaint.color = borderColor
                    borderPaint.strokeWidth = strokePx
                    borderRect.set(half, half, w - half, h - half)
                    buildShapePath(borderRect, half, shapePath)
                    canvas.drawPath(shapePath, borderPaint)
                }
                BorderMode.NONE -> Unit
            }
        }
        progressDrawable.drawForSize(canvas, width, height)
    }
}
