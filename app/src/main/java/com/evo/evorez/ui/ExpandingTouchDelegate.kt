package com.evo.evorez.ui

import android.graphics.Rect
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup

/**
 * Expands the touch area of several views to a minimum target size
 * (e.g. 48x48dp) without changing their on-screen layout.
 *
 * The delegate is installed on [owner] (any ancestor of the target views);
 * zone rectangles are kept in [owner]'s coordinate space and refreshed on
 * every layout pass, so nested targets work correctly.
 *
 * Behaviour:
 *  - A point that already lands inside a view's REAL bounds is NOT claimed
 *    (returns false) → normal dispatch runs, existing tap behaviour is
 *    completely untouched.
 *  - A point in the padded dead-zone around a view (but outside every real
 *    bound) is claimed and routed to that view, giving a >= minPx touch
 *    target on each axis the owner's bounds allow.
 */
class ExpandingTouchDelegate(
    private val owner: ViewGroup,
    private val zones: List<Zone>
) : TouchDelegate(Rect(), zones.first().view) {

    class Zone(val view: View, val minPx: Int) {
        internal val actual = Rect()
        internal val expanded = Rect()

        fun refresh(owner: View) {
            val ownerLoc = IntArray(2)
            val viewLoc = IntArray(2)
            owner.getLocationOnScreen(ownerLoc)
            view.getLocationOnScreen(viewLoc)
            val left = viewLoc[0] - ownerLoc[0]
            val top = viewLoc[1] - ownerLoc[1]
            actual.set(left, top, left + view.width, top + view.height)
            val half = minPx / 2
            val cx = actual.centerX()
            val cy = actual.centerY()
            expanded.set(cx - half, cy - half, cx + half, cy + half)
            expanded.union(actual)
        }
    }

    private var active: Zone? = null

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x.toInt()
        val y = event.y.toInt()
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                active = null
                for (z in zones) {
                    if (z.actual.contains(x, y)) return false // real hit → normal dispatch
                }
                val z = zones.firstOrNull { it.expanded.contains(x, y) } ?: return false
                active = z
                dispatchTo(z, event)
            }
            else -> {
                val z = active ?: return false
                if (event.actionMasked == MotionEvent.ACTION_UP ||
                    event.actionMasked == MotionEvent.ACTION_CANCEL
                ) {
                    active = null
                }
                dispatchTo(z, event)
            }
        }
    }

    private fun dispatchTo(z: Zone, event: MotionEvent): Boolean {
        val ev = MotionEvent.obtain(event)
        ev.offsetLocation(-z.actual.left.toFloat(), -z.actual.top.toFloat())
        val handled = z.view.dispatchTouchEvent(ev)
        ev.recycle()
        return handled
    }
}
