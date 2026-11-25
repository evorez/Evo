package com.evo.evorez.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import kotlin.math.roundToInt

/**
 * Zero-allocation border progress indicator that traces a pill's exact rounded contour
 * smoothly from 0% to 100%, fades out at completion, and clears immediately on error/stop.
 */
class PillProgressBorderDrawable(
    private val density: Float,
    private var topCornerDp: Float = 24f,
    private var bottomCornerDp: Float = 24f,
    private val strokeWidthDp: Float = 2.2f
) : Drawable() {

    var onInvalidateCallback: (() -> Unit)? = null

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#0A84FF")
    }

    private val fullPath = Path()
    private val segmentPath = Path()
    private val pathMeasure = PathMeasure()
    private val arcRect = RectF()

    private var cachedW = -1
    private var cachedH = -1
    private var cachedTopCornerDp = -1f
    private var cachedBottomCornerDp = -1f
    private var totalPathLength = 0f

    private var isActive = false
    private var targetFraction = 0f
    private var displayFraction = 0f
    private var fadeAlpha = 0f
    private var accentColor = Color.parseColor("#0A84FF")

    private var progressAnimator: ValueAnimator? = null
    private var fadeAnimator: ValueAnimator? = null

    fun setAccentColor(color: Int) {
        if (accentColor != color) {
            accentColor = color
            invalidateHost()
        }
    }

    fun setCornerRadiiDp(topDp: Float, bottomDp: Float) {
        if (topCornerDp != topDp || bottomCornerDp != bottomDp) {
            topCornerDp = topDp
            bottomCornerDp = bottomDp
            cachedW = -1
            if (isActive) invalidateHost()
        }
    }

    fun setProgress(progressPercent: Int) {
        val clamped = progressPercent.coerceIn(0, 100)
        if (clamped >= 100) {
            completeAndFadeOut()
            return
        }
        val nextFraction = clamped / 100f
        if (!isActive) {
            fadeAnimator?.cancel()
            fadeAnimator = null
            isActive = true
            fadeAlpha = 1f
            displayFraction = 0f
            targetFraction = nextFraction
            animateFractionTo(nextFraction, 140L)
        } else {
            if (fadeAnimator != null) {
                fadeAnimator?.cancel()
                fadeAnimator = null
            }
            fadeAlpha = 1f
            if (nextFraction > targetFraction || nextFraction < targetFraction - 0.35f) {
                if (nextFraction < displayFraction - 0.35f) {
                    displayFraction = 0f
                }
                targetFraction = nextFraction
                animateFractionTo(nextFraction, 140L)
            }
        }
    }

    fun completeAndFadeOut() {
        if (!isActive && fadeAlpha <= 0f) return
        targetFraction = 1f
        progressAnimator?.cancel()
        progressAnimator = ValueAnimator.ofFloat(displayFraction, 1f).apply {
            duration = 110L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                displayFraction = anim.animatedValue as Float
                invalidateHost()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    startFadeOut()
                }
            })
            start()
        }
    }

    fun clearImmediately() {
        progressAnimator?.cancel()
        progressAnimator = null
        fadeAnimator?.cancel()
        fadeAnimator = null
        val wasVisible = isActive || fadeAlpha > 0f || displayFraction > 0f
        isActive = false
        targetFraction = 0f
        displayFraction = 0f
        fadeAlpha = 0f
        if (wasVisible) invalidateHost()
    }

    private fun animateFractionTo(endFraction: Float, durationMs: Long) {
        progressAnimator?.cancel()
        progressAnimator = ValueAnimator.ofFloat(displayFraction, endFraction).apply {
            duration = durationMs
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                displayFraction = anim.animatedValue as Float
                invalidateHost()
            }
            start()
        }
    }

    private fun startFadeOut() {
        fadeAnimator?.cancel()
        fadeAnimator = ValueAnimator.ofFloat(fadeAlpha, 0f).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                fadeAlpha = anim.animatedValue as Float
                invalidateHost()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    isActive = false
                    displayFraction = 0f
                    targetFraction = 0f
                    fadeAlpha = 0f
                    invalidateHost()
                }
            })
            start()
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        cachedW = -1
    }

    fun drawForSize(canvas: Canvas, width: Int, height: Int) {
        if (!isActive || fadeAlpha <= 0.005f || displayFraction <= 0.002f) return
        if (width <= 2 || height <= 2) return

        val strokePx = (strokeWidthDp * density).coerceAtLeast(1.5f)
        if (cachedW != width ||
            cachedH != height ||
            cachedTopCornerDp != topCornerDp ||
            cachedBottomCornerDp != bottomCornerDp
        ) {
            rebuildPath(width.toFloat(), height.toFloat(), strokePx)
        }

        if (totalPathLength <= 0f) return
        val endDist = (totalPathLength * displayFraction.coerceIn(0f, 1f)).coerceAtLeast(1f)
        segmentPath.reset()
        pathMeasure.getSegment(0f, endDist, segmentPath, true)

        strokePaint.strokeWidth = strokePx
        strokePaint.color = accentColor
        strokePaint.alpha = (Color.alpha(accentColor) * fadeAlpha).roundToInt().coerceIn(0, 255)
        canvas.drawPath(segmentPath, strokePaint)
    }

    private fun rebuildPath(w: Float, h: Float, strokePx: Float) {
        cachedW = w.toInt()
        cachedH = h.toInt()
        cachedTopCornerDp = topCornerDp
        cachedBottomCornerDp = bottomCornerDp

        val half = strokePx * 0.5f
        val innerW = (w - strokePx).coerceAtLeast(1f)
        val innerH = (h - strokePx).coerceAtLeast(1f)
        val maxR = minOf(innerW * 0.5f, innerH * 0.5f)

        val tR = if (topCornerDp >= 900f) maxR else ((topCornerDp * density) - half).coerceIn(0f, maxR)
        val bR = if (bottomCornerDp >= 900f) maxR else ((bottomCornerDp * density) - half).coerceIn(0f, maxR)

        val left = half
        val top = half
        val right = w - half
        val bottom = h - half
        val midX = (left + right) * 0.5f

        fullPath.reset()
        // Start at top-center and trace clockwise around the exact pill silhouette.
        fullPath.moveTo(midX, top)
        fullPath.lineTo(right - tR, top)
        if (tR > 0f) {
            arcRect.set(right - 2f * tR, top, right, top + 2f * tR)
            fullPath.arcTo(arcRect, -90f, 90f, false)
        }
        fullPath.lineTo(right, bottom - bR)
        if (bR > 0f) {
            arcRect.set(right - 2f * bR, bottom - 2f * bR, right, bottom)
            fullPath.arcTo(arcRect, 0f, 90f, false)
        }
        fullPath.lineTo(left + bR, bottom)
        if (bR > 0f) {
            arcRect.set(left, bottom - 2f * bR, left + 2f * bR, bottom)
            fullPath.arcTo(arcRect, 90f, 90f, false)
        }
        fullPath.lineTo(left, top + tR)
        if (tR > 0f) {
            arcRect.set(left, top, left + 2f * tR, top + 2f * tR)
            fullPath.arcTo(arcRect, 180f, 90f, false)
        }
        fullPath.close()

        pathMeasure.setPath(fullPath, false)
        totalPathLength = pathMeasure.length
    }

    private fun invalidateHost() {
        onInvalidateCallback?.invoke() ?: invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        drawForSize(canvas, b.width(), b.height())
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        strokePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        strokePaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
