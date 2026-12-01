package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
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
    private val tempRect = RectF()
    private var lastGlowSignature = 0L
    private var preDrawAttached = false

    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        if (lightOuterGlowEnabled && isShown) {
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
        syncPreDrawObserver()
        invalidate()
    }

    private fun syncPreDrawObserver() {
        val shouldAttach = isAttachedToWindow && lightOuterGlowEnabled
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

    private fun resolveChildViews() {
        if (cachedDockView == null) cachedDockView = findViewById(R.id.blurFlushBarSurface)
        if (cachedTabsPill == null) cachedTabsPill = findViewById(R.id.blurTabsPill)
        if (cachedOmniboxPill == null) cachedOmniboxPill = findViewById(R.id.blurOmniboxPill)
        if (cachedMenuPill == null) cachedMenuPill = findViewById(R.id.blurMenuPill)
        if (cachedExpandedNav == null) cachedExpandedNav = findViewById(R.id.blurExpandedNavRow)
    }

    private fun computeGlowSignature(): Long {
        resolveChildViews()
        var h = if (isUnifiedDock) 1L else 2L
        h = h * 31L + if (isTopLayout) 1L else 0L
        val views = if (isUnifiedDock) {
            listOfNotNull(cachedDockView)
        } else {
            listOfNotNull(cachedTabsPill, cachedOmniboxPill, cachedMenuPill, cachedExpandedNav)
        }
        for (v in views) {
            var cur: View? = v
            while (cur != null && cur !== this) {
                h = h * 31L + cur.visibility
                h = h * 31L + cur.left
                h = h * 31L + cur.top
                h = h * 31L + cur.width
                h = h * 31L + cur.height
                h = h * 31L + java.lang.Float.floatToIntBits(cur.translationX)
                h = h * 31L + java.lang.Float.floatToIntBits(cur.translationY)
                h = h * 31L + java.lang.Float.floatToIntBits(cur.scaleX)
                h = h * 31L + java.lang.Float.floatToIntBits(cur.scaleY)
                h = h * 31L + java.lang.Float.floatToIntBits(cur.alpha)
                cur = cur.parent as? View
            }
            val backdrop = v as? FrostedBackdropView
            if (backdrop != null && backdrop.copyMorphHitRect(morphRect)) {
                h = h * 31L + morphRect.left
                h = h * 31L + morphRect.top
                h = h * 31L + morphRect.right
                h = h * 31L + morphRect.bottom
                h = h * 31L + java.lang.Float.floatToIntBits(backdrop.activeMorphCornerRadiusPx())
            }
        }
        return h
    }

    private fun mapTargetToThis(target: View, outRect: RectF, outCornerPx: FloatArray): Float {
        if (target.visibility != View.VISIBLE || target.width <= 0 || target.height <= 0 || target.alpha <= 0.02f) {
            return 0f
        }
        val backdrop = target as? FrostedBackdropView
        val hasMorph = backdrop?.copyMorphHitRect(morphRect) == true
        if (hasMorph) {
            outRect.set(
                morphRect.left.toFloat(),
                morphRect.top.toFloat(),
                morphRect.right.toFloat(),
                morphRect.bottom.toFloat()
            )
        } else {
            outRect.set(0f, 0f, target.width.toFloat(), target.height.toFloat())
        }
        if (outRect.width() <= 0f || outRect.height() <= 0f) return 0f

        var cornerPx = if (hasMorph && backdrop != null) {
            backdrop.activeMorphCornerRadiusPx().coerceIn(0f, minOf(outRect.width(), outRect.height()) * 0.5f)
        } else {
            -1f
        }

        var effectiveAlpha = 1f
        var cur: View? = target
        while (cur != null && cur !== this) {
            if (cur.visibility != View.VISIBLE || cur.alpha <= 0.02f) {
                return 0f
            }
            effectiveAlpha *= cur.alpha
            val sx = cur.scaleX
            val sy = cur.scaleY
            if (sx != 1f || sy != 1f) {
                val px = cur.pivotX
                val py = cur.pivotY
                outRect.left = px + (outRect.left - px) * sx
                outRect.right = px + (outRect.right - px) * sx
                outRect.top = py + (outRect.top - py) * sy
                outRect.bottom = py + (outRect.bottom - py) * sy
                if (cornerPx > 0f) {
                    cornerPx *= minOf(sx, sy)
                }
            }
            outRect.offset(cur.left + cur.translationX, cur.top + cur.translationY)
            cur = cur.parent as? View
        }
        if (cur !== this) return 0f
        outCornerPx[0] = cornerPx
        return effectiveAlpha.coerceIn(0f, 1f)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (lightOuterGlowEnabled && width > 0 && height > 0) {
            lastGlowSignature = computeGlowSignature()
            drawLightOuterGlow(canvas)
        }
        super.dispatchDraw(canvas)
    }

    private fun drawLightOuterGlow(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val radiusPx = glowRadiusDp * density
        val cornerHolder = FloatArray(1)

        if (isUnifiedDock) {
            val dock = cachedDockView ?: return
            val effectiveAlpha = mapTargetToThis(dock, tempRect, cornerHolder)
            if (effectiveAlpha <= 0.02f) return

            val maxAlpha = (150 * effectiveAlpha).toInt().coerceIn(0, 255)
            val morphCornerPx = cornerHolder[0]
            if (morphCornerPx >= 0f) {
                EvoGlassHelper.drawRoundedWhiteOuterGlow(
                    canvas = canvas,
                    left = tempRect.left,
                    top = tempRect.top,
                    right = tempRect.right,
                    bottom = tempRect.bottom,
                    topCornerPx = morphCornerPx,
                    bottomCornerPx = morphCornerPx,
                    radiusPx = radiusPx,
                    maxAlpha = maxAlpha
                )
            } else if (dockTopCornerDp == 0f && dockBottomCornerDp == 0f) {
                EvoGlassHelper.drawEdgeWhiteOuterGlow(
                    canvas = canvas,
                    left = tempRect.left,
                    top = tempRect.top,
                    right = tempRect.right,
                    bottom = tempRect.bottom,
                    isTopEdge = isTopLayout,
                    radiusPx = radiusPx,
                    maxAlpha = maxAlpha
                )
            } else {
                val maxHalf = minOf(tempRect.width(), tempRect.height()) * 0.5f
                val topPx = if (dockTopCornerDp >= 900f) maxHalf else (dockTopCornerDp * density).coerceAtMost(maxHalf)
                val bottomPx = if (dockBottomCornerDp >= 900f) maxHalf else (dockBottomCornerDp * density).coerceAtMost(maxHalf)
                EvoGlassHelper.drawRoundedWhiteOuterGlow(
                    canvas = canvas,
                    left = tempRect.left,
                    top = tempRect.top,
                    right = tempRect.right,
                    bottom = tempRect.bottom,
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
            val effectiveAlpha = mapTargetToThis(pill, tempRect, cornerHolder)
            if (effectiveAlpha <= 0.02f) continue

            val morphCornerPx = cornerHolder[0]
            val cornerPx = if (morphCornerPx >= 0f) {
                morphCornerPx
            } else {
                minOf(tempRect.width(), tempRect.height()) * 0.5f
            }
            val maxAlpha = (150 * effectiveAlpha).toInt().coerceIn(0, 255)
            EvoGlassHelper.drawRoundedWhiteOuterGlow(
                canvas = canvas,
                left = tempRect.left,
                top = tempRect.top,
                right = tempRect.right,
                bottom = tempRect.bottom,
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
