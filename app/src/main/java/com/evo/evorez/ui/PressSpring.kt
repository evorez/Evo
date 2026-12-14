package com.evo.evorez.ui

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator

/**
 * EVO ALIVE — tactile press feedback.
 * Scales the view down on touch and springs it back with an overshoot on release.
 * The handlers never consume the event, so clicks, long-press and drag keep working.
 */
fun pressVisual(v: View, event: MotionEvent, pressScale: Float = 0.955f) {
    when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
            v.animate().cancel()
            v.animate()
                .scaleX(pressScale)
                .scaleY(pressScale)
                .setDuration(80L)
                .setInterpolator(AccelerateInterpolator())
                .start()
        }
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
            v.animate().cancel()
            v.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(200L)
                .setInterpolator(OvershootInterpolator(1.7f))
                .start()
        }
    }
}

@SuppressLint("ClickableViewAccessibility")
fun pressSpringListener(pressScale: Float = 0.955f): View.OnTouchListener =
    View.OnTouchListener { v, event ->
        pressVisual(v, event, pressScale)
        false
    }

@SuppressLint("ClickableViewAccessibility")
fun View.pressSpring(pressScale: Float = 0.955f) {
    setOnTouchListener(pressSpringListener(pressScale))
}
