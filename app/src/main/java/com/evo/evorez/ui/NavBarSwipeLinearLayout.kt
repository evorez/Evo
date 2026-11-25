package com.evo.evorez.ui

import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import kotlin.math.abs

/**
 * Horizontal swipe gesture container for the expanded bottom navigation pill.
 * Ignores touches starting near physical screen edges so system back-gesture navigation
 * stays untouched, preserves normal button taps, and handles swipe-right (back) /
 * swipe-left (forward) history navigation with light haptic + subtle pill feedback.
 */
class NavBarSwipeLinearLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    var canHandleSwipe: () -> Boolean = { false }
    var onSwipeBack: () -> Boolean = { false }
    var onSwipeForward: () -> Boolean = { false }
    var visualTarget: View? = null

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val edgeGuardPx = 24f * density
    private val distanceThresholdPx = 48f * density
    private val velocityThresholdPx = 600f * density
    private val velocityMinDxPx = 24f * density
    private val maxDragOffsetPx = 18f * density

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
                    if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.3f) {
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
        val target = visualTarget ?: this

        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (intercepted) {
                    val dx = event.rawX - downRawX
                    target.animate().cancel()
                    target.translationX = (dx * 0.25f).coerceIn(-maxDragOffsetPx, maxDragOffsetPx)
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

                    when {
                        triggeredBack -> {
                            val navigated = onSwipeBack()
                            if (navigated) {
                                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                animateFeedback(target, 12f * density)
                            } else {
                                animateFeedback(target, 6f * density)
                            }
                        }
                        triggeredForward -> {
                            val navigated = onSwipeForward()
                            if (navigated) {
                                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                animateFeedback(target, -12f * density)
                            } else {
                                animateFeedback(target, -6f * density)
                            }
                        }
                        else -> {
                            target.animate()
                                .translationX(0f)
                                .setDuration(140L)
                                .setInterpolator(DecelerateInterpolator())
                                .start()
                        }
                    }
                    return true
                }
                resetTracking()
            }
            MotionEvent.ACTION_CANCEL -> {
                if (intercepted) {
                    target.animate()
                        .translationX(0f)
                        .setDuration(140L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                resetTracking()
                return intercepted
            }
        }
        return super.onTouchEvent(event)
    }

    private fun animateFeedback(target: View, peakPx: Float) {
        target.animate().cancel()
        target.animate()
            .translationX(peakPx)
            .setDuration(75L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                target.animate()
                    .translationX(0f)
                    .setDuration(150L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
            .start()
    }

    override fun onDetachedFromWindow() {
        resetTracking()
        super.onDetachedFromWindow()
    }
}
