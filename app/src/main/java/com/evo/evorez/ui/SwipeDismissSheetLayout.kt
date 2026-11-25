package com.evo.evorez.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import kotlin.math.abs

/**
 * Container inside the frosted bottom sheet that lets horizontal swipes pass through to ViewPager2
 * while intercepting vertical downward drags to pull down and dismiss the sheet.
 */
class SwipeDismissSheetLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    var sheetSurface: View? = null
    var scrimView: View? = null
    var scrollableChild: View? = null
    var canStartSheetDrag: (() -> Boolean)? = null
    var onDismissRequested: (() -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minFlingVelocity = 420f * resources.displayMetrics.density

    private var downX = 0f
    private var downY = 0f
    private var lastRawY = 0f
    private var draggingVertically = false
    private var velocityTracker: VelocityTracker? = null

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (canStartSheetDrag?.invoke() == false) {
            draggingVertically = false
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                lastRawY = ev.rawY
                draggingVertically = false
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                val childCanScrollUp = scrollableChild?.canScrollVertically(-1) == true
                if (!childCanScrollUp && dy > touchSlop && dy > abs(dx) * 1.25f) {
                    draggingVertically = true
                    lastRawY = ev.rawY
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                draggingVertically = false
                velocityTracker?.recycle()
                velocityTracker = null
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val target = sheetSurface ?: return super.onTouchEvent(event)
        velocityTracker?.addMovement(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = event.rawY
                lastRawY = event.rawY
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = (event.rawY - downY).coerceAtLeast(0f)
                target.translationY = dy
                val h = target.height.takeIf { it > 0 }?.toFloat() ?: 400f
                scrimView?.alpha = (1f - (dy / h) * 0.85f).coerceIn(0f, 1f)
                lastRawY = event.rawY
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.computeCurrentVelocity(1000)
                val yVel = velocityTracker?.yVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null
                draggingVertically = false

                val h = target.height.takeIf { it > 0 }?.toFloat() ?: 400f
                if (target.translationY > h * 0.24f || yVel > minFlingVelocity) {
                    onDismissRequested?.invoke()
                } else {
                    target.animate()
                        .translationY(0f)
                        .setDuration(180L)
                        .start()
                    scrimView?.animate()
                        ?.alpha(1f)
                        ?.setDuration(180L)
                        ?.start()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
