package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout

/**
 * Overlay container for bottom sheets and folder cards (e.g. Tool Menu & Tools Folder).
 * Draws an outer glow right behind the target sheet child (on top of the dim scrim)
 * so the glow tracks open/close/drag animations smoothly — black in light mode,
 * white in dark mode.
 */
open class SheetGlowOverlayLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var glowEnabled = false
    private var isDarkMode = true
    private var targetViewId = View.NO_ID
    private var topCornerDp = 28f
    private var bottomCornerDp = 0f
    private var glowRadiusDp = 14f
    private var cachedTarget: View? = null
    private val targetRect = RectF()
    private var lastSig = 0L
    private var preDrawAttached = false

    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        if (glowEnabled && isShown) {
            val sig = computeSignature()
            if (sig != lastSig) {
                invalidate()
            }
        }
        true
    }

    init {
        clipChildren = false
        clipToPadding = false
    }

    fun configureSheetGlow(
        targetId: Int,
        enabled: Boolean,
        topCornerDp: Float,
        bottomCornerDp: Float,
        radiusDp: Float = 14f,
        isDark: Boolean = true
    ) {
        if (this.targetViewId != targetId) {
            this.targetViewId = targetId
            this.cachedTarget = null
        }
        this.glowEnabled = enabled
        this.topCornerDp = topCornerDp
        this.bottomCornerDp = bottomCornerDp
        this.glowRadiusDp = radiusDp
        this.isDarkMode = isDark
        syncPreDrawObserver()
        invalidate()
    }

    private fun syncPreDrawObserver() {
        val shouldAttach = isAttachedToWindow && glowEnabled
        if (shouldAttach && !preDrawAttached) {
            viewTreeObserver.addOnPreDrawListener(preDrawListener)
            preDrawAttached = true
        } else if (!shouldAttach && preDrawAttached) {
            if (viewTreeObserver.isAlive) {
                viewTreeObserver.removeOnPreDrawListener(preDrawListener)
            }
            preDrawAttached = false
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncPreDrawObserver()
    }

    override fun onDetachedFromWindow() {
        if (preDrawAttached && viewTreeObserver.isAlive) {
            viewTreeObserver.removeOnPreDrawListener(preDrawListener)
        }
        preDrawAttached = false
        super.onDetachedFromWindow()
    }

    private fun computeSignature(): Long {
        val target = resolveTarget() ?: return 0L
        var h = 17L
        h = h * 31L + target.visibility
        h = h * 31L + target.left + target.top + target.width + target.height
        h = h * 31L + java.lang.Float.floatToIntBits(target.translationX)
        h = h * 31L + java.lang.Float.floatToIntBits(target.translationY)
        h = h * 31L + java.lang.Float.floatToIntBits(target.scaleX)
        h = h * 31L + java.lang.Float.floatToIntBits(target.scaleY)
        h = h * 31L + java.lang.Float.floatToIntBits(target.alpha)
        return h
    }

    private fun resolveTarget(): View? {
        if (targetViewId == View.NO_ID) return null
        if (cachedTarget == null) {
            cachedTarget = findViewById(targetViewId)
        }
        return cachedTarget
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        val target = resolveTarget()
        if (glowEnabled && target != null && child === target &&
            child.visibility == View.VISIBLE && child.width > 0 && child.height > 0 && child.alpha > 0.02f
        ) {
            lastSig = computeSignature()
            val density = resources.displayMetrics.density
            val radiusPx = glowRadiusDp * density
            val sx = child.scaleX
            val sy = child.scaleY
            val px = child.pivotX
            val py = child.pivotY
            val l = if (sx != 1f) px + (0f - px) * sx else 0f
            val r = if (sx != 1f) px + (child.width - px) * sx else child.width.toFloat()
            val t = if (sy != 1f) py + (0f - py) * sy else 0f
            val b = if (sy != 1f) py + (child.height - py) * sy else child.height.toFloat()
            targetRect.set(l, t, r, b)
            targetRect.offset(child.left + child.translationX, child.top + child.translationY)

            val maxHalf = minOf(targetRect.width(), targetRect.height()) * 0.5f
            val topR = (topCornerDp * density * minOf(sx, sy)).coerceAtMost(maxHalf)
            val botR = (bottomCornerDp * density * minOf(sx, sy)).coerceAtMost(maxHalf)
            val maxAlpha = (145 * child.alpha).toInt().coerceIn(0, 255)
            SurfaceHelper.drawRoundedOuterGlow(
                canvas = canvas,
                left = targetRect.left,
                top = targetRect.top,
                right = targetRect.right,
                bottom = targetRect.bottom,
                topCornerPx = topR,
                bottomCornerPx = botR,
                radiusPx = radiusPx,
                maxAlpha = maxAlpha,
                isDark = isDarkMode
            )
        }
        return super.drawChild(canvas, child, drawingTime)
    }
}
