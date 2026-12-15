package com.evo.evorez.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.drawable.GradientDrawable
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import com.evo.evorez.PrefsManager
import kotlin.math.roundToInt

/**
 * Circular group tab chip with active accent ring and smooth Accent/Rainbow loading progress stroke.
 */
class GroupTabChipView(context: Context) : FrameLayout(context) {

    private var isActiveChip: Boolean = false
    private var isDarkUi: Boolean = true
    private var accentColor: Int = Color.parseColor("#0A84FF")
    private var progressStyle: PrefsManager.TabBarProgressStyle = PrefsManager.TabBarProgressStyle.ACCENT

    private var animatedProgress: Float = 0f
    private var strokeAlpha: Float = 0f
    private var isShowingProgress: Boolean = false

    private var progressAnimator: ValueAnimator? = null
    private var fadeAnimator: ValueAnimator? = null

    private val density: Float
        get() = resources.displayMetrics.density

    private val arcRect = RectF()
    private val shaderMatrix = Matrix()
    private var cachedSweepShader: SweepGradient? = null
    private var cachedCenterX: Float = -1f
    private var cachedCenterY: Float = -1f

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val rainbowColors = intArrayOf(
        Color.parseColor("#FF3B30"),
        Color.parseColor("#FF9500"),
        Color.parseColor("#FFCC00"),
        Color.parseColor("#34C759"),
        Color.parseColor("#0A84FF"),
        Color.parseColor("#AF52DE"),
        Color.parseColor("#FF2D55"),
        Color.parseColor("#FF3B30")
    )

    init {
        setWillNotDraw(false)
    }

    fun configureChip(
        active: Boolean,
        dark: Boolean,
        accent: Int,
        style: PrefsManager.TabBarProgressStyle,
        loading: Boolean,
        progress: Int
    ) {
        progressAnimator?.cancel()
        progressAnimator = null
        fadeAnimator?.cancel()
        fadeAnimator = null
        isActiveChip = active
        isDarkUi = dark
        accentColor = accent
        progressStyle = style

        val chipFrost = EvoThemeTokens.blurFrostScale(PrefsManager(context).evoBlurTransparency)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            if (active) {
                setColor(ColorUtils.setAlphaComponent(accent, ((if (dark) 56 else 40) * chipFrost).toInt()))
            } else {
                setColor(if (dark) Color.argb((38 * chipFrost).toInt(), 255, 255, 255) else Color.argb((26 * chipFrost).toInt(), 0, 0, 0))
            }
        }

        if (active && loading && progress in 1..99) {
            isShowingProgress = true
            animatedProgress = progress.toFloat()
            strokeAlpha = 1f
        } else {
            isShowingProgress = false
            animatedProgress = 0f
            strokeAlpha = 0f
        }
        invalidate()
    }

    fun setLoadProgress(newProgress: Int) {
        if (!isActiveChip) return
        val clamped = newProgress.coerceIn(0, 100)
        if (clamped in 1..99) {
            fadeAnimator?.cancel()
            fadeAnimator = null
            isShowingProgress = true
            strokeAlpha = 1f
            animateProgressTo(clamped.toFloat())
        } else if (clamped >= 100 && isShowingProgress) {
            animateProgressTo(100f) {
                startFadeOut()
            }
        }
    }

    private fun animateProgressTo(target: Float, onComplete: (() -> Unit)? = null) {
        progressAnimator?.cancel()
        val start = animatedProgress.coerceIn(0f, 100f)
        if (kotlin.math.abs(target - start) < 0.5f) {
            animatedProgress = target
            invalidate()
            onComplete?.invoke()
            return
        }
        progressAnimator = ValueAnimator.ofFloat(start, target).apply {
            duration = 140L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                animatedProgress = anim.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }
                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled) {
                        onComplete?.invoke()
                    }
                }
            })
            start()
        }
    }

    private fun startFadeOut() {
        fadeAnimator?.cancel()
        fadeAnimator = ValueAnimator.ofFloat(strokeAlpha, 0f).apply {
            duration = 280L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                strokeAlpha = anim.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    isShowingProgress = false
                    animatedProgress = 0f
                    strokeAlpha = 0f
                    invalidate()
                }
            })
            start()
        }
    }

    override fun onDetachedFromWindow() {
        progressAnimator?.cancel()
        progressAnimator = null
        fadeAnimator?.cancel()
        fadeAnimator = null
        super.onDetachedFromWindow()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f

        if (isActiveChip) {
            val activeStrokeW = 2f * density
            val inset = activeStrokeW * 0.5f
            arcRect.set(inset, inset, w - inset, h - inset)
            if (isShowingProgress && strokeAlpha > 0.01f) {
                val progStrokeW = 2.4f * density
                val progInset = progStrokeW * 0.5f
                arcRect.set(progInset, progInset, w - progInset, h - progInset)

                trackPaint.strokeWidth = progStrokeW
                trackPaint.color = ColorUtils.setAlphaComponent(accentColor, (48 * strokeAlpha).roundToInt().coerceIn(0, 255))
                canvas.drawOval(arcRect, trackPaint)

                progressPaint.strokeWidth = progStrokeW
                if (progressStyle == PrefsManager.TabBarProgressStyle.RAINBOW) {
                    if (cachedSweepShader == null || cachedCenterX != cx || cachedCenterY != cy) {
                        cachedCenterX = cx
                        cachedCenterY = cy
                        val sweep = SweepGradient(cx, cy, rainbowColors, null)
                        shaderMatrix.reset()
                        shaderMatrix.setRotate(-90f, cx, cy)
                        sweep.setLocalMatrix(shaderMatrix)
                        cachedSweepShader = sweep
                    }
                    progressPaint.shader = cachedSweepShader
                    progressPaint.color = Color.WHITE
                } else {
                    progressPaint.shader = null
                    progressPaint.color = accentColor
                }
                progressPaint.alpha = (255 * strokeAlpha).roundToInt().coerceIn(0, 255)
                val sweepDeg = (360f * (animatedProgress / 100f)).coerceIn(6f, 360f)
                canvas.drawArc(arcRect, -90f, sweepDeg, false, progressPaint)
            } else {
                ringPaint.strokeWidth = activeStrokeW
                ringPaint.color = accentColor
                canvas.drawOval(arcRect, ringPaint)
            }
        } else {
            val hairlineW = (0.5f * density).coerceAtLeast(1f)
            val inset = hairlineW * 0.5f
            arcRect.set(inset, inset, w - inset, h - inset)
            ringPaint.strokeWidth = hairlineW
            ringPaint.color = if (isDarkUi) Color.parseColor("#25FFFFFF") else Color.parseColor("#1A000000")
            canvas.drawOval(arcRect, ringPaint)
        }
    }
}
