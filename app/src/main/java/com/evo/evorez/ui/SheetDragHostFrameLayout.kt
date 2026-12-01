package com.evo.evorez.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent

/**
 * Overlay host for the docked bottom sheet that keeps active tile drags unbroken even if the
 * originating folder overlay closes mid-drag or grid items animate/shift underneath,
 * and renders light-mode outer white glow behind the sheet.
 */
class SheetDragHostFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : SheetGlowOverlayLayout(context, attrs, defStyleAttr) {

    var isTileDragActive: Boolean = false
    var lastTouchRawX: Float = 0f
        private set
    var lastTouchRawY: Float = 0f
        private set

    var onDragMove: ((rawX: Float, rawY: Float) -> Unit)? = null
    var onDragEnd: ((rawX: Float, rawY: Float, cancelled: Boolean) -> Unit)? = null

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_MOVE) {
            lastTouchRawX = ev.rawX
            lastTouchRawY = ev.rawY
        }
        if (isTileDragActive) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    onDragMove?.invoke(ev.rawX, ev.rawY)
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    onDragEnd?.invoke(ev.rawX, ev.rawY, false)
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    onDragEnd?.invoke(ev.rawX, ev.rawY, true)
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (isTileDragActive) return true
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isTileDragActive) return true
        return super.onTouchEvent(event)
    }
}
