package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout

/**
 * FrameLayout that can clip its whole drawing (background + children) to an animated
 * capsule rect. Restores the address-bar minimize shrink — when the bar settles
 * minimized the capsule contracts to the domain text width instead of staying full-width.
 *
 * Pure geometry only: no backdrop sampling or effects of any kind.
 */
open class MorphClipFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val morphDrawRect = RectF()
    private var morphDrawBoundsActive = false
    private var morphCornerRadiusPx = 0f
    private var morphTouchExpandTopPx = 0f
    private val morphClipPath = Path()

    private var morphOutlineAttached = false
    private var savedClipToOutline = false
    private var savedOutlineProvider: ViewOutlineProvider? = null

    private val morphOutlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            if (!morphDrawBoundsActive) return
            if (morphDrawRect.width() <= 0f || morphDrawRect.height() <= 0f) return
            val maxR = minOf(morphDrawRect.width(), morphDrawRect.height()) * 0.5f
            val r = morphCornerRadiusPx.coerceIn(0f, maxR)
            outline.setRoundRect(
                morphDrawRect.left.toInt(),
                morphDrawRect.top.toInt(),
                morphDrawRect.right.toInt(),
                morphDrawRect.bottom.toInt(),
                r
            )
        }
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
        if (!morphOutlineAttached) {
            morphOutlineAttached = true
            savedClipToOutline = clipToOutline
            savedOutlineProvider = outlineProvider
            clipToOutline = false
            outlineProvider = morphOutlineProvider
            invalidateOutline()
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
        if (morphOutlineAttached) {
            morphOutlineAttached = false
            clipToOutline = savedClipToOutline
            outlineProvider = savedOutlineProvider
            invalidateOutline()
        }
        invalidate()
        invalidateGlowAncestor()
    }

    fun copyMorphHitRect(outRect: Rect): Boolean {
        if (!morphDrawBoundsActive || morphDrawRect.isEmpty) return false
        outRect.set(
            morphDrawRect.left.toInt(),
            morphDrawRect.top.toInt(),
            morphDrawRect.right.toInt(),
            morphDrawRect.bottom.toInt()
        )
        return !outRect.isEmpty
    }

    fun activeMorphCornerRadiusPx(): Float = morphCornerRadiusPx

    /** Morph capsule rect in view-local coords while clipping is active, else null. */
    protected fun currentMorphRect(): RectF? = if (morphDrawBoundsActive) morphDrawRect else null

    protected fun isMorphClipping(): Boolean = morphDrawBoundsActive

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
}
