package com.evo.evorez.ui

import android.app.ActivityManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.webkit.WebView
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import com.evo.evorez.PrefsManager
import com.evo.evorez.R
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
import eightbitlab.com.blurview.BlurTarget
import eightbitlab.com.blurview.BlurView

/**
 * Evo frosted glass surface helper backed by Dimezis BlurView.
 *
 * - API 31+ non-low-end devices: live 22dp BlurView backdrop blur with Light (~65% white) or
 *   Dark (~70% #1C1C1E) overlay tint, 0.5dp hairline border, soft shadow, and 20-28dp radius.
 * - API < 31 or low-RAM fallback: solid translucent surface with no blur.
 * - No gradients, no red glow, and WebView page rendering stays untouched.
 */
object EvoGlassHelper {

    val EMERALD_SECURITY: Int = Color.parseColor("#10B981")

    private const val BLUR_RADIUS_DP = 22f

    fun isLowRamDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return am?.isLowRamDevice == true
    }

    fun canUseRealBlur(context: Context, prefs: PrefsManager): Boolean {
        return prefs.glossyBlurEnabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !isLowRamDevice(context)
    }

    fun overlayColor(isDark: Boolean, isIncognito: Boolean = false): Int {
        return when {
            isIncognito -> Color.argb(184, 28, 22, 42)
            isDark -> Color.argb(179, 28, 28, 30)   // #1C1C1E ~70%
            else -> Color.argb(166, 255, 255, 255)    // White ~65%
        }
    }

    fun fallbackSolidTranslucentColor(isDark: Boolean, isIncognito: Boolean = false): Int {
        return when {
            isIncognito -> Color.argb(234, 26, 20, 40)
            isDark -> Color.argb(232, 28, 28, 30)   // #1C1C1E solid translucent fallback
            else -> Color.argb(232, 255, 255, 255)    // White solid translucent fallback
        }
    }

    fun hairlineStrokeColor(isDark: Boolean, accentColor: Int? = null, borderAlpha: Int = -1): Int {
        if (accentColor != null && borderAlpha >= 100) {
            return Color.argb(
                borderAlpha.coerceIn(0, 255),
                Color.red(accentColor),
                Color.green(accentColor),
                Color.blue(accentColor)
            )
        }
        return if (isDark) {
            Color.argb(if (borderAlpha >= 0) borderAlpha else 46, 255, 255, 255)
        } else {
            Color.argb(if (borderAlpha >= 0) borderAlpha else 30, 0, 0, 0)
        }
    }

    private fun cornerRadiiArray(
        cornerPx: Float,
        leftOnly: Boolean,
        topOnly: Boolean
    ): FloatArray? {
        return when {
            topOnly -> floatArrayOf(
                cornerPx, cornerPx, // top-left
                cornerPx, cornerPx, // top-right
                0f, 0f,             // bottom-right
                0f, 0f              // bottom-left
            )
            leftOnly -> floatArrayOf(
                cornerPx, cornerPx, // top-left
                0f, 0f,             // top-right
                0f, 0f,             // bottom-right
                cornerPx, cornerPx  // bottom-left
            )
            else -> null
        }
    }

    /**
     * Flat translucent rounded drawable with 0.5dp hairline border and zero gradients.
     */
    fun makeGlassSurface(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 24f,
        accentColor: Int? = null,
        borderAlpha: Int = -1,
        isIncognito: Boolean = false,
        fillOverride: Int? = null,
        leftCornersOnly: Boolean = false,
        topCornersOnly: Boolean = false
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val strokePx = (0.5f * density).toInt().coerceAtLeast(1)
        val fill = fillOverride ?: fallbackSolidTranslucentColor(isDark, isIncognito)
        val stroke = hairlineStrokeColor(isDark, accentColor, borderAlpha)
        val cornerPx = cornerDp * density

        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            val radii = cornerRadiiArray(cornerPx, leftCornersOnly, topCornersOnly)
            if (radii != null) {
                cornerRadii = radii
            } else {
                cornerRadius = cornerPx
            }
            setColor(fill)
            setStroke(strokePx, stroke)
        }
    }

    /**
     * Crisp grouped card drawable rendered inside a frosted BlurView menu sheet.
     */
    fun makeMenuGroupCard(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 20f,
        accentColor: Int? = null,
        borderAlpha: Int = -1,
        isIncognito: Boolean = false
    ): Drawable {
        val fill = when {
            isIncognito -> Color.argb(130, 44, 34, 66)
            isDark -> Color.argb(128, 44, 44, 46)
            else -> Color.argb(180, 255, 255, 255)
        }
        return makeGlassSurface(
            context = context,
            isDark = isDark,
            cornerDp = cornerDp,
            accentColor = accentColor,
            borderAlpha = borderAlpha,
            isIncognito = isIncognito,
            fillOverride = fill
        )
    }

    /**
     * Hairline border-only rounded outline for BlurView when live backdrop blur is active.
     */
    fun makeBlurOutlineDrawable(
        context: Context,
        isDark: Boolean,
        cornerDp: Float = 24f,
        accentColor: Int? = null,
        borderAlpha: Int = -1,
        leftCornersOnly: Boolean = false,
        topCornersOnly: Boolean = false
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val strokePx = (0.5f * density).toInt().coerceAtLeast(1)
        val stroke = hairlineStrokeColor(isDark, accentColor, borderAlpha)
        val cornerPx = cornerDp * density

        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            val radii = cornerRadiiArray(cornerPx, leftCornersOnly, topCornersOnly)
            if (radii != null) {
                cornerRadii = radii
            } else {
                cornerRadius = cornerPx
            }
            setColor(Color.TRANSPARENT)
            setStroke(strokePx, stroke)
        }
    }

    fun applySoftShadow(view: View, cornerElevationDp: Float = 3f) {
        val density = view.resources.displayMetrics.density
        view.elevation = cornerElevationDp * density
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.outlineAmbientShadowColor = Color.argb(26, 0, 0, 0)
            view.outlineSpotShadowColor = Color.argb(36, 0, 0, 0)
        }
    }

    /**
     * Configures a Dimezis BlurView against [target] with rounded clipping, 0.5dp hairline border,
     * soft shadow, and automatic solid translucent fallback when blur is disabled or unsupported.
     *
     * When [leftCornersOnly] is true, uses a RoundRect outline shifted past the right edge so that
     * top-left and bottom-left corners clip cleanly to [cornerDp] on all Android API levels while the
     * right edge stays flush.
     */
    fun applyBlurSurface(
        blurView: BlurView,
        target: BlurTarget,
        windowBackground: Drawable?,
        isDark: Boolean,
        cornerDp: Float = 24f,
        blurEnabled: Boolean,
        isIncognito: Boolean = false,
        accentColor: Int? = null,
        borderAlpha: Int = -1,
        shadowDp: Float = 3f,
        leftCornersOnly: Boolean = false,
        topCornersOnly: Boolean = false
    ) {
        val context = blurView.context
        if (blurEnabled) {
            val alreadySetup = blurView.getTag(R.id.tag_blur_initialized) == true
            if (!alreadySetup) {
                val facade = blurView.setupWith(target)
                    .setBlurRadius(BLUR_RADIUS_DP)
                    .setBlurAutoUpdate(true)
                if (windowBackground != null) {
                    facade.setFrameClearDrawable(windowBackground)
                }
                blurView.setTag(R.id.tag_blur_initialized, true)
            }
            blurView.setBlurEnabled(true)
            blurView.setBlurRadius(BLUR_RADIUS_DP)
            blurView.setOverlayColor(overlayColor(isDark, isIncognito))
            blurView.background = makeBlurOutlineDrawable(
                context = context,
                isDark = isDark,
                cornerDp = cornerDp,
                accentColor = accentColor,
                borderAlpha = borderAlpha,
                leftCornersOnly = leftCornersOnly,
                topCornersOnly = topCornersOnly
            )
        } else {
            blurView.setBlurEnabled(false)
            blurView.background = makeGlassSurface(
                context = context,
                isDark = isDark,
                cornerDp = cornerDp,
                accentColor = accentColor,
                borderAlpha = borderAlpha,
                isIncognito = isIncognito,
                leftCornersOnly = leftCornersOnly,
                topCornersOnly = topCornersOnly
            )
        }

        if (topCornersOnly && cornerDp > 0f) {
            val radiusPx = (cornerDp * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
            blurView.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setRoundRect(0, 0, view.width, view.height + radiusPx, radiusPx.toFloat())
                    }
                }
            }
        } else if (leftCornersOnly && cornerDp > 0f) {
            val radiusPx = (cornerDp * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
            blurView.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setRoundRect(0, 0, view.width + radiusPx, view.height, radiusPx.toFloat())
                    }
                }
            }
        } else {
            blurView.outlineProvider = ViewOutlineProvider.BACKGROUND
        }
        blurView.clipToOutline = true
        applySoftShadow(blurView, shadowDp)
    }

    /**
     * Recursively enforces Light/Dark text, icon, and hairline divider contrast regardless of
     * system theme overrides or Private mode so text never appears dark-on-dark.
     *
     * Views tagged with `"keep"` preserve their semantic/accent colors; views tagged with
     * `"secondary"` receive [secondaryText]; views tagged with `"divider"` receive [dividerColor].
     */
    fun applyTextAndIconTheme(
        root: View,
        primaryText: Int,
        secondaryText: Int,
        dividerColor: Int,
        skipIds: Set<Int> = emptySet()
    ) {
        if (root.id != View.NO_ID && root.id in skipIds) return
        if (root is WebView || root is ProgressBar || root is SeekBar ||
            root is SwitchCompat || root is MaterialSwitch || root is MaterialButtonToggleGroup
        ) {
            if (root is MaterialSwitch) {
                root.setTextColor(primaryText)
            }
            return
        }

        val tagStr = root.tag as? String
        if (tagStr == "keep") {
            if (root !is ViewGroup) return
        } else if (tagStr == "divider") {
            root.setBackgroundColor(dividerColor)
            return
        } else {
            when (root) {
                is EditText -> {
                    root.setTextColor(if (tagStr == "secondary") secondaryText else primaryText)
                    root.setHintTextColor(secondaryText)
                }
                is TextView -> {
                    root.setTextColor(if (tagStr == "secondary") secondaryText else primaryText)
                }
                is ImageView -> {
                    val tint = if (tagStr == "secondary") secondaryText else primaryText
                    root.imageTintList = ColorStateList.valueOf(tint)
                }
            }
        }

        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyTextAndIconTheme(root.getChildAt(i), primaryText, secondaryText, dividerColor, skipIds)
            }
        }
    }
}
