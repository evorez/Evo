package com.arenalauncher.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * Lightweight precision micro-grid + crosshair HUD background for the
 * minimal techie Browser Homepage.
 */
class TechGridView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var accentColor: Int = Color.parseColor("#EF4444")
    private var darkMode: Boolean = true
    private var techEffectsEnabled: Boolean = true

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }

    private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val scanlinePaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }

    fun configure(accent: Int, isDark: Boolean, enabled: Boolean) {
        accentColor = accent
        darkMode = isDark
        techEffectsEnabled = enabled
        updateShader(width, height)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateShader(w, h)
    }

    private fun updateShader(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val r = Color.red(accentColor)
        val g = Color.green(accentColor)
        val b = Color.blue(accentColor)

        val centerColor = if (darkMode) {
            Color.argb(30, r, g, b)
        } else {
            Color.argb(22, r, g, b)
        }
        val midColor = if (darkMode) {
            Color.argb(10, r, g, b)
        } else {
            Color.argb(8, r, g, b)
        }
        glowPaint.shader = RadialGradient(
            w * 0.5f,
            h * 0.16f,
            maxOf(w, h) * 0.65f,
            intArrayOf(centerColor, midColor, Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val density = resources.displayMetrics.density
        val step = 28f * density
        val r = Color.red(accentColor)
        val g = Color.green(accentColor)
        val b = Color.blue(accentColor)

        // Subtle ambient tech glow only behind grid
        if (techEffectsEnabled) {
            canvas.drawRect(0f, 0f, w, h, glowPaint)
        }

        // Precision micro-grid lines
        gridPaint.color = if (darkMode) {
            Color.argb(24, r, g, b)
        } else {
            Color.argb(20, r, g, b)
        }

        var x = step * 0.5f
        var colIndex = 0
        while (x < w) {
            canvas.drawLine(x, 0f, x, h, gridPaint)
            x += step
            colIndex++
        }

        var y = step * 0.5f
        var rowIndex = 0
        while (y < h) {
            canvas.drawLine(0f, y, w, y, gridPaint)
            y += step
            rowIndex++
        }

        // Precision crosshairs every 3rd intersection
        crossPaint.color = if (darkMode) {
            Color.argb(72, r, g, b)
        } else {
            Color.argb(56, r, g, b)
        }
        val arm = 3.5f * density
        var gy = step * 0.5f
        var ry = 0
        while (gy < h) {
            if (ry % 3 == 1) {
                var gx = step * 0.5f
                var rx = 0
                while (gx < w) {
                    if (rx % 3 == 1) {
                        canvas.drawLine(gx - arm, gy, gx + arm, gy, crossPaint)
                        canvas.drawLine(gx, gy - arm, gx, gy + arm, crossPaint)
                    }
                    gx += step
                    rx++
                }
            }
            gy += step
            ry++
        }

        // Faint horizontal tech scanlines (very subtle, high-craft)
        scanlinePaint.color = if (darkMode) {
            Color.argb(10, 255, 255, 255)
        } else {
            Color.argb(8, 15, 23, 42)
        }
        val scanStep = 4f * density
        var sy = 0f
        while (sy < h) {
            canvas.drawLine(0f, sy, w, sy, scanlinePaint)
            sy += scanStep
        }
    }
}
