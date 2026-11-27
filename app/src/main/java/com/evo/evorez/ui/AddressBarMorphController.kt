package com.evo.evorez.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Rect
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Single iOS-style morph controller driving the minimal <-> maximal transition for both
 * top and bottom address bar placements with zero alpha fading and zero per-frame layout passes.
 *
 * The outer toolbar envelope stays fixed at the maximized height; per-frame animation mutates
 * only GPU-composited properties (translationX, translationY, scaleX, scaleY) and
 * FrostedBackdropView.setMorphDrawBounds() so the WebView, tab strip, and baseline never jump.
 */
class AddressBarMorphController(
    private val swipeBar: NavBarSwipeLinearLayout,
    private val flushSurface: FrostedBackdropView,
    private val chromeRow: ViewGroup,
    private val tabsPill: View,
    private val menuPill: View,
    private val omniboxSlot: FrameLayout,
    private val pillContainer: FrostedBackdropView,
    private val innerClipContainer: FrameLayout,
    private val leftIconsGroup: View,
    private val rightIconsGroup: View,
    private val shareAction: View,
    private val reloadAction: View,
    private val domainDisplay: TextView,
    private val expandedNavRow: FrostedBackdropView? = null,
    private val unifiedLeftCluster: View? = null,
    private val unifiedDomainGroup: View? = null,
    private val unifiedRightCluster: View? = null,
    private val unifiedDomainDisplay: TextView? = null,
    private val unifiedShieldIcon: View? = null,
    private val unifiedLockIcon: View? = null,
    private val unifiedTouchButtons: List<View> = emptyList(),
    private val unifiedInteractiveViews: List<View> = emptyList(),
    private val onPrepareExpandActions: (() -> Unit)? = null,
    private val onStateChanged: ((isExpanded: Boolean, isSettled: Boolean) -> Unit)? = null
) {

    companion object {
        const val UNIFIED_CAPSULE_BAR = true
        const val MINIMAL_HEIGHT_DP = 36f
        const val MAXIMIZED_HEIGHT_DP = 42f
        const val MAXIMIZED_HEIGHT_SCALE = MAXIMIZED_HEIGHT_DP / MINIMAL_HEIGHT_DP

        fun minimalHeightPx(density: Float): Int = (MINIMAL_HEIGHT_DP * density).roundToInt()

        fun maximizedHeightPx(density: Float): Int = (MAXIMIZED_HEIGHT_DP * density).roundToInt()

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

    val isTargetExpanded: Boolean
        get() = targetExpanded

    val isAnimating: Boolean
        get() = morphAnimator.isRunning

    private var targetExpanded: Boolean = true
    private var animEndFraction: Float = 1f
    private var animTargetExpanded: Boolean = true
    private var isCancelledForRetarget: Boolean = false
    private var isCancelledExplicitly: Boolean = false

    private var isDockStyle: Boolean = false
    private var isTopPlacement: Boolean = false
    private var isTwoRowBottom: Boolean = false
    private var isEditing: Boolean = false
    var preserveSidePillsForHiddenOmnibox: Boolean = false
    private var wantsShieldVisible: Boolean = true
    private var wantsLockVisible: Boolean = true
    private var lastExpandedLeftClusterW: Float = 0f
    private var lastExpandedRightClusterW: Float = 0f
    private var navRowGapPx: Int = 0
    private var chromeSidePadPx: Int = 0
    private var dockInnerVerticalPadPx: Int = 0
    private var dockBottomInsetPx: Int = 0
    private var dockTopInsetPx: Int = 0

    private val density: Float
        get() = pillContainer.resources.displayMetrics.density

    private val minHeightPx: Int
        get() = minimalHeightPx(density)

    private val maxHeightPx: Int
        get() = maximizedHeightPx(density)

    private val dockFloatingMarginPx: Int
        get() = (6f * density).roundToInt()

    private val edgeSwipeSafeRightPx: Int
        get() = (24f * density).roundToInt()

    private val verticalTouchExpandPx: Int
        get() = (18f * density).roundToInt()

    private val hitRect = Rect()
    private val slotScreenLoc = IntArray(2)

    private val morphAnimator: ValueAnimator = ValueAnimator().apply {
        interpolator = MORPH_INTERPOLATOR
        addUpdateListener { anim ->
            val f = (anim.animatedValue as Float).coerceIn(0f, 1f)
            applyFraction(f, allowTextMaxWidthUpdate = false)
        }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationCancel(animation: Animator) {
                if (!isCancelledForRetarget) {
                    isCancelledExplicitly = true
                    swipeBar.isMorphing = false
                    setBlurAutoUpdateGuarded(true)
                }
            }

            override fun onAnimationEnd(animation: Animator) {
                if (isCancelledForRetarget) {
                    isCancelledForRetarget = false
                    return
                }
                swipeBar.isMorphing = false
                setBlurAutoUpdateGuarded(true)
                pillContainer.invalidate()
                flushSurface.invalidate()
                expandedNavRow?.invalidate()
                if (!isCancelledExplicitly) {
                    applyFraction(animEndFraction, allowTextMaxWidthUpdate = true)
                    updateTouchDelegate(isSettledMinimized = !animTargetExpanded)
                    onStateChanged?.invoke(animTargetExpanded, true)
                }
                isCancelledExplicitly = false
            }
        })
    }

    init {
        chromeRow.clipChildren = false
        chromeRow.clipToPadding = false
        pillContainer.clipChildren = true
        pillContainer.clipToPadding = false
        innerClipContainer.clipChildren = true
        innerClipContainer.clipToPadding = false
        omniboxSlot.clipChildren = false
        omniboxSlot.clipToPadding = false
        omniboxSlot.translationZ = 4f * density
        pillContainer.translationZ = 4f * density
        expandedNavRow?.clipChildren = true
        expandedNavRow?.clipToPadding = true
    }

    fun configurePlacement(
        dockStyle: Boolean,
        topPlacement: Boolean,
        twoRowBottom: Boolean,
        editing: Boolean,
        navRowGapPx: Int,
        chromeSidePadPx: Int = this.chromeSidePadPx,
        dockInnerVerticalPadPx: Int = this.dockInnerVerticalPadPx,
        dockBottomInsetPx: Int = this.dockBottomInsetPx,
        dockTopInsetPx: Int = this.dockTopInsetPx
    ) {
        this.isDockStyle = dockStyle
        this.isTopPlacement = topPlacement
        this.isTwoRowBottom = twoRowBottom
        this.isEditing = editing
        this.navRowGapPx = navRowGapPx
        this.chromeSidePadPx = chromeSidePadPx
        this.dockInnerVerticalPadPx = dockInnerVerticalPadPx
        this.dockBottomInsetPx = dockBottomInsetPx
        this.dockTopInsetPx = dockTopInsetPx
        if (!isAnimating) {
            applyFraction(morphFraction, allowTextMaxWidthUpdate = true)
            updateTouchDelegate(isSettledMinimized = !targetExpanded)
        }
    }

    fun setExpanded(expanded: Boolean, animated: Boolean) {
        val target = if (expanded) 1f else 0f

        if (!animated || (omniboxSlot.width <= 0 && chromeRow.width <= 0)) {
            targetExpanded = expanded
            cancelAnimator()
            swipeBar.isMorphing = false
            setBlurAutoUpdateGuarded(true)
            if (expanded) {
                prepareVisibleForExpand()
            }
            applyFraction(target, allowTextMaxWidthUpdate = true)
            updateTouchDelegate(isSettledMinimized = !expanded)
            onStateChanged?.invoke(expanded, true)
            return
        }

        if (morphAnimator.isRunning && targetExpanded == expanded) {
            return
        }

        if (!morphAnimator.isRunning && targetExpanded == expanded && abs(morphFraction - target) < 0.005f) {
            if (expanded) {
                prepareVisibleForExpand()
            }
            applyFraction(target, allowTextMaxWidthUpdate = true)
            updateTouchDelegate(isSettledMinimized = !expanded)
            onStateChanged?.invoke(expanded, true)
            return
        }

        targetExpanded = expanded
        omniboxSlot.touchDelegate = null
        swipeBar.touchDelegate = null

        if (expanded) {
            prepareVisibleForExpand()
        }

        if (morphAnimator.isRunning) {
            isCancelledForRetarget = true
            morphAnimator.cancel()
            isCancelledForRetarget = false
        }
        isCancelledExplicitly = false

        val startFraction = morphFraction
        val baseDuration = if (expanded) EXPAND_DURATION_MS else COLLAPSE_DURATION_MS
        val remainingRatio = abs(target - startFraction).coerceIn(0.20f, 1f)
        val duration = (baseDuration * remainingRatio).roundToInt().toLong()

        animEndFraction = target
        animTargetExpanded = expanded
        swipeBar.isMorphing = true
        setBlurAutoUpdateGuarded(false)
        onStateChanged?.invoke(expanded, false)

        morphAnimator.setFloatValues(startFraction, target)
        morphAnimator.duration = duration
        morphAnimator.start()
    }

    private fun prepareVisibleForExpand() {
        if (!isEditing) {
            if (UNIFIED_CAPSULE_BAR) {
                val showSeparateSidePills = preserveSidePillsForHiddenOmnibox && !isTwoRowBottom
                val sidePillVis = if (showSeparateSidePills) View.VISIBLE else View.GONE
                if (tabsPill.visibility != sidePillVis) tabsPill.visibility = sidePillVis
                if (menuPill.visibility != sidePillVis) menuPill.visibility = sidePillVis
                val desiredNavVis = if (isTwoRowBottom) View.VISIBLE else View.GONE
                if (expandedNavRow != null && expandedNavRow.visibility != desiredNavVis) {
                    expandedNavRow.visibility = desiredNavVis
                }
                if (unifiedLeftCluster?.visibility != View.VISIBLE) unifiedLeftCluster?.visibility = View.VISIBLE
                if (unifiedDomainGroup?.visibility != View.VISIBLE) unifiedDomainGroup?.visibility = View.VISIBLE
                if (unifiedRightCluster?.visibility != View.VISIBLE) unifiedRightCluster?.visibility = View.VISIBLE
            } else if (isTwoRowBottom) {
                tabsPill.visibility = View.GONE
                menuPill.visibility = View.GONE
                expandedNavRow?.visibility = View.VISIBLE
            } else {
                tabsPill.visibility = View.VISIBLE
                menuPill.visibility = View.VISIBLE
                expandedNavRow?.visibility = View.GONE
            }
        }
        onPrepareExpandActions?.invoke()
    }

    fun setSecurityIconTargets(shieldVisible: Boolean, lockVisible: Boolean) {
        wantsShieldVisible = shieldVisible
        wantsLockVisible = lockVisible
        if (!isEditing) {
            val hideSecurityIcons = (1f - morphFraction) >= 0.85f
            if (UNIFIED_CAPSULE_BAR) {
                val desiredShield = if (!hideSecurityIcons && shieldVisible) View.VISIBLE else View.GONE
                val desiredLock = if (!hideSecurityIcons && lockVisible) View.VISIBLE else View.GONE
                if (unifiedShieldIcon != null && unifiedShieldIcon.visibility != desiredShield) {
                    unifiedShieldIcon.visibility = desiredShield
                }
                if (unifiedLockIcon != null && unifiedLockIcon.visibility != desiredLock) {
                    unifiedLockIcon.visibility = desiredLock
                }
            } else {
                val desiredLeft = if (!hideSecurityIcons && shieldVisible) View.VISIBLE else View.GONE
                if (leftIconsGroup.visibility != desiredLeft) {
                    leftIconsGroup.visibility = desiredLeft
                }
            }
        }
    }

    fun refreshLayoutIfSettled() {
        if (!isAnimating) {
            applyFraction(morphFraction, allowTextMaxWidthUpdate = true)
            updateTouchDelegate(isSettledMinimized = isMinimized)
        }
    }

    fun cancelAnimator() {
        if (morphAnimator.isRunning) {
            isCancelledForRetarget = false
            morphAnimator.cancel()
        }
        swipeBar.isMorphing = false
    }

    private fun setBlurAutoUpdateGuarded(enabled: Boolean) {
        pillContainer.setBlurAutoUpdate(enabled)
        flushSurface.setBlurAutoUpdate(enabled)
        expandedNavRow?.setBlurAutoUpdate(enabled)
    }

    private fun computeMaxPillWidth(): Int {
        val laidOutW = pillContainer.width
        if (laidOutW > 0) return laidOutW
        val chromeW = chromeRow.width
        val baseSlotWidth = when {
            chromeW > 0 && (UNIFIED_CAPSULE_BAR || isTwoRowBottom) && !isEditing ->
                (chromeW - chromeSidePadPx * 2)
            chromeW > 0 && !isTwoRowBottom && !isEditing ->
                (chromeW - chromeSidePadPx * 2 - maxHeightPx * 2)
            else -> omniboxSlot.width
        }
        if (baseSlotWidth <= 0) return (240f * density).roundToInt()
        val expandedMargin = if (isDockStyle || isEditing) 0 else dockFloatingMarginPx
        return (baseSlotWidth - expandedMargin * 2).coerceAtLeast((120f * density).roundToInt())
    }

    private fun computeMinPillWidth(maxWidth: Int, leftVisible: Boolean, leftWidthPx: Int): Int {
        val activeDisplay = if (UNIFIED_CAPSULE_BAR) (unifiedDomainDisplay ?: domainDisplay) else domainDisplay
        val text = activeDisplay.text?.toString().orEmpty()
        val textW = if (text.isBlank()) 0f else activeDisplay.paint.measureText(text)
        // Minimized capsule hides lock & shield icons and shows only the centered domain.
        val leftReserve = 14f * density
        val endPadPx = 14f * density
        val floorPx = (108f * density).roundToInt()
        val chromeW = chromeRow.width
        val maxScreenAllowance = if (chromeW > 0) {
            (chromeW - (32f * density).roundToInt()).coerceAtLeast(floorPx).coerceAtMost(maxWidth)
        } else {
            maxWidth.coerceAtLeast(floorPx)
        }
        return (leftReserve + textW + endPadPx).roundToInt().coerceIn(floorPx, maxScreenAllowance)
    }

    private fun applyFraction(f: Float, allowTextMaxWidthUpdate: Boolean) {
        morphFraction = f.coerceIn(0f, 1f)
        val settledExpanded = morphFraction >= 0.999f && targetExpanded && !isAnimating
        val settledMinimized = morphFraction <= 0.001f && !targetExpanded && !isAnimating

        if (isEditing) {
            chromeRow.translationY = 0f
            innerClipContainer.translationY = 0f
            pillContainer.clearMorphDrawBounds()
            flushSurface.clearMorphDrawBounds()
            expandedNavRow?.let { navRow ->
                navRow.translationY = 0f
                navRow.clearMorphDrawBounds()
                if (navRow.visibility != View.GONE) navRow.visibility = View.GONE
            }
            return
        }

        val leftVisible = leftIconsGroup.visibility == View.VISIBLE
        val leftW = if (leftVisible) {
            leftIconsGroup.width.takeIf { it > 0 } ?: (54f * density).roundToInt()
        } else {
            (12f * density).roundToInt()
        }
        val rightW = rightIconsGroup.width.takeIf { it > 0 } ?: (66f * density).roundToInt()

        val pillWInt = computeMaxPillWidth()
        val pillW = pillWInt.toFloat()
        val pillH = pillContainer.height.takeIf { it > 0 }?.toFloat() ?: maxHeightPx.toFloat()
        val minW = computeMinPillWidth(pillWInt, leftVisible, leftW).toFloat().coerceAtMost(pillW)
        val curW = lerpFloat(minW, pillW, morphFraction)
        val curH = lerpFloat(minHeightPx.toFloat().coerceAtMost(pillH), pillH, morphFraction)
        val capsuleRadiusPx = minOf(curW, curH) * 0.5f

        val drawLeft = (pillW - curW) * 0.5f
        val drawRight = drawLeft + curW
        val drawTop = pillH - curH
        val drawBottom = pillH

        // Keep bottom edge pixel-locked at the stationary baseline without mutating LayoutParams.
        val rowDropPx = when {
            isTopPlacement && isDockStyle -> -dockInnerVerticalPadPx.toFloat()
            isTwoRowBottom -> (maxHeightPx + navRowGapPx + dockInnerVerticalPadPx).toFloat()
            isDockStyle -> dockInnerVerticalPadPx.toFloat()
            else -> 0f
        }
        chromeRow.translationY = rowDropPx * (1f - morphFraction)
        innerClipContainer.translationY = if (isTopPlacement && isDockStyle) {
            -(pillH - curH) * 0.5f
        } else {
            (pillH - curH) * 0.5f
        }
        pillContainer.pivotY = if (isTopPlacement && isDockStyle) 0f else pillH

        val touchExpandTop = if (settledMinimized) verticalTouchExpandPx.toFloat() else 0f
        if (settledExpanded || isDockStyle) {
            pillContainer.clearMorphDrawBounds()
        } else if (pillContainer.width > 0 && pillContainer.height > 0) {
            pillContainer.setMorphDrawBounds(
                left = drawLeft,
                top = drawTop,
                right = drawRight,
                bottom = drawBottom,
                cornerRadiusPx = capsuleRadiusPx,
                touchExpandTopPx = touchExpandTop
            )
        }

        if (isDockStyle && !settledExpanded) {
            val flushW = flushSurface.width.toFloat()
            val flushH = flushSurface.height.toFloat()
            if (flushW > 0f && flushH > 0f) {
                flushSurface.pivotY = if (isTopPlacement) 0f else flushH
                val minFlushW = minW.coerceAtMost(flushW)
                val flushCurW = lerpFloat(minFlushW, flushW, morphFraction)
                val flushCurH = lerpFloat(minHeightPx.toFloat().coerceAtMost(flushH), flushH, morphFraction)
                val flushLeft = (flushW - flushCurW) * 0.5f
                val flushRight = flushLeft + flushCurW
                val flushTop: Float
                val flushBottom: Float
                if (isTopPlacement) {
                    flushTop = lerpFloat(dockTopInsetPx.toFloat(), 0f, morphFraction)
                    flushBottom = (flushTop + flushCurH).coerceAtMost(flushH)
                } else {
                    flushBottom = lerpFloat((flushH - dockBottomInsetPx).coerceAtLeast(flushCurH), flushH, morphFraction)
                    flushTop = (flushBottom - flushCurH).coerceAtLeast(0f)
                }
                val flushCorner = lerpFloat(minOf(flushCurW, flushCurH) * 0.5f, 18f * density, morphFraction)
                flushSurface.setMorphDrawBounds(
                    left = flushLeft,
                    top = flushTop,
                    right = flushRight,
                    bottom = flushBottom,
                    cornerRadiusPx = flushCorner,
                    touchExpandTopPx = touchExpandTop
                )
            }
        } else {
            flushSurface.clearMorphDrawBounds()
        }

        if (UNIFIED_CAPSULE_BAR) {
            val showSeparateSidePills = preserveSidePillsForHiddenOmnibox && !isTwoRowBottom
            val sidePillVis = if (showSeparateSidePills) View.VISIBLE else View.GONE
            if (tabsPill.visibility != sidePillVis) tabsPill.visibility = sidePillVis
            if (menuPill.visibility != sidePillVis) menuPill.visibility = sidePillVis

            // Minimal State Rule (minimalProgress >= 0.85f): remove Lock & EVO badge
            // so the solitary pill displays only the centered domain across its full width.
            val minimalProgress = 1f - morphFraction
            val hideSecurityIcons = minimalProgress >= 0.85f
            val desiredShieldVis = if (!hideSecurityIcons && wantsShieldVisible) View.VISIBLE else View.GONE
            val desiredLockVis = if (!hideSecurityIcons && wantsLockVisible) View.VISIBLE else View.GONE

            val rawLeftW = unifiedLeftCluster?.width?.takeIf { it > 0 }?.toFloat() ?: 0f
            val rawRightW = unifiedRightCluster?.width?.takeIf { it > 0 }?.toFloat() ?: 0f
            if (!hideSecurityIcons) {
                if (rawLeftW > 0f) lastExpandedLeftClusterW = rawLeftW
                if (rawRightW > 0f) lastExpandedRightClusterW = rawRightW
            }
            val leftClusterW = lastExpandedLeftClusterW.takeIf { it > 0f }
                ?: rawLeftW.takeIf { it > 0f }
                ?: (100f * density)
            val rightClusterW = lastExpandedRightClusterW.takeIf { it > 0f }
                ?: rawRightW.takeIf { it > 0f }
                ?: (128f * density)
            val shrinkRight = pillW - drawRight
            unifiedLeftCluster?.translationX = drawLeft - leftClusterW * (1f - morphFraction)
            unifiedRightCluster?.translationX = -shrinkRight + rightClusterW * (1f - morphFraction)

            val clusterVis = if (settledMinimized) View.INVISIBLE else View.VISIBLE
            if (unifiedLeftCluster != null && unifiedLeftCluster.visibility != clusterVis) {
                unifiedLeftCluster.visibility = clusterVis
            }
            if (unifiedRightCluster != null && unifiedRightCluster.visibility != clusterVis) {
                unifiedRightCluster.visibility = clusterVis
            }

            if (unifiedShieldIcon != null && unifiedShieldIcon.visibility != desiredShieldVis) {
                unifiedShieldIcon.visibility = desiredShieldVis
            }
            if (unifiedLockIcon != null && unifiedLockIcon.visibility != desiredLockVis) {
                unifiedLockIcon.visibility = desiredLockVis
            }

            val domainScale = 0.94f + 0.06f * morphFraction
            unifiedDomainGroup?.translationX = (leftClusterW - rightClusterW) * 0.5f * morphFraction
            unifiedDomainGroup?.scaleX = domainScale
            unifiedDomainGroup?.scaleY = domainScale
            unifiedDomainDisplay?.let { display ->
                if (display.gravity != android.view.Gravity.CENTER) {
                    display.gravity = android.view.Gravity.CENTER
                }
            }

            val buttonsInteractive = settledExpanded
            for (v in unifiedInteractiveViews) {
                if (v.isEnabled != buttonsInteractive) v.isEnabled = buttonsInteractive
                if (v.isClickable != buttonsInteractive) v.isClickable = buttonsInteractive
            }

            if (allowTextMaxWidthUpdate && !isAnimating) {
                val expandedMaxTextW = (pillWInt - leftClusterW.roundToInt() - rightClusterW.roundToInt() - (12f * density).roundToInt())
                    .coerceAtLeast((52f * density).roundToInt())
                val minimalMaxTextW = (pillWInt - (16f * density).roundToInt())
                    .coerceAtLeast((52f * density).roundToInt())
                val desiredUnifiedMaxW = if (morphFraction >= 0.5f) expandedMaxTextW else minimalMaxTextW
                unifiedDomainDisplay?.let { display ->
                    if (display.maxWidth != desiredUnifiedMaxW) {
                        display.maxWidth = desiredUnifiedMaxW
                    }
                }
            }
        } else {
            val minimalProgress = 1f - morphFraction
            val hideSecurityIcons = minimalProgress >= 0.85f
            val desiredLeftVis = if (!hideSecurityIcons && wantsShieldVisible) View.VISIBLE else View.GONE
            if (leftIconsGroup.visibility != desiredLeftVis) {
                leftIconsGroup.visibility = desiredLeftVis
            }

            val iconScale = 0.94f + 0.06f * morphFraction
            leftIconsGroup.translationX = 0f
            leftIconsGroup.scaleX = iconScale
            leftIconsGroup.scaleY = iconScale

            if (settledMinimized) {
                rightIconsGroup.translationX = 0f
                rightIconsGroup.scaleX = 1f
                rightIconsGroup.scaleY = 1f
                if (rightIconsGroup.visibility != View.INVISIBLE) rightIconsGroup.visibility = View.INVISIBLE
            } else {
                val extraSlide = 8f * density
                val rightScale = 0.70f + 0.30f * morphFraction
                rightIconsGroup.translationX = +(rightW + extraSlide) * (1f - morphFraction)
                rightIconsGroup.scaleX = rightScale
                rightIconsGroup.scaleY = rightScale
            }

            val scale = 0.94f + 0.06f * morphFraction
            domainDisplay.scaleX = scale
            domainDisplay.scaleY = scale
            domainDisplay.translationX = 0f

            if (allowTextMaxWidthUpdate && !isAnimating) {
                val expandedMaxTextW = (pillWInt - maxOf(leftW, rightW) * 2 - (20f * density).roundToInt())
                    .coerceAtLeast((64f * density).roundToInt())
                val minimalMaxTextW = (pillWInt - (16f * density).roundToInt())
                    .coerceAtLeast((56f * density).roundToInt())
                val desiredMaxTextW = if (morphFraction >= 0.5f) expandedMaxTextW else minimalMaxTextW
                if (domainDisplay.maxWidth != desiredMaxTextW) {
                    domainDisplay.maxWidth = desiredMaxTextW
                }
            }
        }

        expandedNavRow?.let { navRow ->
            if (isTwoRowBottom) {
                if (settledMinimized) {
                    if (navRow.visibility != View.INVISIBLE) navRow.visibility = View.INVISIBLE
                    navRow.translationY = 0f
                    navRow.clearMorphDrawBounds()
                } else {
                    if (navRow.visibility != View.VISIBLE) navRow.visibility = View.VISIBLE
                    navRow.translationY = (maxHeightPx + navRowGapPx + dockInnerVerticalPadPx) * (1f - morphFraction)
                    val navW = navRow.width.toFloat()
                    val navH = navRow.height.toFloat().takeIf { it > 0f } ?: maxHeightPx.toFloat()
                    if (settledExpanded || isDockStyle || navW <= 0f) {
                        navRow.clearMorphDrawBounds()
                    } else {
                        val clipH = (navH * morphFraction).coerceAtLeast(0f)
                        navRow.setMorphDrawBounds(0f, 0f, navW, clipH, minOf(navW, clipH) * 0.5f)
                    }
                }
            } else {
                navRow.translationY = 0f
                navRow.clearMorphDrawBounds()
            }
        }
    }

    private fun updateTouchDelegate(isSettledMinimized: Boolean) {
        if (preserveSidePillsForHiddenOmnibox) {
            omniboxSlot.touchDelegate = null
            swipeBar.touchDelegate = null
            return
        }
        if (!isSettledMinimized) {
            omniboxSlot.touchDelegate = null
            if (!UNIFIED_CAPSULE_BAR || isAnimating || isEditing || unifiedTouchButtons.isEmpty()) {
                swipeBar.touchDelegate = null
                return
            }
            swipeBar.post {
                if (isMinimized || isAnimating || isEditing || !swipeBar.isAttachedToWindow) {
                    swipeBar.touchDelegate = null
                    return@post
                }
                val minTouchPx = (44f * density).roundToInt()
                val delegates = ArrayList<TouchDelegate>(unifiedTouchButtons.size)
                val parentLoc = IntArray(2)
                val childLoc = IntArray(2)
                swipeBar.getLocationInWindow(parentLoc)
                for (btn in unifiedTouchButtons) {
                    if (btn.visibility != View.VISIBLE || btn.width <= 0 || btn.height <= 0) continue
                    btn.getLocationInWindow(childLoc)
                    val left = childLoc[0] - parentLoc[0]
                    val top = childLoc[1] - parentLoc[1]
                    val r = Rect(left, top, left + btn.width, top + btn.height)
                    if (r.width() < minTouchPx) {
                        val extraX = (minTouchPx - r.width() + 1) / 2
                        r.left -= extraX
                        r.right += extraX
                    }
                    if (r.height() < minTouchPx) {
                        val extraY = (minTouchPx - r.height() + 1) / 2
                        r.top -= extraY
                        r.bottom += extraY
                    }
                    delegates.add(TouchDelegate(r, btn))
                }
                swipeBar.touchDelegate = if (delegates.isNotEmpty()) {
                    MultiTouchDelegate(swipeBar, delegates)
                } else {
                    null
                }
            }
            return
        }
        swipeBar.touchDelegate = null
        omniboxSlot.post {
            if (!isMinimized || isAnimating || !omniboxSlot.isAttachedToWindow) {
                omniboxSlot.touchDelegate = null
                return@post
            }
            val hasMorphRect = pillContainer.copyMorphHitRect(hitRect)
            if (hasMorphRect) {
                hitRect.offset(
                    pillContainer.left + pillContainer.translationX.roundToInt(),
                    pillContainer.top + pillContainer.translationY.roundToInt()
                )
            } else {
                pillContainer.getHitRect(hitRect)
            }
            if (hitRect.isEmpty) {
                omniboxSlot.touchDelegate = null
                return@post
            }
            val expandV = verticalTouchExpandPx
            hitRect.top -= expandV
            hitRect.bottom += expandV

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

    private fun lerpFloat(start: Float, end: Float, fraction: Float): Float {
        return start + (end - start) * fraction
    }

    private class MultiTouchDelegate(
        owner: View,
        private val delegates: List<TouchDelegate>
    ) : TouchDelegate(Rect(), owner) {
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val x = event.x
            val y = event.y
            var handled = false
            for (d in delegates) {
                event.setLocation(x, y)
                if (d.onTouchEvent(event)) {
                    handled = true
                    break
                }
            }
            event.setLocation(x, y)
            return handled
        }
    }
}
