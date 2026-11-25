package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import com.evo.evorez.R

/**
 * Toolbar root container that renders a soft 12-16dp outer glow halo in the active theme's
 * accent color behind the opaque search bar / pills without being clipped by child outlines.
 */
class ToolbarGlowFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var glowEnabled = false
    private var glowAccentColor = Color.TRANSPARENT
    private var glowRadiusDp = 14f
    private var isUnifiedDock = true
    private var isTopLayout = false
    private var dockTopCornerDp = 0f
    private var dockBottomCornerDp = 0f

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val edgeGradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val haloPath = Path()
    private val haloRect = RectF()
    private val haloRadii = FloatArray(8)

    private var cachedDockView: View? = null
    private var cachedTabsPill: View? = null
    private var cachedOmniboxPill: View? = null
    private var cachedMenuPill: View? = null
    private var cachedExpandedNav: View? = null

    init {
        clipChildren = false
        clipToPadding = false
        setWillNotDraw(false)
    }

    fun configureGlow(
        enabled: Boolean,
        accentColor: Int,
        unifiedDock: Boolean,
        topLayout: Boolean,
        dockTopCornerDp: Float,
        dockBottomCornerDp: Float,
        radiusDp: Float = 14f
    ) {
        this.glowEnabled = enabled
        this.glowAccentColor = accentColor
        this.isUnifiedDock = unifiedDock
        this.isTopLayout = topLayout
        this.dockTopCornerDp = dockTopCornerDp
        this.dockBottomCornerDp = dockBottomCornerDp
        this.glowRadiusDp = radiusDp
        invalidate()
    }

    private fun resolveChildViews() {
        if (cachedDockView == null) cachedDockView = findViewById(R.id.blurFlushBarSurface)
        if (cachedTabsPill == null) cachedTabsPill = findViewById(R.id.blurTabsPill)
        if (cachedOmniboxPill == null) cachedOmniboxPill = findViewById(R.id.blurOmniboxPill)
        if (cachedMenuPill == null) cachedMenuPill = findViewById(R.id.blurMenuPill)
        if (cachedExpandedNav == null) cachedExpandedNav = findViewById(R.id.blurExpandedNavRow)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (glowEnabled && glowAccentColor != Color.TRANSPARENT && width > 0 && height > 0) {
            resolveChildViews()
            drawActiveHalo(canvas)
        }
        super.dispatchDraw(canvas)
    }

    private fun drawActiveHalo(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val radiusPx = glowRadiusDp * density
        if (isUnifiedDock) {
            val dock = cachedDockView ?: return
            if (dock.visibility != View.VISIBLE || dock.width <= 0 || dock.height <= 0) return

            val left = dock.left.toFloat()
            val top = dock.top.toFloat()
            val right = dock.right.toFloat()
            val bottom = dock.bottom.toFloat()

            if (dockTopCornerDp == 0f && dockBottomCornerDp == 0f) {
                // Flush full-width edge bar: smooth gradient halo extending 14dp toward the page.
                val startColor = ColorUtils.setAlphaComponent(glowAccentColor, 118)
                val midColor = ColorUtils.setAlphaComponent(glowAccentColor, 44)
                if (isTopLayout) {
                    edgeGradPaint.shader = LinearGradient(
                        0f, bottom, 0f, bottom + radiusPx,
                        intArrayOf(startColor, midColor, Color.TRANSPARENT),
                        floatArrayOf(0f, 0.42f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(left, bottom, right, bottom + radiusPx, edgeGradPaint)
                } else {
                    edgeGradPaint.shader = LinearGradient(
                        0f, top, 0f, top - radiusPx,
                        intArrayOf(startColor, midColor, Color.TRANSPARENT),
                        floatArrayOf(0f, 0.42f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(left, top - radiusPx, right, top, edgeGradPaint)
                }
            } else {
                val maxHalf = minOf(dock.width, dock.height) * 0.5f
                val topPx = if (dockTopCornerDp >= 900f) maxHalf else (dockTopCornerDp * density).coerceAtMost(maxHalf)
                val bottomPx = if (dockBottomCornerDp >= 900f) maxHalf else (dockBottomCornerDp * density).coerceAtMost(maxHalf)
                drawRoundedOuterHalo(
                    canvas = canvas,
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    topCornerPx = topPx,
                    bottomCornerPx = bottomPx,
                    radiusPx = radiusPx,
                    maxAlpha = 92
                )
            }
        } else {
            val rPx = 24f * density
            val pills = listOfNotNull(cachedTabsPill, cachedOmniboxPill, cachedMenuPill, cachedExpandedNav)
            for (pill in pills) {
                if (pill.visibility != View.VISIBLE || pill.width <= 0 || pill.height <= 0) continue
                val maxHalf = minOf(pill.width, pill.height) * 0.5f
                val bottomCorner = (if (isTopLayout) rPx else dockBottomCornerDp * density).coerceAtMost(maxHalf)
                val topCorner = (if (isTopLayout) dockTopCornerDp * density else rPx).coerceAtMost(maxHalf)
                // Compute pill bounds relative to ToolbarGlowFrameLayout
                var pLeft = pill.left.toFloat()
                var pTop = pill.top.toFloat()
                var cur = pill.parent as? View
                while (cur != null && cur !== this) {
                    pLeft += cur.left + cur.translationX
                    pTop += cur.top + cur.translationY
                    cur = cur.parent as? View
                }
                val isNavRow = pill === cachedExpandedNav
                drawRoundedOuterHalo(
                    canvas = canvas,
                    left = pLeft,
                    top = pTop,
                    right = pLeft + pill.width,
                    bottom = pTop + pill.height,
                    topCornerPx = if (isNavRow) rPx.coerceAtMost(maxHalf) else topCorner,
                    bottomCornerPx = if (isNavRow) rPx.coerceAtMost(maxHalf) else bottomCorner,
                    radiusPx = radiusPx,
                    maxAlpha = if (pill === cachedOmniboxPill) 98 else 78
                )
            }
        }
    }

    private fun drawRoundedOuterHalo(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        topCornerPx: Float,
        bottomCornerPx: Float,
        radiusPx: Float,
        maxAlpha: Int
    ) {
        val steps = 12
        val strokeW = (radiusPx / 5.5f).coerceAtLeast(2f)
        haloPaint.strokeWidth = strokeW

        for (i in 0 until steps) {
            val t = i.toFloat() / (steps - 1).toFloat()
            val expand = t * radiusPx
            val alpha = (maxAlpha * (1f - t) * (1f - t)).toInt().coerceIn(0, 255)
            if (alpha <= 0) continue
            haloPaint.color = ColorUtils.setAlphaComponent(glowAccentColor, alpha)

            val tR = if (topCornerPx > 0f) topCornerPx + expand else 0f
            val bR = if (bottomCornerPx > 0f) bottomCornerPx + expand else 0f
            haloRadii[0] = tR; haloRadii[1] = tR
            haloRadii[2] = tR; haloRadii[3] = tR
            haloRadii[4] = bR; haloRadii[5] = bR
            haloRadii[6] = bR; haloRadii[7] = bR

            haloRect.set(
                left - expand,
                top - expand,
                right + expand,
                bottom + expand
            )
            haloPath.reset()
            haloPath.addRoundRect(haloRect, haloRadii, Path.Direction.CW)
            canvas.drawPath(haloPath, haloPaint)
        }
    }
}
