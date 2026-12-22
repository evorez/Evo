package com.evo.evorez.ui

import android.view.View
import kotlin.math.min

/**
 * Attaches a [PillProgressBorderDrawable] as the view's foreground on first use and
 * exposes the pill loading-progress controls that containers now need as plain views.
 */
private fun View.pillProgressBorder(): PillProgressBorderDrawable {
    val existing = foreground as? PillProgressBorderDrawable
    if (existing != null) return existing
    val density = resources.displayMetrics.density
    val drawable = PillProgressBorderDrawable(
        density = density,
        topCornerDp = 999f,
        bottomCornerDp = 999f
    )
    drawable.onInvalidateCallback = { invalidate() }
    foreground = drawable
    return drawable
}

fun View.setProgressAccentColor(color: Int) {
    pillProgressBorder().setAccentColor(color)
    invalidate()
}

fun View.setLoadingProgress(progressPercent: Int) {
    val d = pillProgressBorder()
    if (height > 0) {
        val halfDp = (min(height, width) / 2f) / resources.displayMetrics.density
        d.setCornerRadiiDp(halfDp, halfDp)
    }
    d.setProgress(progressPercent)
    invalidate()
}

fun View.clearLoadingProgress() {
    pillProgressBorder().clearImmediately()
    invalidate()
}

fun View.completeLoadingProgress() {
    pillProgressBorder().completeAndFadeOut()
    invalidate()
}
