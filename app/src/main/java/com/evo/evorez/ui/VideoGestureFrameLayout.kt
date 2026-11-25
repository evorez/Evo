package com.evo.evorez.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * Fullscreen HTML5 video container that preserves taps and horizontal scrubbing for video
 * player controls while intercepting vertical drags (excluding 24dp screen edges) to adjust
 * brightness (left 50%) and media volume (right 50%).
 */
class VideoGestureFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var gesturesEnabled: () -> Boolean = { true }
    var onGestureBegin: (isLeftSide: Boolean) -> Unit = {}
    var onVerticalDragDelta: (isLeftSide: Boolean, deltaFraction: Float) -> Unit = { _, _ -> }
    var onGestureEnd: () -> Unit = {}

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val edgeGuardPx = 24f * density

    private var tracking = false
    private var intercepted = false
    private var isLeftHalf = true
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawY = 0f

    private fun resetTracking() {
        tracking = false
        intercepted = false
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetTracking()
                if (ev.pointerCount == 1 && gesturesEnabled()) {
                    val w = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
                    val h = height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
                    val rx = ev.rawX
                    val ry = ev.rawY
                    if (rx >= edgeGuardPx && rx <= w - edgeGuardPx &&
                        ry >= edgeGuardPx && ry <= h - edgeGuardPx
                    ) {
                        tracking = true
                        isLeftHalf = rx < w * 0.5f
                        downRawX = rx
                        downRawY = ry
                        lastRawY = ry
                    }
                }
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                if (ev.pointerCount > 1) {
                    resetTracking()
                    return false
                }
                val dx = ev.rawX - downRawX
                val dy = ev.rawY - downRawY
                if (!intercepted) {
                    if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                        resetTracking()
                        return false
                    }
                    if (abs(dy) > touchSlop && abs(dy) > abs(dx) * 1.4f) {
                        intercepted = true
                        lastRawY = ev.rawY
                        parent?.requestDisallowInterceptTouchEvent(true)
                        onGestureBegin(isLeftHalf)
                        return true
                    }
                }
                return intercepted
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (intercepted) {
                    onGestureEnd()
                }
                resetTracking()
                return false
            }
            else -> return false
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!tracking) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (intercepted) {
                    val dy = event.rawY - lastRawY
                    lastRawY = event.rawY
                    val h = height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
                    val dragSpanPx = maxOf(h * 0.55f, 180f * density)
                    val deltaFraction = -dy / dragSpanPx
                    if (deltaFraction != 0f) {
                        onVerticalDragDelta(isLeftHalf, deltaFraction)
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (intercepted) {
                    onGestureEnd()
                    resetTracking()
                    return true
                }
                resetTracking()
            }
        }
        return super.onTouchEvent(event)
    }
}
