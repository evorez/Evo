package com.evo.evorez.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.updatePadding
import kotlin.math.roundToInt

/**
 * Single iOS-style morph controller driving the minimal <-> maximal transition for both
 * top and bottom address bar placements with zero alpha fading.
 *
 * Settled minimized state renders ONLY the solitary centered capsule [ Shield/Lock + Domain ]:
 * outer side pills (Tabs, Menu), expanded nav row, and inner action icons (Share, Reload)
 * are hidden as View.GONE so they consume zero layout space and receive zero touches.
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
        const val MINIMAL_HEIGHT_DP = 34f
        const val MAXIMIZED_HEIGHT_SCALE = 1.265f
        const val MAXIMIZED_HEIGHT_DP = MINIMAL_HEIGHT_DP * MAXIMIZED_HEIGHT_SCALE

        fun minimalHeightPx(density: Float): Int = (MINIMAL_HEIGHT_DP * density).roundToInt()

        fun maximizedHeightPx(density: Float): Int = (minimalHeightPx(density) * MAXIMIZED_HEIGHT_SCALE).roundToInt()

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
        get() = animator?.isRunning == true

    private var animator: ValueAnimator? = null
    private var targetExpanded: Boolean = true
    private var isDockStyle: Boolean = false
    private var isTopPlacement: Boolean = false
    private var isTwoRowBottom: Boolean = false
    private var isEditing: Boolean = false
    private var navRowGapPx: Int = 0
    private var chromeSidePadPx: Int = 0
    private var dockInnerVerticalPadPx: Int = 0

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
        get() = (20f * density).roundToInt()

    private val hitRect = Rect()
    private val slotScreenLoc = IntArray(2)

    init {
        chromeRow.clipChildren = true
        chromeRow.clipToPadding = false
        pillContainer.clipChildren = true
        pillContainer.clipToPadding = false
        innerClipContainer.clipChildren = true
        innerClipContainer.clipToPadding = false
        omniboxSlot.clipChildren = false
        omniboxSlot.clipToPadding = false
        // Keep the expanding/collapsing center pill above sliding side buttons.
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
        dockInnerVerticalPadPx: Int = this.dockInnerVerticalPadPx
    ) {
        this.isDockStyle = dockStyle
        this.isTopPlacement = topPlacement
        this.isTwoRowBottom = twoRowBottom
        this.isEditing = editing
        this.navRowGapPx = navRowGapPx
        this.chromeSidePadPx = chromeSidePadPx
        this.dockInnerVerticalPadPx = dockInnerVerticalPadPx
        if (!isAnimating) {
            applyFraction(morphFraction, forceUpdateLayout = true)
            updateTouchDelegate(isSettledMinimized = !targetExpanded)
        }
    }

    fun setExpanded(expanded: Boolean, animated: Boolean) {
        targetExpanded = expanded
        val target = if (expanded) 1f else 0f

        if (!animated || (omniboxSlot.width <= 0 && chromeRow.width <= 0)) {
            cancelAnimator()
            swipeBar.isMorphing = false
            setBlurAutoUpdateGuarded(true)
            if (expanded) {
                prepareVisibleForExpand()
            }
            applyFraction(target, forceUpdateLayout = true)
            updateTouchDelegate(isSettledMinimized = !expanded)
            onStateChanged?.invoke(expanded, true)
            return
        }

        if (!isAnimating && kotlin.math.abs(morphFraction - target) < 0.005f) {
            if (expanded) {
                prepareVisibleForExpand()
            }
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

        if (expanded) {
            prepareVisibleForExpand()
            applyFraction(morphFraction, forceUpdateLayout = true)
        }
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
                        applyFraction(target, forceUpdateLayout = false)
                        updateTouchDelegate(isSettledMinimized = !expanded)
                        onStateChanged?.invoke(expanded, true)
                    }
                }
            })
            start()
        }
    }

    private fun prepareVisibleForExpand() {
        if (!isEditing) {
            if (UNIFIED_CAPSULE_BAR) {
                tabsPill.visibility = View.GONE
                menuPill.visibility = View.GONE
                expandedNavRow?.visibility = if (isTwoRowBottom) View.VISIBLE else View.GONE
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
        val chromeW = chromeRow.width
        val baseSlotWidth = when {
            chromeW > 0 && (UNIFIED_CAPSULE_BAR || isTwoRowBottom) && !isEditing ->
                (chromeW - chromeSidePadPx * 2)
            chromeW > 0 && !isTwoRowBottom && !isEditing ->
                (chromeW - chromeSidePadPx * 2 - maxHeightPx * 2)
            else -> omniboxSlot.width
        }
        if (baseSlotWidth <= 0) return ViewGroup.LayoutParams.MATCH_PARENT
        val expandedMargin = if (isDockStyle || isEditing) 0 else dockFloatingMarginPx
        return (baseSlotWidth - expandedMargin * 2).coerceAtLeast((120f * density).roundToInt())
    }

    private fun computeMinPillWidth(maxWidth: Int, leftVisible: Boolean, leftWidthPx: Int): Int {
        val activeDisplay = if (UNIFIED_CAPSULE_BAR) (unifiedDomainDisplay ?: domainDisplay) else domainDisplay
        val text = activeDisplay.text?.toString().orEmpty()
        val textW = if (text.isBlank()) 0f else activeDisplay.paint.measureText(text)
        val leftReserve = if (UNIFIED_CAPSULE_BAR) {
            val shieldW = if (unifiedShieldIcon?.visibility == View.VISIBLE) (28f * density) else 0f
            val lockW = if (unifiedLockIcon?.visibility == View.VISIBLE) (19.5f * density) else 0f
            (shieldW + lockW + 14f * density).coerceAtLeast(14f * density)
        } else if (leftVisible) {
            leftWidthPx.toFloat()
        } else {
            (14f * density)
        }
        val endPadPx = if (UNIFIED_CAPSULE_BAR) (14f * density) else (16f * density)
        val floorPx = (108f * density).roundToInt()
        val chromeW = chromeRow.width
        val maxScreenAllowance = if (chromeW > 0) {
            (chromeW - (32f * density).roundToInt()).coerceAtLeast(floorPx)
        } else if (maxWidth > 0) {
            maxWidth
        } else {
            (260f * density).roundToInt()
        }
        return (leftReserve + textW + endPadPx).roundToInt().coerceIn(floorPx, maxScreenAllowance)
    }

    private fun applyFraction(f: Float, forceUpdateLayout: Boolean) {
        morphFraction = f.coerceIn(0f, 1f)
        val settledExpanded = morphFraction >= 0.999f && targetExpanded && !isAnimating
        val settledMinimized = morphFraction <= 0.001f && !targetExpanded && !isAnimating

        val targetHeight = lerpInt(minHeightPx, maxHeightPx, morphFraction)

        // DOCK / Flush style: animate start/end margins 8dp -> 0dp in the same ValueAnimator.
        // FLOATING style: 8dp when not editing, 0dp when editing.
        val targetMarginH = when {
            settledMinimized -> 0
            isEditing -> lerpInt(dockFloatingMarginPx, 0, morphFraction)
            isDockStyle -> lerpInt(dockFloatingMarginPx, 0, morphFraction)
            else -> lerpInt(0, dockFloatingMarginPx, morphFraction)
        }

        val leftVisible = leftIconsGroup.visibility == View.VISIBLE
        val leftW = if (leftVisible) {
            leftIconsGroup.width.takeIf { it > 0 } ?: (54f * density).roundToInt()
        } else {
            (12f * density).roundToInt()
        }
        val rightW = rightIconsGroup.width.takeIf { it > 0 } ?: (66f * density).roundToInt()

        val maxW = computeMaxPillWidth()
        val minW = computeMinPillWidth(maxW, leftVisible, leftW)
        val currentPillWidth: Int

        val pillLp = pillContainer.layoutParams as? FrameLayout.LayoutParams
        if (pillLp != null) {
            var changed = forceUpdateLayout
            if (chromeRow.width > 0 || omniboxSlot.width > 0) {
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

        // Sync outer chrome/dock paddings & slot height cleanly so zero extra margins remain when minimized.
        if (!isEditing) {
            val sidePad = lerpInt(0, chromeSidePadPx, morphFraction)
            if (chromeRow.paddingLeft != sidePad || chromeRow.paddingRight != sidePad) {
                chromeRow.updatePadding(left = sidePad, right = sidePad)
            }
            val slotLp = omniboxSlot.layoutParams
            if (slotLp != null && slotLp.height != targetHeight) {
                slotLp.height = targetHeight
                omniboxSlot.layoutParams = slotLp
            }
            if (isDockStyle) {
                val dockVPad = lerpInt(0, dockInnerVerticalPadPx, morphFraction)
                if (swipeBar.paddingTop != dockVPad || swipeBar.paddingBottom != dockVPad) {
                    swipeBar.updatePadding(top = dockVPad, bottom = dockVPad)
                }
                val flushParent = flushSurface.parent as? View
                val fullDockW = if (flushParent != null && flushParent.width > 0) {
                    (flushParent.width - flushParent.paddingLeft - flushParent.paddingRight).coerceAtLeast(minW)
                } else {
                    0
                }
                val flushLp = flushSurface.layoutParams as? FrameLayout.LayoutParams
                if (flushLp != null) {
                    var flushChanged = false
                    val desiredFlushGravity = if (isTopPlacement) {
                        Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    } else {
                        Gravity.CENTER_HORIZONTAL
                    }
                    if (flushLp.gravity != desiredFlushGravity) {
                        flushLp.gravity = desiredFlushGravity
                        flushChanged = true
                    }
                    val desiredFlushW = when {
                        settledExpanded -> ViewGroup.LayoutParams.MATCH_PARENT
                        fullDockW > 0 -> lerpInt(currentPillWidth, fullDockW, morphFraction)
                        else -> ViewGroup.LayoutParams.WRAP_CONTENT
                    }
                    if (flushLp.width != desiredFlushW) {
                        flushLp.width = desiredFlushW
                        flushChanged = true
                    }
                    if (flushChanged) {
                        flushSurface.layoutParams = flushLp
                        flushSurface.requestLayout()
                    }
                    val flushVisualW = if (desiredFlushW > 0) desiredFlushW else currentPillWidth
                    val flushVisualH = targetHeight + dockVPad * 2 + (if (isTwoRowBottom) lerpInt(0, maxHeightPx + navRowGapPx, morphFraction) else 0)
                    val dockCorner = if (settledExpanded && isTwoRowBottom) {
                        28f
                    } else {
                        minOf(flushVisualW, flushVisualH) * 0.5f / density
                    }
                    flushSurface.setCapsuleCornerRadiiDp(dockCorner)
                }
            } else {
                val flushLp = flushSurface.layoutParams as? FrameLayout.LayoutParams
                if (flushLp != null) {
                    var flushChanged = false
                    val desiredFlushGravity = if (isTopPlacement) {
                        Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    } else {
                        Gravity.CENTER_HORIZONTAL
                    }
                    if (flushLp.gravity != desiredFlushGravity) {
                        flushLp.gravity = desiredFlushGravity
                        flushChanged = true
                    }
                    if (flushLp.width != ViewGroup.LayoutParams.MATCH_PARENT) {
                        flushLp.width = ViewGroup.LayoutParams.MATCH_PARENT
                        flushChanged = true
                    }
                    if (flushChanged) {
                        flushSurface.layoutParams = flushLp
                        flushSurface.requestLayout()
                    }
                }
            }
        }

        // Recompute capsule corner radius every frame: radius = min(currentWidth, currentHeight) / 2f.
        val capsuleRadiusPx = minOf(currentPillWidth, targetHeight) * 0.5f
        val cornerDp = capsuleRadiusPx / density
        pillContainer.setCapsuleCornerRadiiDp(cornerDp)
        (pillContainer.background as? GradientDrawable)?.let { bg ->
            bg.cornerRadius = capsuleRadiusPx
        }

        // Outer side buttons (Tabs, Menu): hidden under UNIFIED_CAPSULE_BAR, otherwise slide inwards.
        if (UNIFIED_CAPSULE_BAR) {
            if (tabsPill.visibility != View.GONE) tabsPill.visibility = View.GONE
            if (menuPill.visibility != View.GONE) menuPill.visibility = View.GONE
        } else if (!isTwoRowBottom && !isEditing) {
            if (settledMinimized) {
                tabsPill.translationX = 0f
                tabsPill.scaleX = 1f
                tabsPill.scaleY = 1f
                menuPill.translationX = 0f
                menuPill.scaleX = 1f
                menuPill.scaleY = 1f
                if (tabsPill.visibility != View.GONE) tabsPill.visibility = View.GONE
                if (menuPill.visibility != View.GONE) menuPill.visibility = View.GONE
            } else {
                if (tabsPill.visibility != View.VISIBLE) tabsPill.visibility = View.VISIBLE
                if (menuPill.visibility != View.VISIBLE) menuPill.visibility = View.VISIBLE
                val chromeW = chromeRow.width.takeIf { it > 0 }
                    ?: omniboxSlot.resources.displayMetrics.widthPixels
                val sideW = targetHeight
                val tabsLp = tabsPill.layoutParams
                if (tabsLp != null && (tabsLp.width != targetHeight || tabsLp.height != targetHeight)) {
                    tabsLp.width = targetHeight
                    tabsLp.height = targetHeight
                    tabsPill.layoutParams = tabsLp
                }
                val menuLp = menuPill.layoutParams
                if (menuLp != null && (menuLp.width != targetHeight || menuLp.height != targetHeight)) {
                    menuLp.width = targetHeight
                    menuLp.height = targetHeight
                    menuPill.layoutParams = menuLp
                }
                val maxSlideX = ((chromeW * 0.5f) - sideW * 0.65f).coerceAtLeast(sideW * 1.1f)
                val sideScale = 0.60f + 0.40f * morphFraction
                tabsPill.translationX = maxSlideX * (1f - morphFraction)
                tabsPill.scaleX = sideScale
                tabsPill.scaleY = sideScale
                menuPill.translationX = -maxSlideX * (1f - morphFraction)
                menuPill.scaleX = sideScale
                menuPill.scaleY = sideScale
            }
        }

        if (UNIFIED_CAPSULE_BAR && !isEditing) {
            val leftClusterW = unifiedLeftCluster?.width?.takeIf { it > 0 } ?: (83f * density).roundToInt()
            val rightClusterW = unifiedRightCluster?.width?.takeIf { it > 0 } ?: (83f * density).roundToInt()
            val extraClipMargin = 12f * density
            unifiedLeftCluster?.translationX = -(leftClusterW + extraClipMargin) * (1f - morphFraction)
            unifiedRightCluster?.translationX = +(rightClusterW + extraClipMargin) * (1f - morphFraction)

            val domainScale = 0.94f + 0.06f * morphFraction
            unifiedDomainGroup?.translationX = 0f
            unifiedDomainGroup?.scaleX = domainScale
            unifiedDomainGroup?.scaleY = domainScale

            val buttonsInteractive = settledExpanded
            for (v in unifiedInteractiveViews) {
                if (v.isEnabled != buttonsInteractive) v.isEnabled = buttonsInteractive
                if (v.isClickable != buttonsInteractive) v.isClickable = buttonsInteractive
            }

            val shieldReserve = if (unifiedShieldIcon?.visibility == View.VISIBLE) (28f * density).roundToInt() else 0
            val lockReserve = if (unifiedLockIcon?.visibility == View.VISIBLE) (19.5f * density).roundToInt() else 0
            val innerIconsReserve = shieldReserve + lockReserve + (14f * density).roundToInt()
            val expandedMaxTextW = (currentPillWidth - leftClusterW - rightClusterW - innerIconsReserve - (8f * density).roundToInt())
                .coerceAtLeast((56f * density).roundToInt())
            val minimalMaxTextW = (currentPillWidth - innerIconsReserve - (8f * density).roundToInt())
                .coerceAtLeast((52f * density).roundToInt())
            val desiredUnifiedMaxW = lerpInt(minimalMaxTextW, expandedMaxTextW, morphFraction)
            unifiedDomainDisplay?.let { display ->
                if (display.maxWidth != desiredUnifiedMaxW) {
                    display.maxWidth = desiredUnifiedMaxW
                }
            }
        } else {
            // Left icons [Shield + Lock]: remain inside the solitary minimal pill (never slide off-screen).
            val iconScale = 0.94f + 0.06f * morphFraction
            leftIconsGroup.translationX = 0f
            leftIconsGroup.scaleX = iconScale
            leftIconsGroup.scaleY = iconScale

            // Inner actions (Share, Reload): slide + scale out and go View.GONE when settled minimized.
            if (!isEditing) {
                if (settledMinimized) {
                    rightIconsGroup.translationX = 0f
                    rightIconsGroup.scaleX = 1f
                    rightIconsGroup.scaleY = 1f
                    if (shareAction.visibility != View.GONE) shareAction.visibility = View.GONE
                    if (reloadAction.visibility != View.GONE) reloadAction.visibility = View.GONE
                    if (rightIconsGroup.visibility != View.GONE) rightIconsGroup.visibility = View.GONE
                } else {
                    val extraSlide = 8f * density
                    val rightScale = 0.70f + 0.30f * morphFraction
                    rightIconsGroup.translationX = +(rightW + extraSlide) * (1f - morphFraction)
                    rightIconsGroup.scaleX = rightScale
                    rightIconsGroup.scaleY = rightScale
                }
            } else {
                rightIconsGroup.translationX = 0f
                rightIconsGroup.scaleX = 1f
                rightIconsGroup.scaleY = 1f
            }

            // Domain text: centered in expanded pill, smoothly offsets past [Shield + Lock] in minimal pill.
            val scale = 0.94f + 0.06f * morphFraction
            domainDisplay.scaleX = scale
            domainDisplay.scaleY = scale
            val minimalDomainShiftX = if (leftVisible) {
                ((leftW - 14f * density) * 0.5f) * (1f - morphFraction)
            } else {
                0f
            }
            domainDisplay.translationX = minimalDomainShiftX

            val expandedMaxTextW = (currentPillWidth - maxOf(leftW, rightW) * 2 - (20f * density).roundToInt())
                .coerceAtLeast((64f * density).roundToInt())
            val minimalMaxTextW = (currentPillWidth - (if (leftVisible) leftW else 0) - (16f * density).roundToInt())
                .coerceAtLeast((56f * density).roundToInt())
            val desiredMaxTextW = lerpInt(minimalMaxTextW, expandedMaxTextW, morphFraction)
            if (domainDisplay.maxWidth != desiredMaxTextW) {
                domainDisplay.maxWidth = desiredMaxTextW
            }
        }

        // Two-row BOTTOM layout: collapse/expand nav row height/margin cleanly and GONE when minimized.
        expandedNavRow?.let { navRow ->
            if (isTwoRowBottom && !isEditing) {
                if (settledMinimized) {
                    if (navRow.visibility != View.GONE) navRow.visibility = View.GONE
                    navRow.translationY = 0f
                } else {
                    if (navRow.visibility != View.VISIBLE) navRow.visibility = View.VISIBLE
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
                }
            } else {
                navRow.translationY = 0f
            }
        }
    }

    private fun updateTouchDelegate(isSettledMinimized: Boolean) {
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
            pillContainer.getHitRect(hitRect)
            if (hitRect.isEmpty) {
                omniboxSlot.touchDelegate = null
                return@post
            }
            // Extend vertically by 20dp without altering visual bounds for effortless tap-to-restore.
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
