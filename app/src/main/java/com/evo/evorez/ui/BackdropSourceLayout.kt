package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.RecordingCanvas
import android.graphics.RenderNode
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import java.util.WeakHashMap

/**
 * Wraps the browser content root inside BlurTarget so FrostedBackdropView siblings can read
 * a single hardware RenderNode snapshot per frame and apply API 31+ RenderEffect blur + saturation.
 */
class BackdropSourceLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    @RequiresApi(Build.VERSION_CODES.S)
    private class Api31NodeHolder {
        val node = RenderNode("EvoBackdropSource")
    }

    private val api31Holder: Api31NodeHolder? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Api31NodeHolder() else null

    private val observers = WeakHashMap<FrostedBackdropView, Boolean>()

    fun registerObserver(view: FrostedBackdropView) {
        observers[view] = true
    }

    fun unregisterObserver(view: FrostedBackdropView) {
        observers.remove(view)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    internal fun getRenderNode(): RenderNode? = api31Holder?.node

    override fun dispatchDraw(canvas: Canvas) {
        val holder = api31Holder
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            holder != null &&
            canvas.isHardwareAccelerated &&
            width > 0 &&
            height > 0 &&
            hasActiveObserver()
        ) {
            holder.node.setPosition(0, 0, width, height)
            val rec: RecordingCanvas = holder.node.beginRecording()
            super.dispatchDraw(rec)
            holder.node.endRecording()
            canvas.drawRenderNode(holder.node)
        } else {
            super.dispatchDraw(canvas)
        }
    }

    override fun onDescendantInvalidated(child: View, descendant: View) {
        super.onDescendantInvalidated(child, descendant)
        notifyObservers()
    }

    private fun hasActiveObserver(): Boolean {
        if (observers.isEmpty()) return false
        for (obs in observers.keys) {
            if (obs.isAttachedToWindow && obs.visibility == View.VISIBLE && obs.isActiveBlur()) {
                return true
            }
        }
        return false
    }

    private fun notifyObservers() {
        if (observers.isEmpty()) return
        for (obs in observers.keys) {
            if (obs.isAttachedToWindow && obs.visibility == View.VISIBLE && obs.isActiveBlur()) {
                obs.invalidate()
            }
        }
    }
}
