package com.evo.evorez.ui

import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.widget.LinearLayout
import kotlin.math.abs

/**
 * Stationary horizontal swipe gesture detector for the toolbar.
 * Keeps the bar 100% fixed in place (no translation or drag animation), preserves normal
 * button taps and 24dp system edge gestures, and triggers haptic feedback + history navigation.
 */
class NavBarSwipeLinearLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    var canHandleSwipe: () -> Boolean = { false }
    var onSwipeBack: () -> Boolean = { false }
    var onSwipeForward: () -> Boolean = { false }
    var isMorphing: Boolean = false

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val swipeInterceptSlopPx = maxOf(touchSlop * 2f, 18f * density)
    private val edgeGuardPx = 24f * density
    private val distanceThresholdPx = 48f * density
    private val velocityThresholdPx = 600f * density
    private val velocityMinDxPx = 24f * density

    private var velocityTracker: VelocityTracker? = null
    private var tracking = false
    private var intercepted = false
    private var downRawX = 0f
    private var downRawY = 0f

    private fun screenWidthPx(): Int = resources.displayMetrics.widthPixels

    private fun resetTracking() {
        tracking = false
        intercepted = false
        velocityTracker?.recycle()
        velocityTracker = null
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (isMorphing) {
            resetTracking()
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetTracking()
                if (ev.pointerCount == 1 && canHandleSwipe()) {
                    val rawX = ev.rawX
                    val width = screenWidthPx()
                    if (rawX >= edgeGuardPx && rawX <= width - edgeGuardPx) {
                        tracking = true
                        downRawX = rawX
                        downRawY = ev.rawY
                        velocityTracker = VelocityTracker.obtain()?.apply { addMovement(ev) }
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
                velocityTracker?.addMovement(ev)
                val dx = ev.rawX - downRawX
                val dy = ev.rawY - downRawY
                if (!intercepted) {
                    if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                        resetTracking()
                        return false
                    }
                    if (abs(dx) > swipeInterceptSlopPx && abs(dx) > abs(dy) * 2.0f) {
                        intercepted = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                        return true
                    }
                }
                return intercepted
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!intercepted) {
                    resetTracking()
                }
                return false
            }
            else -> return false
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!tracking) return super.onTouchEvent(event)
        velocityTracker?.addMovement(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (intercepted) {
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                if (intercepted) {
                    val dx = event.rawX - downRawX
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vx = velocityTracker?.xVelocity ?: 0f
                    resetTracking()

                    val triggeredBack = dx >= distanceThresholdPx ||
                        (vx >= velocityThresholdPx && dx >= velocityMinDxPx)
                    val triggeredForward = dx <= -distanceThresholdPx ||
                        (vx <= -velocityThresholdPx && dx <= -velocityMinDxPx)

                    if (triggeredBack) {
                        if (onSwipeBack()) {
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                    } else if (triggeredForward) {
                        if (onSwipeForward()) {
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                    }
                    return true
                }
                resetTracking()
            }
            MotionEvent.ACTION_CANCEL -> {
                val wasIntercepted = intercepted
                resetTracking()
                return wasIntercepted
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        resetTracking()
        super.onDetachedFromWindow()
    }
}
