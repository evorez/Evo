package com.evo.evorez.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * Root container for the browser toolbar dock and floating action pills.
 * Supports vertical drag interception when long-press repositioning is active.
 */
class ToolbarGlowFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var isDragInterceptActive: Boolean = false
    var lastDownRawY: Float = 0f
        private set
    var onDragTouchEvent: ((MotionEvent) -> Boolean)? = null

    init {
        clipChildren = false
        clipToPadding = false
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            lastDownRawY = ev.rawY
        }
        if (isDragInterceptActive) {
            return true
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isDragInterceptActive) {
            onDragTouchEvent?.invoke(event)
            return true
        }
        return super.onTouchEvent(event)
    }
}
