package com.evo.evorez.ui

import android.content.Context
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.View

/**
 * Safari-inspired frosted glassmorphism helper for Evo.
 *
 * - Uses native RenderEffect.createBlurEffect() on API 31+ (Android 12+) for real backdrop blur
 *   on wallpaper and underlying browser content when overlays/drawers are visible.
 * - Provides hardware-friendly multi-layer translucent Drawable fallbacks (deep black translucent base,
 *   subtle crimson reflection, soft white top highlight, and thin low-opacity border) for all Android
 *   versions (API 26+), without injecting CSS into WebView pages.
 */
object SafariGlassHelper {

    val EMERALD_SECURITY: Int = Color.parseColor("#10B981")
    val CRIMSON_REFLECTION: Int = Color.parseColor("#EF4444")

    fun applyBackdropBlur(view: View?, enabled: Boolean, radiusDp: Float = 16f) {
        if (view == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (enabled) {
                val radiusPx = (radiusDp * view.resources.displayMetrics.density).coerceIn(4f, 64f)
                view.setRenderEffect(
                    RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
                )
            } else {
                view.setRenderEffect(null)
            }
        }
    }

    /**
     * Builds a restrained Safari-style frosted glass surface:
     * 1. Deep black translucent base (or frosted light surface in Light mode)
     * 2. Subtle crimson specular reflection gradient (low opacity, no harsh red glow)
     * 3. Soft white top-edge highlight + thin low-opacity border
     */
    fun makeGlassSurface(
        context: Context,
        isDark: Boolean,
        cornerDp: Float,
        accentColor: Int? = null,
        baseAlpha: Int = if (isDark) 204 else 224,
        borderAlpha: Int = if (isDark) 36 else 28,
        crimsonReflection: Boolean = true,
        fillOverride: Int? = null
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val radiusPx = cornerDp * density

        val baseColor = fillOverride ?: if (isDark) {
            Color.argb(baseAlpha.coerceIn(90, 250), 10, 10, 14)
        } else {
            Color.argb(baseAlpha.coerceIn(160, 250), 250, 250, 253)
        }

        val baseLayer = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(baseColor)
        }

        val layers = mutableListOf<Drawable>(baseLayer)

        if (crimsonReflection) {
            val reflColor = accentColor ?: CRIMSON_REFLECTION
            val r = Color.red(reflColor)
            val g = Color.green(reflColor)
            val b = Color.blue(reflColor)
            val reflectionLayer = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.argb(if (isDark) 24 else 14, r, g, b),
                    Color.argb(if (isDark) 8 else 4, r, g, b),
                    Color.TRANSPARENT
                )
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
            }
            layers.add(reflectionLayer)
        }

        val strokeColor = if (accentColor != null && borderAlpha >= 100) {
            Color.argb(
                borderAlpha.coerceIn(0, 255),
                Color.red(accentColor),
                Color.green(accentColor),
                Color.blue(accentColor)
            )
        } else if (isDark) {
            Color.argb(borderAlpha.coerceIn(0, 255), 255, 255, 255)
        } else {
            Color.argb(borderAlpha.coerceIn(0, 255), 15, 23, 42)
        }

        val highlightLayer = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(if (isDark) 32 else 90, 255, 255, 255),
                Color.argb(if (isDark) 8 else 20, 255, 255, 255),
                Color.TRANSPARENT
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setStroke((0.85f * density).toInt().coerceAtLeast(1), strokeColor)
        }
        layers.add(highlightLayer)

        return LayerDrawable(layers.toTypedArray())
    }

    /**
     * Dock/toolbar glass surface with rounded top corners or flat edges + top hairline rim.
     */
    fun makeToolbarGlassSurface(
        context: Context,
        isDark: Boolean,
        isIncognito: Boolean = false
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val baseColor = when {
            isIncognito -> Color.argb(216, 16, 11, 26)
            isDark -> Color.argb(214, 11, 11, 15)
            else -> Color.argb(232, 245, 245, 249)
        }
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(baseColor)
        }
        val crimsonEdge = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.argb(if (isDark) 18 else 10, 239, 68, 68),
                Color.argb(if (isDark) 6 else 2, 255, 255, 255),
                Color.argb(if (isDark) 14 else 8, 239, 68, 68)
            )
        )
        val topSheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(if (isDark) 24 else 70, 255, 255, 255),
                Color.TRANSPARENT
            )
        ).apply {
            setSize(-1, (18 * density).toInt())
        }
        return LayerDrawable(arrayOf(base, crimsonEdge, topSheen))
    }
}
