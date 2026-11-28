package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils

/**
 * Static procedural multi-layer gradient wallpaper view for the Start Page and Live Preview.
 * Uses dithered linear + radial shaders only (no animations, no bitmap allocations).
 */
class AmbientWallpaperView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var presetId: String = AmbientPresetRegistry.DEFAULT_ID
    private var isDark: Boolean = true
    private var accentColor: Int = Color.parseColor("#0A84FF")

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val glowPrimaryPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val glowSecondaryPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private var shadersDirty = true

    fun setAmbientStyle(presetId: String, isDark: Boolean, accentColor: Int) {
        if (this.presetId == presetId &&
            this.isDark == isDark &&
            this.accentColor == accentColor &&
            !shadersDirty
        ) {
            return
        }
        this.presetId = presetId
        this.isDark = isDark
        this.accentColor = accentColor
        shadersDirty = true
        if (width > 0 && height > 0) {
            rebuildShaders(width.toFloat(), height.toFloat())
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            rebuildShaders(w.toFloat(), h.toFloat())
        }
    }

    private fun rebuildShaders(w: Float, h: Float) {
        shadersDirty = false
        val palette = AmbientPresetRegistry.findById(presetId).resolvePalette(isDark, accentColor)

        basePaint.shader = LinearGradient(
            0f,
            0f,
            w * 0.65f,
            h,
            intArrayOf(
                palette.baseTop,
                ColorUtils.blendARGB(palette.baseTop, palette.baseBottom, 0.55f),
                palette.baseBottom
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )

        val r1 = maxOf(w, h) * 0.72f
        val g1Center = ColorUtils.setAlphaComponent(palette.glowPrimary, palette.glowAlphaPrimary)
        val g1Mid = ColorUtils.setAlphaComponent(palette.glowPrimary, (palette.glowAlphaPrimary * 0.42f).toInt())
        glowPrimaryPaint.shader = RadialGradient(
            w * 0.22f,
            h * 0.16f,
            r1.coerceAtLeast(1f),
            intArrayOf(g1Center, g1Mid, Color.TRANSPARENT),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )

        val r2 = maxOf(w, h) * 0.64f
        val g2Center = ColorUtils.setAlphaComponent(palette.glowSecondary, palette.glowAlphaSecondary)
        val g2Mid = ColorUtils.setAlphaComponent(palette.glowSecondary, (palette.glowAlphaSecondary * 0.38f).toInt())
        glowSecondaryPaint.shader = RadialGradient(
            w * 0.84f,
            h * 0.76f,
            r2.coerceAtLeast(1f),
            intArrayOf(g2Center, g2Mid, Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (shadersDirty || basePaint.shader == null) {
            rebuildShaders(w, h)
        }
        canvas.drawRect(0f, 0f, w, h, basePaint)
        canvas.drawRect(0f, 0f, w, h, glowPrimaryPaint)
        canvas.drawRect(0f, 0f, w, h, glowSecondaryPaint)
    }
}
