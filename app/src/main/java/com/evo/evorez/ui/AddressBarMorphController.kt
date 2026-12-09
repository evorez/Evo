package com.evo.evorez.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Single iOS-style morph controller driving the minimal <-> maximal transition for both
 * top and bottom address bar placements with zero alpha fading and zero per-frame layout passes.
 *
 * The outer toolbar envelope stays fixed at the maximized height; per-frame animation mutates
 * only GPU-composited properties (translationX, translationY, scaleX, scaleY) and
 * FrostedBackdropView.setMorphDrawBounds() using pre-measured cached geometry.
 */
class AddressBarMorphController(
    private val swipeBar: LinearLayout,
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
        private const val FULLSCREEN_HEIGHT_DURATION_MS = 160L
        private val MORPH_INTERPOLATOR = PathInterpolator(0.32f, 0.72f, 0f, 1f)
        private const val FRAME_JANK_THRESHOLD_NS = 16_666_667L
        private const val PERF_LOG_TAG = "EvoMorphPerf"

        private fun findActivityWindow(context: Context): Window? {
            var current: Context? = context
            while (current is ContextWrapper) {
                if (current is Activity) return current.window
                current = current.baseContext
            }
            return (current as? Activity)?.window
        }
    }

    private enum class DriverMode {
        MORPH,
        FULLSCREEN_HEIGHT_ONLY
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
    private var driverMode: DriverMode = DriverMode.MORPH
    private var animStartMorphFraction: Float = 1f
    private var animEndFraction: Float = 1f
    private var animTargetExpanded: Boolean = true
    private var isFullscreenMode: Boolean = false
    var customMaxAddressHeightDp: Float = MAXIMIZED_HEIGHT_DP
    var customMinAddressHeightDp: Float = MINIMAL_HEIGHT_DP
    var customAddressCornerRadiusDp: Float = -1f
    var customNavCornerRadiusDp: Float = -1f
    private var fullscreenFactor: Float = 0f
    private var animStartFullscreenFactor: Float = 0f
    private var animEndFullscreenFactor: Float = 0f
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

    // Pre-measured cached geometry read by applyFraction().
    private var cacheValid: Boolean = false
    private var cachedMaxH: Float = 0f
    private var cachedFullscreenMinH: Float = 0f
    private var cachedPillW: Float = 0f
    private var cachedPillH: Float = 0f
    private var cachedMinW: Float = 0f
    private var cachedFlushW: Float = 0f
    private var cachedFlushH: Float = 0f
    private var cachedNavRowW: Float = 0f
    private var cachedNavRowH: Float = 0f
    private var cachedLeftClusterW: Float = 0f
    private var cachedRightClusterW: Float = 0f
    private var cachedLegacyLeftW: Float = 0f
    private var cachedLegacyRightW: Float = 0f
    private var cachedRowDropPx: Float = 0f
    private var cachedDomainText: String = ""

    private val density: Float
        get() = pillContainer.resources.displayMetrics.density

    private val fullscreenMinHeightPx: Int
        get() = (customMinAddressHeightDp * density).roundToInt().coerceAtLeast(1)

    private val maxHeightPx: Int
        get() = (customMaxAddressHeightDp * density).roundToInt().coerceAtLeast(1)

    private val dockFloatingMarginPx: Int
        get() = (6f * density).roundToInt()

    private val edgeSwipeSafeRightPx: Int
        get() = (24f * density).roundToInt()

    private val verticalTouchExpandPx: Int
        get() = (18f * density).roundToInt()

    private val hitRect = Rect()
    private val slotScreenLoc = IntArray(2)

    private val perfLogger: MorphPerfLogger? =
        if ((pillContainer.context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            MorphPerfLogger(pillContainer.context)
        } else {
            null
        }

    private val morphAnimator: ValueAnimator = ValueAnimator().apply {
        interpolator = MORPH_INTERPOLATOR
        addUpdateListener { anim ->
            val t = (anim.animatedValue as Float).coerceIn(0f, 1f)
            if (driverMode == DriverMode.FULLSCREEN_HEIGHT_ONLY) {
                fullscreenFactor = lerpFloat(animStartFullscreenFactor, animEndFullscreenFactor, t)
                applyFraction(morphFraction)
            } else {
                fullscreenFactor = lerpFloat(animStartFullscreenFactor, animEndFullscreenFactor, t)
                val f = lerpFloat(animStartMorphFraction, animEndFraction, t)
                applyFraction(f)
            }
        }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationCancel(animation: Animator) {
                if (!isCancelledForRetarget) {
                    isCancelledExplicitly = true
                    perfLogger?.stopAndLog()
                    disableMorphHardwareLayers()
                    setBlurAutoUpdateGuarded(true)
                }
            }

            override fun onAnimationEnd(animation: Animator) {
                if (isCancelledForRetarget) {
                    isCancelledForRetarget = false
                    return
                }
                perfLogger?.stopAndLog()
                disableMorphHardwareLayers()
                setBlurAutoUpdateGuarded(true)
                pillContainer.invalidate()
                flushSurface.invalidate()
                expandedNavRow?.invalidate()
                if (!isCancelledExplicitly) {
                    fullscreenFactor = animEndFullscreenFactor
                    if (driverMode == DriverMode.FULLSCREEN_HEIGHT_ONLY) {
                        applyFraction(morphFraction)
                        updateTouchDelegate(isSettledMinimized = isMinimized)
                    } else {
                        // Settle visibility (including Lock/Shield GONE on collapse) and
                        // immediately re-apply the end fraction using the SAME cached geometry.
                        applySettledVisibilityAndInteractions(expanded = animTargetExpanded)
                        updateSettledDomainMaxWidth(expanded = animTargetExpanded)
                        applyFraction(animEndFraction)
                        updateTouchDelegate(isSettledMinimized = !animTargetExpanded)
                        onStateChanged?.invoke(animTargetExpanded, true)
                    }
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
        unifiedDomainDisplay?.let { display ->
            if (display.gravity != Gravity.CENTER) {
                display.gravity = Gravity.CENTER
            }
        }
    }

    fun invalidateCache() {
        cacheValid = false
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
        invalidateCache()
        if (!isAnimating) {
            applySettledVisibilityAndInteractions(expanded = targetExpanded)
            prepareMorph(forceMeasureClusters = targetExpanded)
            updateSettledDomainMaxWidth(expanded = targetExpanded)
            applyFraction(morphFraction)
            updateTouchDelegate(isSettledMinimized = !targetExpanded)
        } else {
            prepareMorph(forceMeasureClusters = false)
        }
    }

    fun setFullscreenMode(enabled: Boolean, animated: Boolean = true) {
        val targetFs = if (enabled) 1f else 0f
        if (isFullscreenMode == enabled && abs(fullscreenFactor - targetFs) < 0.005f) {
            return
        }
        isFullscreenMode = enabled
        invalidateCache()

        // If a fullscreen height transition is already running, snap cleanly.
        if (morphAnimator.isRunning && driverMode == DriverMode.FULLSCREEN_HEIGHT_ONLY) {
            isCancelledForRetarget = true
            morphAnimator.cancel()
            isCancelledForRetarget = false
            perfLogger?.stopAndLog()
            fullscreenFactor = targetFs
            animEndFullscreenFactor = targetFs
            disableMorphHardwareLayers()
            setBlurAutoUpdateGuarded(true)
            prepareMorph(forceMeasureClusters = false)
            applyFraction(morphFraction)
            updateTouchDelegate(isSettledMinimized = isMinimized)
            return
        }

        // If a scroll morph is currently active, update its end height factor in flight.
        if (morphAnimator.isRunning && driverMode == DriverMode.MORPH) {
            animEndFullscreenFactor = targetFs
            prepareMorph(forceMeasureClusters = false)
            return
        }

        // When expanded or not minimized or non-animated, apply directly without scroll morph.
        if (!animated || !isMinimized || targetExpanded || isEditing || (omniboxSlot.width <= 0 && chromeRow.width <= 0)) {
            fullscreenFactor = targetFs
            animEndFullscreenFactor = targetFs
            prepareMorph(forceMeasureClusters = false)
            applyFraction(morphFraction)
            updateTouchDelegate(isSettledMinimized = isMinimized)
            return
        }

        // Fullscreen toggled while bar is minimized: animate height 36dp <-> 42dp over <= 180ms
        // on the same single driver without entering the scroll morph path.
        prepareMorph(forceMeasureClusters = false)
        driverMode = DriverMode.FULLSCREEN_HEIGHT_ONLY
        isCancelledExplicitly = false
        animStartMorphFraction = morphFraction
        animEndFraction = morphFraction
        animStartFullscreenFactor = fullscreenFactor
        animEndFullscreenFactor = targetFs
        val dist = abs(targetFs - fullscreenFactor).coerceIn(0.20f, 1f)
        val duration = (FULLSCREEN_HEIGHT_DURATION_MS * dist).roundToInt().toLong()

        omniboxSlot.touchDelegate = null
        swipeBar.touchDelegate = null
        setBlurAutoUpdateGuarded(false)
        perfLogger?.start(
            direction = if (enabled) "fs_collapse_height" else "fs_expand_height"
        )
        morphAnimator.setFloatValues(0f, 1f)
        morphAnimator.duration = duration
        morphAnimator.start()
    }

    fun setExpanded(expanded: Boolean, animated: Boolean) {
        val target = if (expanded) 1f else 0f
        val targetFs = if (isFullscreenMode) 1f else 0f

        if (!animated || (omniboxSlot.width <= 0 && chromeRow.width <= 0)) {
            targetExpanded = expanded
            cancelAnimator()
            disableMorphHardwareLayers()
            setBlurAutoUpdateGuarded(true)
            fullscreenFactor = targetFs
            animEndFullscreenFactor = targetFs
            if (expanded) {
                prepareVisibleForExpand()
            } else {
                prepareViewsForMorph(expanding = false)
            }
            prepareMorph(forceMeasureClusters = expanded)
            applySettledVisibilityAndInteractions(expanded = expanded)
            updateSettledDomainMaxWidth(expanded = expanded)
            applyFraction(target)
            updateTouchDelegate(isSettledMinimized = !expanded)
            onStateChanged?.invoke(expanded, true)
            return
        }

        if (morphAnimator.isRunning && driverMode == DriverMode.MORPH && targetExpanded == expanded) {
            return
        }

        if (!morphAnimator.isRunning && targetExpanded == expanded && abs(morphFraction - target) < 0.005f) {
            fullscreenFactor = targetFs
            animEndFullscreenFactor = targetFs
            if (expanded) {
                prepareVisibleForExpand()
            }
            prepareMorph(forceMeasureClusters = expanded)
            applySettledVisibilityAndInteractions(expanded = expanded)
            updateSettledDomainMaxWidth(expanded = expanded)
            applyFraction(target)
            updateTouchDelegate(isSettledMinimized = !expanded)
            onStateChanged?.invoke(expanded, true)
            return
        }

        targetExpanded = expanded
        omniboxSlot.touchDelegate = null
        swipeBar.touchDelegate = null

        if (morphAnimator.isRunning) {
            isCancelledForRetarget = true
            morphAnimator.cancel()
            isCancelledForRetarget = false
            perfLogger?.stopAndLog()
        }
        isCancelledExplicitly = false

        // Before an EXPAND starts: set Lock/Shield VISIBLE, manually measure clusters via
        // View.measure(UNSPECIFIED), cache all geometry, and immediately apply startFraction
        // in the same frame so the first drawn frame equals the minimal look.
        if (expanded) {
            prepareVisibleForExpand()
        } else {
            prepareViewsForMorph(expanding = false)
        }
        prepareMorph(forceMeasureClusters = expanded)

        val startFraction = morphFraction
        val startFsFactor = fullscreenFactor
        applyFraction(startFraction)

        val baseDuration = if (expanded) EXPAND_DURATION_MS else COLLAPSE_DURATION_MS
        val remainingRatio = abs(target - startFraction).coerceIn(0.20f, 1f)
        val duration = (baseDuration * remainingRatio).roundToInt().toLong()

        driverMode = DriverMode.MORPH
        animStartMorphFraction = startFraction
        animEndFraction = target
        animTargetExpanded = expanded
        animStartFullscreenFactor = startFsFactor
        animEndFullscreenFactor = targetFs

        setInteractiveViewsEnabled(false)
        enableMorphHardwareLayers()
        setBlurAutoUpdateGuarded(false)
        onStateChanged?.invoke(expanded, false)

        perfLogger?.start(direction = if (expanded) "expand" else "collapse")
        morphAnimator.setFloatValues(0f, 1f)
        morphAnimator.duration = duration
        morphAnimator.start()
    }

    private fun prepareVisibleForExpand() {
        prepareViewsForMorph(expanding = true)
        onPrepareExpandActions?.invoke()
    }

    private fun prepareViewsForMorph(expanding: Boolean) {
        if (isEditing) {
            if (expandedNavRow != null && expandedNavRow.visibility != View.GONE) {
                expandedNavRow.visibility = View.GONE
            }
            return
        }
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
            // Keep Lock & Shield VISIBLE during both expand and collapse so zero mid-morph layout occurs.
            val desiredShieldVis = if (wantsShieldVisible) View.VISIBLE else View.GONE
            val desiredLockVis = if (wantsLockVisible) View.VISIBLE else View.GONE
            if (unifiedShieldIcon != null && unifiedShieldIcon.visibility != desiredShieldVis) {
                unifiedShieldIcon.visibility = desiredShieldVis
            }
            if (unifiedLockIcon != null && unifiedLockIcon.visibility != desiredLockVis) {
                unifiedLockIcon.visibility = desiredLockVis
            }
        } else {
            if (isTwoRowBottom) {
                tabsPill.visibility = View.GONE
                menuPill.visibility = View.GONE
                expandedNavRow?.visibility = View.VISIBLE
            } else {
                tabsPill.visibility = View.VISIBLE
                menuPill.visibility = View.VISIBLE
                expandedNavRow?.visibility = View.GONE
            }
            val desiredLeftVis = if (wantsShieldVisible) View.VISIBLE else View.GONE
            if (leftIconsGroup.visibility != desiredLeftVis) leftIconsGroup.visibility = desiredLeftVis
            if (expanding && rightIconsGroup.visibility != View.VISIBLE) {
                rightIconsGroup.visibility = View.VISIBLE
            }
        }
    }

    private fun applySettledVisibilityAndInteractions(expanded: Boolean) {
        if (isEditing) {
            if (expandedNavRow != null && expandedNavRow.visibility != View.GONE) {
                expandedNavRow.visibility = View.GONE
            }
            return
        }
        if (UNIFIED_CAPSULE_BAR) {
            val showSeparateSidePills = preserveSidePillsForHiddenOmnibox && !isTwoRowBottom
            val sidePillVis = if (showSeparateSidePills) View.VISIBLE else View.GONE
            if (tabsPill.visibility != sidePillVis) tabsPill.visibility = sidePillVis
            if (menuPill.visibility != sidePillVis) menuPill.visibility = sidePillVis

            if (expanded) {
                if (unifiedLeftCluster?.visibility != View.VISIBLE) unifiedLeftCluster?.visibility = View.VISIBLE
                if (unifiedDomainGroup?.visibility != View.VISIBLE) unifiedDomainGroup?.visibility = View.VISIBLE
                if (unifiedRightCluster?.visibility != View.VISIBLE) unifiedRightCluster?.visibility = View.VISIBLE
                val desiredShield = if (wantsShieldVisible) View.VISIBLE else View.GONE
                val desiredLock = if (wantsLockVisible) View.VISIBLE else View.GONE
                if (unifiedShieldIcon != null && unifiedShieldIcon.visibility != desiredShield) {
                    unifiedShieldIcon.visibility = desiredShield
                }
                if (unifiedLockIcon != null && unifiedLockIcon.visibility != desiredLock) {
                    unifiedLockIcon.visibility = desiredLock
                }
                if (expandedNavRow != null) {
                    val navVis = if (isTwoRowBottom) View.VISIBLE else View.GONE
                    if (expandedNavRow.visibility != navVis) expandedNavRow.visibility = navVis
                }
            } else {
                // Resting minimal state: clusters INVISIBLE and Lock/Shield GONE (no hidden touchable/a11y views).
                if (unifiedLeftCluster != null && unifiedLeftCluster.visibility != View.INVISIBLE) {
                    unifiedLeftCluster.visibility = View.INVISIBLE
                }
                if (unifiedRightCluster != null && unifiedRightCluster.visibility != View.INVISIBLE) {
                    unifiedRightCluster.visibility = View.INVISIBLE
                }
                if (unifiedShieldIcon != null && unifiedShieldIcon.visibility != View.GONE) {
                    unifiedShieldIcon.visibility = View.GONE
                }
                if (unifiedLockIcon != null && unifiedLockIcon.visibility != View.GONE) {
                    unifiedLockIcon.visibility = View.GONE
                }
                if (expandedNavRow != null) {
                    val navVis = if (isTwoRowBottom) View.INVISIBLE else View.GONE
                    if (expandedNavRow.visibility != navVis) expandedNavRow.visibility = navVis
                }
            }

            setInteractiveViewsEnabled(expanded)
        } else {
            val desiredLeftVis = if (expanded && wantsShieldVisible) View.VISIBLE else View.GONE
            if (leftIconsGroup.visibility != desiredLeftVis) {
                leftIconsGroup.visibility = desiredLeftVis
            }
            val desiredRightVis = if (expanded) View.VISIBLE else View.INVISIBLE
            if (rightIconsGroup.visibility != desiredRightVis) {
                rightIconsGroup.visibility = desiredRightVis
            }
            if (expandedNavRow != null) {
                val navVis = when {
                    !isTwoRowBottom -> View.GONE
                    expanded -> View.VISIBLE
                    else -> View.INVISIBLE
                }
                if (expandedNavRow.visibility != navVis) expandedNavRow.visibility = navVis
            }
        }
    }

    private fun updateSettledDomainMaxWidth(expanded: Boolean) {
        val pillWInt = cachedPillW.roundToInt().takeIf { it > 0 } ?: computeMaxPillWidth()
        if (UNIFIED_CAPSULE_BAR) {
            val expandedMaxTextW = (pillWInt - cachedLeftClusterW.roundToInt() - cachedRightClusterW.roundToInt() - (12f * density).roundToInt())
                .coerceAtLeast((52f * density).roundToInt())
            val minimalMaxTextW = (pillWInt - (16f * density).roundToInt())
                .coerceAtLeast((52f * density).roundToInt())
            val desiredUnifiedMaxW = if (expanded) expandedMaxTextW else minimalMaxTextW
            unifiedDomainDisplay?.let { display ->
                if (display.maxWidth != desiredUnifiedMaxW) {
                    display.maxWidth = desiredUnifiedMaxW
                }
            }
        } else {
            val leftW = cachedLegacyLeftW.roundToInt()
            val rightW = cachedLegacyRightW.roundToInt()
            val expandedMaxTextW = (pillWInt - maxOf(leftW, rightW) * 2 - (20f * density).roundToInt())
                .coerceAtLeast((64f * density).roundToInt())
            val minimalMaxTextW = (pillWInt - (16f * density).roundToInt())
                .coerceAtLeast((56f * density).roundToInt())
            val desiredMaxTextW = if (expanded) expandedMaxTextW else minimalMaxTextW
            if (domainDisplay.maxWidth != desiredMaxTextW) {
                domainDisplay.maxWidth = desiredMaxTextW
            }
        }
    }

    private fun setInteractiveViewsEnabled(enabled: Boolean) {
        for (v in unifiedInteractiveViews) {
            if (v.isEnabled != enabled) v.isEnabled = enabled
            if (v.isClickable != enabled) v.isClickable = enabled
        }
    }

    private fun enableMorphHardwareLayers() {
        unifiedLeftCluster?.setLayerTypeIfNeeded(View.LAYER_TYPE_HARDWARE)
        unifiedRightCluster?.setLayerTypeIfNeeded(View.LAYER_TYPE_HARDWARE)
        unifiedDomainGroup?.setLayerTypeIfNeeded(View.LAYER_TYPE_HARDWARE)
    }

    private fun disableMorphHardwareLayers() {
        unifiedLeftCluster?.setLayerTypeIfNeeded(View.LAYER_TYPE_NONE)
        unifiedRightCluster?.setLayerTypeIfNeeded(View.LAYER_TYPE_NONE)
        unifiedDomainGroup?.setLayerTypeIfNeeded(View.LAYER_TYPE_NONE)
    }

    private fun View.setLayerTypeIfNeeded(type: Int) {
        if (layerType != type) {
            setLayerType(type, null)
        }
    }

    fun setSecurityIconTargets(shieldVisible: Boolean, lockVisible: Boolean) {
        val changed = wantsShieldVisible != shieldVisible || wantsLockVisible != lockVisible
        wantsShieldVisible = shieldVisible
        wantsLockVisible = lockVisible
        if (!isEditing && !isAnimating) {
            if (changed) {
                invalidateCache()
            }
            val showExpandedSecurity = !isMinimized
            if (UNIFIED_CAPSULE_BAR) {
                val desiredShield = if (showExpandedSecurity && shieldVisible) View.VISIBLE else View.GONE
                val desiredLock = if (showExpandedSecurity && lockVisible) View.VISIBLE else View.GONE
                if (unifiedShieldIcon != null && unifiedShieldIcon.visibility != desiredShield) {
                    unifiedShieldIcon.visibility = desiredShield
                }
                if (unifiedLockIcon != null && unifiedLockIcon.visibility != desiredLock) {
                    unifiedLockIcon.visibility = desiredLock
                }
            } else {
                val desiredLeft = if (showExpandedSecurity && shieldVisible) View.VISIBLE else View.GONE
                if (leftIconsGroup.visibility != desiredLeft) {
                    leftIconsGroup.visibility = desiredLeft
                }
            }
            if (changed) {
                prepareMorph(forceMeasureClusters = showExpandedSecurity)
                updateSettledDomainMaxWidth(expanded = showExpandedSecurity)
                applyFraction(morphFraction)
            }
        }
    }

    fun refreshLayoutIfSettled() {
        if (!isAnimating) {
            invalidateCache()
            applySettledVisibilityAndInteractions(expanded = targetExpanded)
            prepareMorph(forceMeasureClusters = targetExpanded)
            updateSettledDomainMaxWidth(expanded = targetExpanded)
            applyFraction(morphFraction)
            updateTouchDelegate(isSettledMinimized = isMinimized)
        }
    }

    fun notifyWingOrderChanged() {
        lastExpandedLeftClusterW = 0f
        lastExpandedRightClusterW = 0f
        invalidateCache()
        refreshLayoutIfSettled()
    }

    fun cancelAnimator() {
        if (morphAnimator.isRunning) {
            isCancelledForRetarget = false
            morphAnimator.cancel()
        }
    }

    private fun setBlurAutoUpdateGuarded(enabled: Boolean) {
        pillContainer.setBlurAutoUpdate(enabled)
        flushSurface.setBlurAutoUpdate(enabled)
        expandedNavRow?.setBlurAutoUpdate(enabled)
    }

    private fun measureClusterWidth(cluster: View?, heightPx: Int): Float {
        if (cluster == null) return 0f
        val wSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val hSpec = View.MeasureSpec.makeMeasureSpec(heightPx.coerceAtLeast(1), View.MeasureSpec.EXACTLY)
        cluster.measure(wSpec, hSpec)
        return cluster.measuredWidth.toFloat()
    }

    private fun prepareMorph(forceMeasureClusters: Boolean) {
        val currentText = (if (UNIFIED_CAPSULE_BAR) (unifiedDomainDisplay ?: domainDisplay) else domainDisplay)
            .text?.toString().orEmpty()
        if (cacheValid && currentText == cachedDomainText && !forceMeasureClusters) {
            return
        }

        val d = density
        cachedMaxH = maxHeightPx.toFloat()
        cachedFullscreenMinH = fullscreenMinHeightPx.toFloat()

        val pillWInt = computeMaxPillWidth()
        cachedPillW = pillWInt.toFloat()
        cachedPillH = pillContainer.height.takeIf { it > 0 }?.toFloat() ?: cachedMaxH
        cachedDomainText = currentText
        cachedMinW = computeMinPillWidth(pillWInt, currentText).toFloat().coerceAtMost(cachedPillW)

        cachedFlushW = flushSurface.width.toFloat()
        cachedFlushH = flushSurface.height.toFloat()
        cachedNavRowW = expandedNavRow?.width?.toFloat() ?: 0f
        cachedNavRowH = expandedNavRow?.height?.takeIf { it > 0 }?.toFloat() ?: cachedMaxH

        cachedRowDropPx = when {
            isTopPlacement && isDockStyle -> -dockInnerVerticalPadPx.toFloat()
            isTwoRowBottom -> (cachedNavRowH + navRowGapPx + dockInnerVerticalPadPx)
            isDockStyle -> dockInnerVerticalPadPx.toFloat()
            else -> 0f
        }

        if (UNIFIED_CAPSULE_BAR) {
            val pillHInt = cachedPillH.roundToInt().coerceAtLeast(1)
            if (forceMeasureClusters) {
                val measuredL = measureClusterWidth(unifiedLeftCluster, pillHInt)
                val measuredR = measureClusterWidth(unifiedRightCluster, pillHInt)
                if (measuredL > 0f) lastExpandedLeftClusterW = measuredL
                if (measuredR > 0f) lastExpandedRightClusterW = measuredR
            } else if (lastExpandedLeftClusterW <= 0f || lastExpandedRightClusterW <= 0f) {
                val existingL = unifiedLeftCluster?.width?.takeIf { it > 0 }?.toFloat()
                    ?: measureClusterWidth(unifiedLeftCluster, pillHInt)
                val existingR = unifiedRightCluster?.width?.takeIf { it > 0 }?.toFloat()
                    ?: measureClusterWidth(unifiedRightCluster, pillHInt)
                if (existingL > 0f) lastExpandedLeftClusterW = existingL
                if (existingR > 0f) lastExpandedRightClusterW = existingR
            }
            cachedLeftClusterW = lastExpandedLeftClusterW.takeIf { it > 0f } ?: (100f * d)
            cachedRightClusterW = lastExpandedRightClusterW.takeIf { it > 0f } ?: (128f * d)
        } else {
            val pillHInt = cachedPillH.roundToInt().coerceAtLeast(1)
            val leftVis = leftIconsGroup.visibility == View.VISIBLE
            cachedLegacyLeftW = if (leftVis) {
                (if (forceMeasureClusters) measureClusterWidth(leftIconsGroup, pillHInt)
                else leftIconsGroup.width.takeIf { it > 0 }?.toFloat() ?: measureClusterWidth(leftIconsGroup, pillHInt))
                    .takeIf { it > 0f } ?: (54f * d)
            } else {
                12f * d
            }
            cachedLegacyRightW = (if (forceMeasureClusters) measureClusterWidth(rightIconsGroup, pillHInt)
            else rightIconsGroup.width.takeIf { it > 0 }?.toFloat() ?: measureClusterWidth(rightIconsGroup, pillHInt))
                .takeIf { it > 0f } ?: (66f * d)
        }

        unifiedDomainDisplay?.let { display ->
            if (display.gravity != Gravity.CENTER) {
                display.gravity = Gravity.CENTER
            }
        }
        cacheValid = true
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

    private fun computeMinPillWidth(maxWidth: Int, text: String): Int {
        val activeDisplay = if (UNIFIED_CAPSULE_BAR) (unifiedDomainDisplay ?: domainDisplay) else domainDisplay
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

    /**
     * Pure geometric frame application: reads ONLY pre-measured cached values and updates ONLY
     * GPU-composited properties and morph clip bounds. Never mutates visibility, LayoutParams,
     * measureText, requestLayout(), or wrap_content view widths.
     */
    private fun applyFraction(f: Float) {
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
            }
            return
        }

        if (!cacheValid) {
            prepareMorph(forceMeasureClusters = false)
        }

        val pillW = cachedPillW
        val pillH = cachedPillH
        val minW = cachedMinW
        val effectiveMinH = lerpFloat(cachedMaxH, cachedFullscreenMinH, fullscreenFactor)
        val curW = lerpFloat(minW, pillW, morphFraction)
        val curH = lerpFloat(effectiveMinH.coerceAtMost(pillH), pillH, morphFraction)
        val capsuleRadiusPx = if (customAddressCornerRadiusDp >= 0f && customAddressCornerRadiusDp < 900f) {
            minOf(customAddressCornerRadiusDp * density, minOf(curW, curH) * 0.5f)
        } else {
            minOf(curW, curH) * 0.5f
        }

        val drawLeft = (pillW - curW) * 0.5f
        val drawRight = drawLeft + curW
        val drawTop = pillH - curH
        val drawBottom = pillH

        // Keep bottom edge pixel-locked at the stationary baseline without mutating LayoutParams.
        chromeRow.translationY = cachedRowDropPx * (1f - morphFraction)
        val heightDelta = pillH - curH
        innerClipContainer.translationY = if (isTopPlacement && isDockStyle) {
            -heightDelta * 0.5f
        } else {
            heightDelta * 0.5f
        }
        pillContainer.pivotY = if (isTopPlacement && isDockStyle) 0f else pillH

        val touchExpandTop = if (settledMinimized) verticalTouchExpandPx.toFloat() else 0f
        if (settledExpanded || isDockStyle) {
            pillContainer.clearMorphDrawBounds()
        } else if (pillW > 0f && pillH > 0f) {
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
            val flushW = cachedFlushW
            val flushH = cachedFlushH
            if (flushW > 0f && flushH > 0f) {
                flushSurface.pivotY = if (isTopPlacement) 0f else flushH
                val minFlushW = minW.coerceAtMost(flushW)
                val flushCurW = lerpFloat(minFlushW, flushW, morphFraction)
                val flushCurH = lerpFloat(effectiveMinH.coerceAtMost(flushH), flushH, morphFraction)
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
                val dockTargetCorner = if (customNavCornerRadiusDp >= 0f && customNavCornerRadiusDp < 900f) {
                    customNavCornerRadiusDp * density
                } else {
                    18f * density
                }
                val flushCorner = lerpFloat(minOf(flushCurW, flushCurH) * 0.5f, dockTargetCorner, morphFraction)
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
            val leftClusterW = cachedLeftClusterW
            val rightClusterW = cachedRightClusterW
            val shrinkRight = pillW - drawRight
            unifiedLeftCluster?.translationX = drawLeft - leftClusterW * (1f - morphFraction)
            unifiedRightCluster?.translationX = -shrinkRight + rightClusterW * (1f - morphFraction)

            val domainScale = 0.94f + 0.06f * morphFraction
            unifiedDomainGroup?.translationX = (leftClusterW - rightClusterW) * 0.5f * morphFraction
            unifiedDomainGroup?.scaleX = domainScale
            unifiedDomainGroup?.scaleY = domainScale
        } else {
            val iconScale = 0.94f + 0.06f * morphFraction
            leftIconsGroup.translationX = 0f
            leftIconsGroup.scaleX = iconScale
            leftIconsGroup.scaleY = iconScale

            if (settledMinimized) {
                rightIconsGroup.translationX = 0f
                rightIconsGroup.scaleX = 1f
                rightIconsGroup.scaleY = 1f
            } else {
                val extraSlide = 8f * density
                val rightScale = 0.70f + 0.30f * morphFraction
                rightIconsGroup.translationX = +(cachedLegacyRightW + extraSlide) * (1f - morphFraction)
                rightIconsGroup.scaleX = rightScale
                rightIconsGroup.scaleY = rightScale
            }

            val scale = 0.94f + 0.06f * morphFraction
            domainDisplay.scaleX = scale
            domainDisplay.scaleY = scale
            domainDisplay.translationX = 0f
        }

        expandedNavRow?.let { navRow ->
            if (isTwoRowBottom) {
                if (settledMinimized) {
                    navRow.translationY = 0f
                    navRow.clearMorphDrawBounds()
                } else {
                    navRow.translationY = cachedRowDropPx * (1f - morphFraction)
                    val navW = cachedNavRowW
                    val navH = cachedNavRowH
                    if (settledExpanded || isDockStyle || navW <= 0f) {
                        navRow.clearMorphDrawBounds()
                    } else {
                        val clipH = (navH * morphFraction).coerceAtLeast(0f)
                        val navRadius = if (customNavCornerRadiusDp >= 0f && customNavCornerRadiusDp < 900f) {
                            minOf(customNavCornerRadiusDp * density, minOf(navW, clipH) * 0.5f)
                        } else {
                            minOf(navW, clipH) * 0.5f
                        }
                        navRow.setMorphDrawBounds(0f, 0f, navW, clipH, navRadius)
                    }
                }
            } else {
                navRow.translationY = 0f
                navRow.clearMorphDrawBounds()
            }
        }
        flushSurface.invalidateGlowAncestor()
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

    private class MorphPerfLogger(context: Context) {
        private val window: Window? = findActivityWindow(context)
        private val handler = Handler(Looper.getMainLooper())
        private var listenerAttached = false
        private var direction: String = ""
        private var startMs: Long = 0L
        private var frameCount: Int = 0
        private var jankyFrames: Int = 0
        private var worstFrameNs: Long = 0L
        private var worstLayoutMeasureNs: Long = 0L

        private val listener = Window.OnFrameMetricsAvailableListener { _, frameMetrics, _ ->
            val totalNs = frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION)
            val layoutNs = frameMetrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION)
            frameCount++
            if (totalNs > FRAME_JANK_THRESHOLD_NS) {
                jankyFrames++
            }
            if (totalNs > worstFrameNs) {
                worstFrameNs = totalNs
            }
            if (layoutNs > worstLayoutMeasureNs) {
                worstLayoutMeasureNs = layoutNs
            }
        }

        fun start(direction: String) {
            val w = window ?: return
            stopInternal()
            this.direction = direction
            this.startMs = SystemClock.uptimeMillis()
            this.frameCount = 0
            this.jankyFrames = 0
            this.worstFrameNs = 0L
            this.worstLayoutMeasureNs = 0L
            w.addOnFrameMetricsAvailableListener(listener, handler)
            listenerAttached = true
        }

        fun stopAndLog() {
            if (!listenerAttached) return
            stopInternal()
            val elapsedMs = (SystemClock.uptimeMillis() - startMs).coerceAtLeast(0L)
            val worstFrameMs = worstFrameNs / 1_000_000.0
            val worstLayoutMs = worstLayoutMeasureNs / 1_000_000.0
            Log.d(
                PERF_LOG_TAG,
                "direction=$direction duration=${elapsedMs}ms frames=$frameCount " +
                    "janky=$jankyFrames worstFrame=${String.format(Locale.US, "%.2f", worstFrameMs)}ms " +
                    "worstLayoutMeasure=${String.format(Locale.US, "%.2f", worstLayoutMs)}ms"
            )
        }

        private fun stopInternal() {
            if (!listenerAttached) return
            listenerAttached = false
            try {
                window?.removeOnFrameMetricsAvailableListener(listener)
            } catch (_: IllegalArgumentException) {
            }
        }
    }
}
