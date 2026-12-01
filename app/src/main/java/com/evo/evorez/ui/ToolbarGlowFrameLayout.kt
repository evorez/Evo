package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import com.evo.evorez.R

/**
 * Root container for the browser toolbar dock and floating action pills.
 * Supports vertical drag interception when long-press repositioning is active,
 * and renders a soft outer white glow in light mode behind dock/floating surfaces.
 */
class ToolbarGlowFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var isDragInterceptActive: Boolean = false
    var lastDownRawY: Float = 0f
        private set
    var onDragTouchEvent: ((MotionEvent) -> Boolean)? = null

    private var lightOuterGlowEnabled = false
    private var isUnifiedDock = true
    private var isTopLayout = false
    private var dockTopCornerDp = 0f
    private var dockBottomCornerDp = 0f
    private var glowRadiusDp = 12f

    private var cachedDockView: View? = null
    private var cachedTabsPill: View? = null
    private var cachedOmniboxPill: View? = null
    private var cachedMenuPill: View? = null
    private var cachedExpandedNav: View? = null
    private val morphRect = Rect()

    init {
        clipChildren = false
        clipToPadding = false
        setWillNotDraw(false)
    }

    fun configureLightOuterGlow(
        enabled: Boolean,
        unifiedDock: Boolean,
        topLayout: Boolean,
        dockTopCornerDp: Float,
        dockBottomCornerDp: Float,
        radiusDp: Float = 12f
    ) {
        this.lightOuterGlowEnabled = enabled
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
        if (lightOuterGlowEnabled && width > 0 && height > 0) {
            resolveChildViews()
            drawLightOuterGlow(canvas)
        }
        super.dispatchDraw(canvas)
    }

    private fun drawLightOuterGlow(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val radiusPx = glowRadiusDp * density
        if (isUnifiedDock) {
            val dock = cachedDockView ?: return
            if (dock.visibility != View.VISIBLE || dock.width <= 0 || dock.height <= 0 || dock.alpha <= 0.02f) {
                return
            }
            val left = dock.left + dock.translationX
            val top = dock.top + dock.translationY
            val right = left + dock.width
            val bottom = top + dock.height
            val maxAlpha = (145 * dock.alpha).toInt().coerceIn(0, 255)
            if (dockTopCornerDp == 0f && dockBottomCornerDp == 0f) {
                EvoGlassHelper.drawEdgeWhiteOuterGlow(
                    canvas = canvas,
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    isTopEdge = isTopLayout,
                    radiusPx = radiusPx,
                    maxAlpha = maxAlpha
                )
            } else {
                val maxHalf = minOf(dock.width, dock.height) * 0.5f
                val topPx = if (dockTopCornerDp >= 900f) maxHalf else (dockTopCornerDp * density).coerceAtMost(maxHalf)
                val bottomPx = if (dockBottomCornerDp >= 900f) maxHalf else (dockBottomCornerDp * density).coerceAtMost(maxHalf)
                EvoGlassHelper.drawRoundedWhiteOuterGlow(
                    canvas = canvas,
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    topCornerPx = topPx,
                    bottomCornerPx = bottomPx,
                    radiusPx = radiusPx,
                    maxAlpha = maxAlpha
                )
            }
            return
        }

        val pills = listOfNotNull(cachedTabsPill, cachedOmniboxPill, cachedMenuPill, cachedExpandedNav)
        for (pill in pills) {
            if (pill.visibility != View.VISIBLE || pill.width <= 0 || pill.height <= 0 || pill.alpha <= 0.02f) {
                continue
            }
            var offsetX = 0f
            var offsetY = 0f
            var cur: View? = pill
            while (cur != null && cur !== this) {
                offsetX += cur.left + cur.translationX
                offsetY += cur.top + cur.translationY
                cur = cur.parent as? View
            }

            val backdrop = pill as? FrostedBackdropView
            val hasMorph = backdrop?.copyMorphHitRect(morphRect) == true
            val pLeft = offsetX + if (hasMorph) morphRect.left.toFloat() else 0f
            val pTop = offsetY + if (hasMorph) morphRect.top.toFloat() else 0f
            val pW = if (hasMorph) morphRect.width().toFloat() else pill.width.toFloat()
            val pH = if (hasMorph) morphRect.height().toFloat() else pill.height.toFloat()
            if (pW <= 0f || pH <= 0f) continue

            val cornerPx = if (hasMorph && backdrop != null) {
                backdrop.activeMorphCornerRadiusPx().coerceIn(0f, minOf(pW, pH) * 0.5f)
            } else {
                minOf(pW, pH) * 0.5f
            }
            val maxAlpha = (145 * pill.alpha).toInt().coerceIn(0, 255)
            EvoGlassHelper.drawRoundedWhiteOuterGlow(
                canvas = canvas,
                left = pLeft,
                top = pTop,
                right = pLeft + pW,
                bottom = pTop + pH,
                topCornerPx = cornerPx,
                bottomCornerPx = cornerPx,
                radiusPx = radiusPx,
                maxAlpha = maxAlpha
            )
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            lastDownRawY = ev.rawY
        }
        if (isDragInterceptActive) {
            return true
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isDragInterceptActive) {
            onDragTouchEvent?.invoke(event)
            return true
        }
        return super.onTouchEvent(event)
    }
}
