package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.RecordingCanvas
import android.graphics.RenderNode
import android.os.Build
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import java.util.WeakHashMap

/**
 * Wraps the browser content root so LiquidGlassView siblings can read a single hardware
 * RenderNode snapshot per frame and apply API 31+ RenderEffect blur + saturation.
 * This is genuine backdrop sampling: the snapshot holds the live page content drawn behind
 * the floating bar. On pre-API-31 devices observers fall back to a translucent tint.
 */
interface BackdropSamplingView {
    /** Whether this view currently wants backdrop frames (quality gate). */
    fun isActiveBlur(): Boolean
}
class BackdropSourceLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    companion object {
        private const val VIDEO_PULSE_INTERVAL_MS = 33L
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private class Api31NodeHolder {
        val node = RenderNode("EvoBackdropSource")
        var isRecording = false
    }

    private val api31Holder: Api31NodeHolder? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Api31NodeHolder() else null

    private val observers = WeakHashMap<BackdropSamplingView, Boolean>()
    private var videoPlaybackActive = false
    private var videoPulseScheduled = false
    private var lastDispatchDrawMs = 0L

    private val videoPulseRunnable = Runnable {
        videoPulseScheduled = false
        if (!videoPlaybackActive || !isAttachedToWindow || visibility != View.VISIBLE || !hasActiveObserver()) {
            return@Runnable
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastDispatchDrawMs >= VIDEO_PULSE_INTERVAL_MS - 6L) {
            invalidate()
            notifyObservers()
        }
        scheduleVideoPulseIfNeeded()
    }

    fun registerObserver(view: BackdropSamplingView) {
        observers[view] = true
        if (videoPlaybackActive) {
            scheduleVideoPulseIfNeeded()
        }
    }

    fun unregisterObserver(view: BackdropSamplingView) {
        observers.remove(view)
        if (!hasActiveObserver()) {
            cancelVideoPulse()
        }
    }

    fun setVideoPlaybackActive(active: Boolean) {
        if (videoPlaybackActive == active) {
            if (active) scheduleVideoPulseIfNeeded()
            return
        }
        videoPlaybackActive = active
        if (active) {
            invalidate()
            notifyObservers()
            scheduleVideoPulseIfNeeded()
        } else {
            cancelVideoPulse()
        }
    }

    private fun scheduleVideoPulseIfNeeded() {
        if (videoPulseScheduled || !videoPlaybackActive || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (!isAttachedToWindow || visibility != View.VISIBLE || !hasActiveObserver()) return
        videoPulseScheduled = true
        postOnAnimationDelayed(videoPulseRunnable, VIDEO_PULSE_INTERVAL_MS)
    }

    private fun cancelVideoPulse() {
        if (videoPulseScheduled) {
            removeCallbacks(videoPulseRunnable)
            videoPulseScheduled = false
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (videoPlaybackActive) {
            scheduleVideoPulseIfNeeded()
        }
    }

    override fun onDetachedFromWindow() {
        cancelVideoPulse()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible && videoPlaybackActive) {
            scheduleVideoPulseIfNeeded()
        } else if (!isVisible) {
            cancelVideoPulse()
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    internal fun getRenderNode(): RenderNode? {
        val holder = api31Holder ?: return null
        return if (holder.isRecording) null else holder.node
    }

    override fun dispatchDraw(canvas: Canvas) {
        lastDispatchDrawMs = SystemClock.uptimeMillis()
        val holder = api31Holder
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            holder != null &&
            !holder.isRecording &&
            canvas.isHardwareAccelerated &&
            width > 0 &&
            height > 0 &&
            hasActiveObserver()
        ) {
            var recorded = false
            try {
                holder.node.setPosition(0, 0, width, height)
                val rec: RecordingCanvas = holder.node.beginRecording()
                holder.isRecording = true
                try {
                    super.dispatchDraw(rec)
                    recorded = true
                } finally {
                    holder.isRecording = false
                    holder.node.endRecording()
                }
            } catch (_: Throwable) {
                recorded = false
            }
            if (recorded && holder.node.hasDisplayList()) {
                canvas.drawRenderNode(holder.node)
            } else {
                super.dispatchDraw(canvas)
            }
        } else {
            super.dispatchDraw(canvas)
        }
    }

    override fun onDescendantInvalidated(child: View, descendant: View) {
        super.onDescendantInvalidated(child, descendant)
        notifyObservers()
    }

    private fun BackdropSamplingView.viewOrNull(): View? = this as? View

    private fun hasActiveObserver(): Boolean {
        if (observers.isEmpty()) return false
        for (obs in observers.keys) {
            val v = obs.viewOrNull()
            if (v != null && v.isAttachedToWindow && v.isShown && obs.isActiveBlur()) {
                return true
            }
        }
        return false
    }

    private fun notifyObservers() {
        if (observers.isEmpty()) return
        for (obs in observers.keys) {
            val v = obs.viewOrNull()
            if (v != null && v.isAttachedToWindow && v.isShown && obs.isActiveBlur()) {
                v.invalidate()
            }
        }
    }
}
