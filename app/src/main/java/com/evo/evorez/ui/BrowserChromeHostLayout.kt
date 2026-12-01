package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import com.evo.evorez.R

/**
 * Host wrapper around the browser content and floating chrome overlays.
 * Renders a soft outer white glow in light mode behind the floating Group Tab Bar
 * and minimized toolbar pill without getting clipped by their rounded outlines.
 */
class BrowserChromeHostLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var lightOuterGlowEnabled = false
    private var tabBarCornerDp = 21f
    private var glowRadiusDp = 12f

    private var cachedTabBar: View? = null
    private var cachedMiniContainer: View? = null
    private var cachedMiniPill: View? = null

    init {
        clipChildren = false
        clipToPadding = false
        setWillNotDraw(false)
    }

    fun setLightOuterGlowEnabled(enabled: Boolean) {
        if (lightOuterGlowEnabled != enabled) {
            lightOuterGlowEnabled = enabled
            invalidate()
        }
    }

    fun configureGroupTabBarGlow(enabled: Boolean, cornerDp: Float, radiusDp: Float = 12f) {
        lightOuterGlowEnabled = enabled
        tabBarCornerDp = cornerDp
        glowRadiusDp = radiusDp
        invalidate()
    }

    private fun resolveViews() {
        if (cachedTabBar == null) cachedTabBar = findViewById(R.id.groupTabStripBar)
        if (cachedMiniContainer == null) cachedMiniContainer = findViewById(R.id.btnMiniToolbarPill)
        if (cachedMiniPill == null) cachedMiniPill = findViewById(R.id.blurMiniToolbarPill)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (lightOuterGlowEnabled && width > 0 && height > 0) {
            resolveViews()
            val density = resources.displayMetrics.density
            val radiusPx = glowRadiusDp * density

            cachedTabBar?.let { bar ->
                if (bar.visibility == View.VISIBLE && bar.width > 0 && bar.height > 0 && bar.alpha > 0.02f) {
                    val left = bar.left + bar.translationX
                    val top = bar.top + bar.translationY
                    val right = left + bar.width
                    val bottom = top + bar.height
                    val maxHalf = minOf(bar.width, bar.height) * 0.5f
                    val cornerPx = (tabBarCornerDp * density).coerceAtMost(maxHalf)
                    EvoGlassHelper.drawRoundedWhiteOuterGlow(
                        canvas = canvas,
                        left = left,
                        top = top,
                        right = right,
                        bottom = bottom,
                        topCornerPx = cornerPx,
                        bottomCornerPx = cornerPx,
                        radiusPx = radiusPx,
                        maxAlpha = (145 * bar.alpha).toInt().coerceIn(0, 255)
                    )
                }
            }

            val miniContainer = cachedMiniContainer
            val miniPill = cachedMiniPill
            if (miniContainer != null && miniPill != null &&
                miniContainer.visibility == View.VISIBLE &&
                miniPill.visibility == View.VISIBLE &&
                miniPill.width > 0 && miniPill.height > 0 &&
                miniContainer.alpha > 0.02f && miniPill.alpha > 0.02f
            ) {
                val left = miniContainer.left + miniContainer.translationX + miniPill.left + miniPill.translationX
                val top = miniContainer.top + miniContainer.translationY + miniPill.top + miniPill.translationY
                val right = left + miniPill.width
                val bottom = top + miniPill.height
                val cornerPx = minOf(miniPill.width, miniPill.height) * 0.5f
                EvoGlassHelper.drawRoundedWhiteOuterGlow(
                    canvas = canvas,
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    topCornerPx = cornerPx,
                    bottomCornerPx = cornerPx,
                    radiusPx = radiusPx,
                    maxAlpha = (140 * miniContainer.alpha * miniPill.alpha).toInt().coerceIn(0, 255)
                )
            }
        }
        super.dispatchDraw(canvas)
    }
}
