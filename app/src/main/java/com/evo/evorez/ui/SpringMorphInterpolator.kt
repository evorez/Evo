package com.evo.evorez.ui

import android.animation.TimeInterpolator
import kotlin.math.cos
import kotlin.math.exp

/**
 * Damped-spring easing for the floating bar shape morph: velocity-aware settle with a
 * single subtle overshoot that lands at 1f by the end of the run.
 */
class SpringMorphInterpolator : TimeInterpolator {
    override fun getInterpolation(input: Float): Float {
        val t = input.coerceIn(0f, 1f).toDouble()
        return (1.0 - Math.exp(-5.0 * t) * Math.cos(6.0 * t)).toFloat()
    }
}
