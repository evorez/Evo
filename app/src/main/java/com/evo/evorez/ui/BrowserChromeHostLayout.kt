package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import com.evo.evorez.R

/**
 * Host wrapper around the browser content and floating chrome overlays.
 * Renders a soft outer glow behind the floating Group Tab Bar and minimized
 * toolbar pill (black in light mode, white in dark mode) without getting clipped
 * by their rounded outlines.
 */
class BrowserChromeHostLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var outerGlowEnabled = false
    private var isDarkMode = true
    private var tabBarGlowEnabled = false
    private var tabBarCornerDp = 21f
    private var glowRadiusDp = 12f

    private var cachedTabBar: View? = null
    private var cachedMiniContainer: View? = null
    private var cachedMiniPill: View? = null
    private val tempRect = RectF()
    private var lastGlowSignature = 0L
    private var preDrawAttached = false

    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        if ((outerGlowEnabled || tabBarGlowEnabled) && isShown) {
            val sig = computeGlowSignature()
            if (sig != lastGlowSignature) {
                invalidate()
            }
        }
        true
    }

    init {
        clipChildren = false
        clipToPadding = false
        setWillNotDraw(false)
    }

    fun setOuterGlowEnabled(enabled: Boolean, isDark: Boolean) {
        if (outerGlowEnabled != enabled || isDarkMode != isDark) {
            outerGlowEnabled = enabled
            isDarkMode = isDark
            syncPreDrawObserver()
            invalidate()
        }
    }

    fun configureGroupTabBarGlow(enabled: Boolean, cornerDp: Float, radiusDp: Float = 12f, isDark: Boolean = true) {
        tabBarGlowEnabled = enabled
        tabBarCornerDp = cornerDp
        glowRadiusDp = radiusDp
        this.isDarkMode = isDark
        syncPreDrawObserver()
        invalidate()
    }

    private fun syncPreDrawObserver() {
        val shouldAttach = isAttachedToWindow && (outerGlowEnabled || tabBarGlowEnabled)
        if (shouldAttach && !preDrawAttached) {
            viewTreeObserver.addOnPreDrawListener(preDrawListener)
            preDrawAttached = true
        } else if (!shouldAttach && preDrawAttached) {
            if (viewTreeObserver.isAlive) {
                viewTreeObserver.removeOnPreDrawListener(preDrawListener)
            }
            preDrawAttached = false
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncPreDrawObserver()
    }

    override fun onDetachedFromWindow() {
        if (preDrawAttached && viewTreeObserver.isAlive) {
            viewTreeObserver.removeOnPreDrawListener(preDrawListener)
        }
        preDrawAttached = false
        super.onDetachedFromWindow()
    }

    private fun resolveViews() {
        if (cachedTabBar == null) cachedTabBar = findViewById(R.id.groupTabStripBar)
        if (cachedMiniContainer == null) cachedMiniContainer = findViewById(R.id.btnMiniToolbarPill)
        if (cachedMiniPill == null) cachedMiniPill = findViewById(R.id.miniToolbarPill)
    }

    private fun computeGlowSignature(): Long {
        resolveViews()
        var h = (if (outerGlowEnabled) 1L else 0L) * 31L + (if (tabBarGlowEnabled) 1L else 0L)
        for (v in listOfNotNull(cachedTabBar, cachedMiniContainer, cachedMiniPill)) {
            h = h * 31L + v.visibility
            h = h * 31L + v.left + v.top + v.width + v.height
            h = h * 31L + java.lang.Float.floatToIntBits(v.translationX)
            h = h * 31L + java.lang.Float.floatToIntBits(v.translationY)
            h = h * 31L + java.lang.Float.floatToIntBits(v.scaleX)
            h = h * 31L + java.lang.Float.floatToIntBits(v.scaleY)
            h = h * 31L + java.lang.Float.floatToIntBits(v.alpha)
        }
        return h
    }

    private fun mapScaledRect(view: View, outRect: RectF) {
        val sx = view.scaleX
        val sy = view.scaleY
        val px = view.pivotX
        val py = view.pivotY
        val l = if (sx != 1f) px + (0f - px) * sx else 0f
        val r = if (sx != 1f) px + (view.width - px) * sx else view.width.toFloat()
        val t = if (sy != 1f) py + (0f - py) * sy else 0f
        val b = if (sy != 1f) py + (view.height - py) * sy else view.height.toFloat()
        outRect.set(l, t, r, b)
        outRect.offset(view.left + view.translationX, view.top + view.translationY)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if ((outerGlowEnabled || tabBarGlowEnabled) && width > 0 && height > 0) {
            resolveViews()
            lastGlowSignature = computeGlowSignature()
            val density = resources.displayMetrics.density
            val radiusPx = glowRadiusDp * density

            if (tabBarGlowEnabled) {
                cachedTabBar?.let { bar ->
                    if (bar.visibility == View.VISIBLE && bar.width > 0 && bar.height > 0 && bar.alpha > 0.02f) {
                        mapScaledRect(bar, tempRect)
                        val maxHalf = minOf(tempRect.width(), tempRect.height()) * 0.5f
                        val cornerPx = (tabBarCornerDp * density * minOf(bar.scaleX, bar.scaleY)).coerceAtMost(maxHalf)
                        SurfaceHelper.drawRoundedOuterGlow(
                            canvas = canvas,
                            left = tempRect.left,
                            top = tempRect.top,
                            right = tempRect.right,
                            bottom = tempRect.bottom,
                            topCornerPx = cornerPx,
                            bottomCornerPx = cornerPx,
                            radiusPx = radiusPx,
                            maxAlpha = (150 * bar.alpha).toInt().coerceIn(0, 255),
                            isDark = isDarkMode
                        )
                    }
                }
            }

            if (outerGlowEnabled) {
                val miniContainer = cachedMiniContainer
                val miniPill = cachedMiniPill
                if (miniContainer != null && miniPill != null &&
                    miniContainer.visibility == View.VISIBLE &&
                    miniPill.visibility == View.VISIBLE &&
                    miniPill.width > 0 && miniPill.height > 0 &&
                    miniContainer.alpha > 0.02f && miniPill.alpha > 0.02f
                ) {
                    mapScaledRect(miniPill, tempRect)
                    tempRect.offset(
                        miniContainer.left + miniContainer.translationX,
                        miniContainer.top + miniContainer.translationY
                    )
                    val cornerPx = minOf(tempRect.width(), tempRect.height()) * 0.5f
                    SurfaceHelper.drawRoundedOuterGlow(
                        canvas = canvas,
                        left = tempRect.left,
                        top = tempRect.top,
                        right = tempRect.right,
                        bottom = tempRect.bottom,
                        topCornerPx = cornerPx,
                        bottomCornerPx = cornerPx,
                        radiusPx = radiusPx,
                        maxAlpha = (145 * miniContainer.alpha * miniPill.alpha).toInt().coerceIn(0, 255),
                        isDark = isDarkMode
                    )
                }
            }
        }
        super.dispatchDraw(canvas)
    }
}
