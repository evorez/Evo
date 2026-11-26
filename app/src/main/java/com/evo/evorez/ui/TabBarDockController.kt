package com.evo.evorez.ui

import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import androidx.core.view.GestureDetectorCompat
import com.evo.evorez.PrefsManager
import kotlin.math.hypot

/**
 * Explicit gesture & lifecycle state machine for Minimize-to-Edge "Dock Handle" on the TabBar.
 *
 * State Machine Transitions:
 * - IDLE -> LONG_PRESS : Native GestureDetector detects a long-press (~450ms) on the TabBar.
 * - LONG_PRESS -> IDLE : User releases rapidly without dragging past touch slop (prevents accidental docking).
 * - LONG_PRESS -> DRAGGING : User moves pointer past scaledTouchSlop (or begins dragging).
 * - DRAGGING -> DOCKED : User releases pointer inside a configurable outer-edge Dock Zone (DOCK_ZONE_EDGE_DP).
 * - DRAGGING -> IDLE : User releases outside Dock Zones (falls back to standard TabBar reposition) or cancels.
 * - DOCKED -> RESTORING : User taps the edge DockHandle once.
 * - RESTORING -> IDLE : Expand animation finishes and full TabBar is visible at the docked edge.
 */
class TabBarDockController(
    initialDocked: Boolean = false
) {
    enum class DockState {
        IDLE,
        LONG_PRESS,
        DRAGGING,
        DOCKED,
        RESTORING
    }

    companion object {
        /** Width/height from screen edge that activates Minimize-to-Edge docking. */
        const val DOCK_ZONE_EDGE_DP = 24f

        /** Smooth easing duration for collapse, expand, and snap transitions. */
        const val DOCK_ANIMATION_DURATION_MS = 250L

        /** Reference long-press threshold aligned with Android ViewConfiguration.getLongPressTimeout(). */
        const val LONG_PRESS_THRESHOLD_MS = 450L

        val DOCK_EASING = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    }

    var state: DockState = if (initialDocked) DockState.DOCKED else DockState.IDLE
        private set

    private var pressOriginX: Float = 0f
    private var pressOriginY: Float = 0f

    fun syncPersistedDocked(docked: Boolean) {
        state = if (docked) DockState.DOCKED else DockState.IDLE
    }

    fun transitionTo(next: DockState): Boolean {
        val valid = when (state) {
            DockState.IDLE -> next == DockState.LONG_PRESS || next == DockState.DOCKED
            DockState.LONG_PRESS -> next == DockState.DRAGGING || next == DockState.IDLE
            DockState.DRAGGING -> next == DockState.DOCKED || next == DockState.IDLE
            DockState.DOCKED -> next == DockState.RESTORING || next == DockState.IDLE
            DockState.RESTORING -> next == DockState.IDLE || next == DockState.DOCKED
        }
        if (!valid) return false
        state = next
        return true
    }

    fun beginLongPress(rawX: Float, rawY: Float): Boolean {
        pressOriginX = rawX
        pressOriginY = rawY
        return transitionTo(DockState.LONG_PRESS)
    }

    fun maybeAdvanceToDragging(rawX: Float, rawY: Float, context: Context): Boolean {
        if (state == DockState.DRAGGING) return true
        if (state != DockState.LONG_PRESS) return false
        val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        val dist = hypot((rawX - pressOriginX).toDouble(), (rawY - pressOriginY).toDouble())
        if (dist >= slop) {
            return transitionTo(DockState.DRAGGING)
        }
        return false
    }

    /**
     * Returns the target edge placement if [rawX]/[rawY] lies inside the outer [DOCK_ZONE_EDGE_DP]
     * Dock Zone of [hostView], or null if the pointer is inside the inner reposition area.
     */
    fun resolveEdgeDockTarget(
        rawX: Float,
        rawY: Float,
        hostView: View
    ): PrefsManager.TabBarPlacement? {
        val w = hostView.width
        val h = hostView.height
        if (w <= 0 || h <= 0) return null

        val density = hostView.resources.displayMetrics.density
        val edgePx = DOCK_ZONE_EDGE_DP * density
        val loc = IntArray(2)
        hostView.getLocationOnScreen(loc)
        val lx = (rawX - loc[0]).coerceIn(0f, w.toFloat())
        val ly = (rawY - loc[1]).coerceIn(0f, h.toFloat())

        val candidates = mutableListOf<Pair<PrefsManager.TabBarPlacement, Float>>()
        if (ly <= edgePx) candidates.add(PrefsManager.TabBarPlacement.TOP_HORIZONTAL to ly)
        if ((h - ly) <= edgePx) candidates.add(PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL to (h - ly))
        if (lx <= edgePx) candidates.add(PrefsManager.TabBarPlacement.LEFT_VERTICAL to lx)
        if ((w - lx) <= edgePx) candidates.add(PrefsManager.TabBarPlacement.RIGHT_VERTICAL to (w - lx))

        return candidates.minByOrNull { it.second }?.first
    }

    /**
     * Wraps Android's native GestureDetectorCompat so TabBar long-press triggers cleanly without
     * hand-rolled timing logic.
     */
    fun createLongPressDetector(
        context: Context,
        onLongPressTriggered: (MotionEvent) -> Unit
    ): GestureDetectorCompat {
        return GestureDetectorCompat(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onLongPress(e: MotionEvent) {
                    onLongPressTriggered(e)
                }
            }
        ).apply {
            setIsLongpressEnabled(true)
        }
    }
}
