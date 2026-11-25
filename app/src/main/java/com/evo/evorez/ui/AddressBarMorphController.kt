package com.evo.evorez.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Single iOS-style morph controller driving the minimal <-> maximal transition for both
 * top and bottom address bar placements with zero alpha fading.
 */
class AddressBarMorphController(
    private val swipeBar: NavBarSwipeLinearLayout,
    private val flushSurface: FrostedBackdropView,
    private val omniboxSlot: FrameLayout,
    private val pillContainer: FrostedBackdropView,
    private val innerClipContainer: FrameLayout,
    private val leftIconsGroup: View,
    private val rightIconsGroup: View,
    private val domainDisplay: TextView,
    private val expandedNavRow: FrostedBackdropView? = null,
    private val onStateChanged: ((isExpanded: Boolean, isSettled: Boolean) -> Unit)? = null
) {

    companion object {
        private const val EXPAND_DURATION_MS = 260L
        private const val COLLAPSE_DURATION_MS = 220L
        private val MORPH_INTERPOLATOR = PathInterpolator(0.32f, 0.72f, 0f, 1f)
    }

    var morphFraction: Float = 1f
        private set

    val isExpanded: Boolean
        get() = morphFraction >= 0.99f

    val isMinimized: Boolean
        get() = morphFraction <= 0.01f

    val isAnimating: Boolean
        get() = animator?.isRunning == true

    private var animator: ValueAnimator? = null
    private var targetExpanded: Boolean = true
    private var isDockStyle: Boolean = false
    private var isTopPlacement: Boolean = false
    private var isTwoRowBottom: Boolean = false
    private var isEditing: Boolean = false
    private var navRowGapPx: Int = 0

    private val density: Float
        get() = pillContainer.resources.displayMetrics.density

    private val minHeightPx: Int
        get() = (34f * density).roundToInt()

    private val maxHeightPx: Int
        get() = (48f * density).roundToInt()

    private val dockFloatingMarginPx: Int
        get() = (8f * density).roundToInt()

    private val edgeSwipeSafeRightPx: Int
        get() = (24f * density).roundToInt()

    private val verticalTouchExpandPx: Int
        get() = (20f * density).roundToInt()

    private val hitRect = Rect()
    private val slotScreenLoc = IntArray(2)

    init {
        pillContainer.clipChildren = true
        pillContainer.clipToPadding = false
        innerClipContainer.clipChildren = true
        innerClipContainer.clipToPadding = false
        omniboxSlot.clipChildren = false
        omniboxSlot.clipToPadding = false
        expandedNavRow?.clipChildren = true
        expandedNavRow?.clipToPadding = true
    }

    fun configurePlacement(
        dockStyle: Boolean,
        topPlacement: Boolean,
        twoRowBottom: Boolean,
        editing: Boolean,
        navRowGapPx: Int
    ) {
        this.isDockStyle = dockStyle
        this.isTopPlacement = topPlacement
        this.isTwoRowBottom = twoRowBottom
        this.isEditing = editing
        this.navRowGapPx = navRowGapPx
        if (!isAnimating) {
            applyFraction(morphFraction, forceUpdateLayout = true)
            updateTouchDelegate(isSettledMinimized = !targetExpanded)
        }
    }

    fun setExpanded(expanded: Boolean, animated: Boolean) {
        targetExpanded = expanded
        val target = if (expanded) 1f else 0f

        if (!animated || omniboxSlot.width <= 0) {
            cancelAnimator()
            swipeBar.isMorphing = false
            setBlurAutoUpdateGuarded(true)
            applyFraction(target, forceUpdateLayout = true)
            updateTouchDelegate(isSettledMinimized = !expanded)
            onStateChanged?.invoke(expanded, true)
            return
        }

        if (!isAnimating && kotlin.math.abs(morphFraction - target) < 0.005f) {
            applyFraction(target, forceUpdateLayout = true)
            updateTouchDelegate(isSettledMinimized = !expanded)
            onStateChanged?.invoke(expanded, true)
            return
        }

        cancelAnimator()
        // Clear touch delegate before expanding so hit rects never linger during animation.
        omniboxSlot.touchDelegate = null
        swipeBar.isMorphing = true
        setBlurAutoUpdateGuarded(false)
        onStateChanged?.invoke(expanded, false)

        val startFraction = morphFraction
        val duration = if (expanded) EXPAND_DURATION_MS else COLLAPSE_DURATION_MS
        animator = ValueAnimator.ofFloat(startFraction, target).apply {
            this.duration = duration
            interpolator = MORPH_INTERPOLATOR
            addUpdateListener { anim ->
                val f = (anim.animatedValue as Float).coerceIn(0f, 1f)
                applyFraction(f, forceUpdateLayout = false)
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                    swipeBar.isMorphing = false
                    setBlurAutoUpdateGuarded(true)
                }

                override fun onAnimationEnd(animation: Animator) {
                    animator = null
                    swipeBar.isMorphing = false
                    setBlurAutoUpdateGuarded(true)
                    pillContainer.invalidate()
                    flushSurface.invalidate()
                    expandedNavRow?.invalidate()
                    if (!cancelled) {
                        applyFraction(target, forceUpdateLayout = true)
                        updateTouchDelegate(isSettledMinimized = !expanded)
                        onStateChanged?.invoke(expanded, true)
                    }
                }
            })
            start()
        }
    }

    fun refreshLayoutIfSettled() {
        if (!isAnimating) {
            applyFraction(morphFraction, forceUpdateLayout = true)
            updateTouchDelegate(isSettledMinimized = isMinimized)
        }
    }

    fun cancelAnimator() {
        animator?.cancel()
        animator = null
    }

    private fun setBlurAutoUpdateGuarded(enabled: Boolean) {
        pillContainer.setBlurAutoUpdate(enabled)
        flushSurface.setBlurAutoUpdate(enabled)
        expandedNavRow?.setBlurAutoUpdate(enabled)
    }

    private fun computeMaxPillWidth(): Int {
        val slotWidth = omniboxSlot.width
        if (slotWidth <= 0) return ViewGroup.LayoutParams.MATCH_PARENT
        val expandedMargin = if (isDockStyle || isEditing) 0 else dockFloatingMarginPx
        return (slotWidth - expandedMargin * 2).coerceAtLeast((120f * density).roundToInt())
    }

    private fun computeMinPillWidth(maxWidth: Int): Int {
        val text = domainDisplay.text?.toString().orEmpty()
        val textW = if (text.isBlank()) 0f else domainDisplay.paint.measureText(text)
        val padPx = (28f * density)
        val floorPx = (96f * density).roundToInt()
        val ceilingPx = if (maxWidth > 0) {
            (maxWidth * 0.85f).roundToInt().coerceAtLeast(floorPx)
        } else {
            (220f * density).roundToInt()
        }
        return (textW + padPx).roundToInt().coerceIn(floorPx, ceilingPx)
    }

    private fun applyFraction(f: Float, forceUpdateLayout: Boolean) {
        morphFraction = f.coerceIn(0f, 1f)
        val settledExpanded = morphFraction >= 0.999f && targetExpanded && !isAnimating

        val slotW = omniboxSlot.width
        val pillLp = pillContainer.layoutParams as? FrameLayout.LayoutParams
        val targetHeight = lerpInt(minHeightPx, maxHeightPx, morphFraction)

        // DOCK / Flush style: animate start/end margins 8dp -> 0dp in the same ValueAnimator.
        // FLOATING style: 8dp when not editing, 0dp when editing.
        val targetMarginH = when {
            isEditing -> lerpInt(dockFloatingMarginPx, 0, morphFraction)
            isDockStyle -> lerpInt(dockFloatingMarginPx, 0, morphFraction)
            else -> dockFloatingMarginPx
        }

        val currentPillWidth: Int
        if (pillLp != null) {
            var changed = forceUpdateLayout
            if (slotW > 0) {
                val maxW = computeMaxPillWidth()
                val minW = computeMinPillWidth(maxW)
                val w = if (settledExpanded) {
                    ViewGroup.LayoutParams.MATCH_PARENT
                } else {
                    lerpInt(minW, maxW, morphFraction)
                }
                currentPillWidth = if (w == ViewGroup.LayoutParams.MATCH_PARENT) maxW else w
                if (pillLp.width != w) {
                    pillLp.width = w
                    changed = true
                }
            } else {
                currentPillWidth = (220f * density).roundToInt()
                val desiredW = if (settledExpanded) {
                    ViewGroup.LayoutParams.MATCH_PARENT
                } else {
                    pillLp.width
                }
                if (pillLp.width != desiredW) {
                    pillLp.width = desiredW
                    changed = true
                }
            }
            if (pillLp.height != targetHeight) {
                pillLp.height = targetHeight
                changed = true
            }
            if (pillLp.marginStart != targetMarginH || pillLp.marginEnd != targetMarginH) {
                pillLp.marginStart = targetMarginH
                pillLp.marginEnd = targetMarginH
                changed = true
            }
            if (changed) {
                pillContainer.layoutParams = pillLp
                pillContainer.requestLayout()
            }
        } else {
            currentPillWidth = pillContainer.width.coerceAtLeast((120f * density).roundToInt())
        }

        // Recompute capsule radius every frame: radius = min(currentWidth, currentHeight) / 2f.
        val capsuleRadiusPx = minOf(currentPillWidth, targetHeight) * 0.5f
        val cornerDp = capsuleRadiusPx / density
        pillContainer.setCapsuleCornerRadiiDp(cornerDp)
        (pillContainer.background as? GradientDrawable)?.let { bg ->
            bg.cornerRadius = capsuleRadiusPx
        }

        // Inner icon reveal via translate + clip ONLY (zero alpha).
        val leftW = leftIconsGroup.width.takeIf { it > 0 } ?: (56f * density).roundToInt()
        val rightW = rightIconsGroup.width.takeIf { it > 0 } ?: (72f * density).roundToInt()
        val extraSlide = (6f * density)
        leftIconsGroup.translationX = -(leftW + extraSlide) * (1f - morphFraction)
        rightIconsGroup.translationX = +(rightW + extraSlide) * (1f - morphFraction)

        // Keep domain text dead-center with subtle 0.94 -> 1.0 micro-polish (zero alpha, zero translation).
        val scale = 0.94f + 0.06f * morphFraction
        domainDisplay.scaleX = scale
        domainDisplay.scaleY = scale
        domainDisplay.translationX = 0f

        val leftReserve = (leftW * morphFraction).roundToInt() + (10f * density).roundToInt()
        val rightReserve = (rightW * morphFraction).roundToInt() + (10f * density).roundToInt()
        val symmetricSide = maxOf(leftReserve, rightReserve)
        val minDomainMaxW = (64f * density).roundToInt()
        val desiredMaxTextW = (currentPillWidth - symmetricSide * 2).coerceAtLeast(minDomainMaxW)
        if (domainDisplay.maxWidth != desiredMaxTextW) {
            domainDisplay.maxWidth = desiredMaxTextW
        }

        // Two-row BOTTOM layout: collapse/expand nav row height/margin cleanly (clipped, zero alpha).
        expandedNavRow?.let { navRow ->
            if (isTwoRowBottom && !isEditing) {
                val navLp = navRow.layoutParams as? LinearLayout.LayoutParams
                if (navLp != null) {
                    val h = lerpInt(0, maxHeightPx, morphFraction)
                    val bMargin = lerpInt(0, navRowGapPx, morphFraction)
                    if (navLp.height != h || navLp.bottomMargin != bMargin) {
                        navLp.height = h
                        navLp.bottomMargin = bMargin
                        navRow.layoutParams = navLp
                    }
                    navRow.translationY = if (isTopPlacement) {
                        -(maxHeightPx * (1f - morphFraction))
                    } else {
                        maxHeightPx * (1f - morphFraction)
                    }
                }
            } else {
                navRow.translationY = 0f
            }
        }
    }

    private fun updateTouchDelegate(isSettledMinimized: Boolean) {
        if (!isSettledMinimized) {
            omniboxSlot.touchDelegate = null
            return
        }
        omniboxSlot.post {
            if (!isMinimized || isAnimating || !omniboxSlot.isAttachedToWindow) {
                omniboxSlot.touchDelegate = null
                return@post
            }
            pillContainer.getHitRect(hitRect)
            if (hitRect.isEmpty) {
                omniboxSlot.touchDelegate = null
                return@post
            }
            // Extend vertically by 18dp without altering visual bounds; mirror direction awareness
            // while keeping both top/bottom hitbox generous for minimized pill tapping.
            val expandV = verticalTouchExpandPx
            hitRect.top -= expandV
            hitRect.bottom += expandV

            // Edge-swipe-back safe zone: leave >= 24dp right screen edge untouched.
            omniboxSlot.getLocationOnScreen(slotScreenLoc)
            val screenWidth = omniboxSlot.resources.displayMetrics.widthPixels
            val maxAllowedLocalRight = (screenWidth - edgeSwipeSafeRightPx) - slotScreenLoc[0]
            if (hitRect.right > maxAllowedLocalRight) {
                hitRect.right = maxAllowedLocalRight
            }
            if (hitRect.right > hitRect.left && hitRect.bottom > hitRect.top) {
                omniboxSlot.touchDelegate = TouchDelegate(hitRect, pillContainer)
            } else {
                omniboxSlot.touchDelegate = null
            }
        }
    }

    private fun lerpInt(start: Int, end: Int, fraction: Float): Int {
        return (start + (end - start) * fraction).roundToInt()
    }
}
