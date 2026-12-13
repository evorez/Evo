package com.evo.evorez.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import com.evo.evorez.PrefsManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
import kotlin.math.roundToInt

/**
 * Shared calm, lightweight Material 3 / Pixel / Nothing-inspired design tokens
 * and component stylers for Evo Browser Settings screens.
 */
object SettingsDesign {

    data class Theme(
        val isNight: Boolean,
        val accent: Int,
        val onAccent: Int,
        val accentTintBg: Int,
        val bgColor: Int,
        val surfaceColor: Int,
        val surfaceElevatedColor: Int,
        val selectorTrackColor: Int,
        val strokeColor: Int,
        val dividerColor: Int,
        val primaryText: Int,
        val secondaryText: Int,
        val mutedText: Int,
        val iconTint: Int
    )

    fun isNightUi(context: Context, prefs: PrefsManager): Boolean {
        if (prefs.specialEditionEnabled) return false
        return when (prefs.themeMode) {
            PrefsManager.ThemeMode.DARK -> true
            PrefsManager.ThemeMode.LIGHT -> false
            PrefsManager.ThemeMode.SYSTEM ->
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
        }
    }

    fun resolveTheme(context: Context, prefs: PrefsManager): Theme {
        val isNight = isNightUi(context, prefs)
        val accent = if (prefs.specialEditionEnabled) {
            EvoThemeTokens.SPECIAL_ACCENT
        } else {
            EvoThemeTokens.accentColor(prefs.accentTheme, isNight, adaptiveDarkShift = false)
        }
        val onAccent = if (ColorUtils.calculateLuminance(accent) > 0.55) Color.parseColor("#111318") else Color.WHITE
        val accentTintBg = ColorUtils.setAlphaComponent(accent, if (isNight) 38 else 26)
        return if (isNight) {
            Theme(
                isNight = true,
                accent = accent,
                onAccent = onAccent,
                accentTintBg = accentTintBg,
                bgColor = Color.BLACK,
                surfaceColor = Color.parseColor("#16181D"),
                surfaceElevatedColor = Color.parseColor("#252932"),
                selectorTrackColor = Color.parseColor("#1E2128"),
                strokeColor = Color.argb(20, 255, 255, 255),
                dividerColor = Color.argb(24, 255, 255, 255),
                primaryText = Color.parseColor("#F3F4F6"),
                secondaryText = Color.parseColor("#9CA1AC"),
                mutedText = Color.parseColor("#7D8390"),
                iconTint = Color.parseColor("#B9BFC9")
            )
        } else {
            Theme(
                isNight = false,
                accent = accent,
                onAccent = onAccent,
                accentTintBg = accentTintBg,
                bgColor = Color.WHITE,
                surfaceColor = Color.WHITE,
                surfaceElevatedColor = Color.WHITE,
                selectorTrackColor = Color.parseColor("#ECEEF2"),
                strokeColor = Color.argb(18, 17, 19, 24),
                dividerColor = Color.argb(20, 17, 19, 24),
                primaryText = Color.parseColor("#111318"),
                secondaryText = Color.parseColor("#5F646E"),
                mutedText = Color.parseColor("#787E8A"),
                iconTint = Color.parseColor("#4A4F59")
            )
        }
    }

    fun applyEdgeToEdgeInsets(
        root: View,
        topAppBar: View,
        scrollTarget: View,
        extraBottomDp: Float = 24f
    ) {
        val density = root.resources.displayMetrics.density
        val extraBottomPx = (extraBottomDp * density).roundToInt()
        val baseScrollPadLeft = scrollTarget.paddingLeft
        val baseScrollPadRight = scrollTarget.paddingRight
        val baseAppBarPadLeft = topAppBar.paddingLeft
        val baseAppBarPadRight = topAppBar.paddingRight
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            topAppBar.updatePadding(
                left = baseAppBarPadLeft + bars.left,
                top = bars.top,
                right = baseAppBarPadRight + bars.right
            )
            scrollTarget.updatePadding(
                left = baseScrollPadLeft + bars.left,
                right = baseScrollPadRight + bars.right,
                bottom = bars.bottom + extraBottomPx
            )
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    fun applyChrome(
        activity: Activity,
        root: View,
        topAppBar: View,
        titleView: TextView,
        backButton: ImageView?,
        theme: Theme
    ) {
        activity.window.decorView.setBackgroundColor(theme.bgColor)
        root.setBackgroundColor(theme.bgColor)
        topAppBar.setBackgroundColor(theme.bgColor)
        WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !theme.isNight
            isAppearanceLightNavigationBars = !theme.isNight
        }
        titleView.setTextColor(theme.primaryText)
        FontManager.applyTextStyle(titleView, activity, weight = 600)
        backButton?.imageTintList = ColorStateList.valueOf(theme.primaryText)
    }

    fun makeSectionContainer(context: Context, theme: Theme, cornerDp: Float = 18f): GradientDrawable {
        val density = context.resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerDp * density
            setColor(theme.surfaceColor)
            setStroke((0.6f * density).roundToInt().coerceAtLeast(1), theme.strokeColor)
        }
    }

    fun styleSectionLabel(label: TextView, theme: Theme) {
        val color = if (theme.accent == Color.WHITE && theme.isNight) {
            theme.secondaryText
        } else {
            theme.accent
        }
        label.setTextColor(color)
        FontManager.applyTextStyle(label, label.context, weight = 600)
    }

    fun styleSwitch(switchView: MaterialSwitch, theme: Theme) {
        switchView.setTextColor(theme.primaryText)
        val thumbChecked = theme.onAccent
        val thumbUnchecked = if (theme.isNight) Color.parseColor("#8E939E") else Color.parseColor("#737985")
        val trackChecked = theme.accent
        val trackUnchecked = if (theme.isNight) Color.parseColor("#2A2E38") else Color.parseColor("#DFE2E8")
        switchView.thumbTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(thumbChecked, thumbUnchecked)
        )
        switchView.trackTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(trackChecked, trackUnchecked)
        )
        switchView.trackDecorationTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Color.TRANSPARENT, theme.strokeColor)
        )
    }

    /**
     * Styles a MaterialButtonToggleGroup as a clean, compact pill selector
     * (soft track container + elevated active pill, no heavy outlined boxes).
     */
    fun stylePillToggleGroup(group: MaterialButtonToggleGroup, theme: Theme) {
        val density = group.resources.displayMetrics.density
        val padPx = (3f * density).roundToInt()
        group.setPadding(padPx, padPx, padPx, padPx)
        group.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 13f * density
            setColor(theme.selectorTrackColor)
        }

        val activeBg = if (theme.isNight) theme.surfaceElevatedColor else theme.surfaceElevatedColor
        val activeFg = if (theme.accent == Color.WHITE && theme.isNight) {
            Color.WHITE
        } else if (theme.accent == Color.BLACK || (theme.accent == Color.WHITE && !theme.isNight)) {
            theme.primaryText
        } else {
            theme.accent
        }
        val bgStates = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(activeBg, Color.TRANSPARENT)
        )
        val fgStates = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(activeFg, theme.secondaryText)
        )

        for (i in 0 until group.childCount) {
            val btn = group.getChildAt(i) as? MaterialButton ?: continue
            btn.strokeWidth = 0
            btn.strokeColor = ColorStateList.valueOf(Color.TRANSPARENT)
            btn.cornerRadius = (10f * density).roundToInt()
            btn.elevation = 0f
            btn.stateListAnimator = null
            btn.backgroundTintList = bgStates
            btn.setTextColor(fgStates)
            btn.rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(theme.primaryText, 18))
            FontManager.applyTextStyle(btn, btn.context, weight = if (btn.isChecked) 600 else 500)
        }
    }

    fun styleButtonOutlined(button: MaterialButton, theme: Theme, primaryAccent: Boolean = false) {
        val density = button.resources.displayMetrics.density
        button.strokeWidth = (1f * density).roundToInt().coerceAtLeast(1)
        button.strokeColor = ColorStateList.valueOf(theme.strokeColor)
        button.cornerRadius = (12f * density).roundToInt()
        button.setTextColor(if (primaryAccent) theme.accent else theme.secondaryText)
    }

    fun styleSeekBar(seekBar: SeekBar, theme: Theme) {
        val accentState = ColorStateList.valueOf(theme.accent)
        seekBar.progressTintList = accentState
        seekBar.thumbTintList = accentState
    }

    fun styleCircularSwatch(
        ringView: View,
        dotView: View,
        checkView: ImageView,
        labelView: TextView,
        swatchColor: Int,
        isSelected: Boolean,
        theme: Theme
    ) {
        val density = ringView.resources.displayMetrics.density
        val ringStroke = (2f * density).roundToInt().coerceAtLeast(1)
        val dotStroke = (1f * density).roundToInt().coerceAtLeast(1)

        ringView.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke(
                if (isSelected) ringStroke else 0,
                if (isSelected) swatchColor else Color.TRANSPARENT
            )
        }
        dotView.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(swatchColor)
            val needsBorder = ColorUtils.calculateLuminance(swatchColor) > 0.72 ||
                ColorUtils.calculateLuminance(swatchColor) < 0.05
            if (needsBorder) {
                setStroke(dotStroke, theme.dividerColor)
            }
        }
        checkView.visibility = if (isSelected) View.VISIBLE else View.GONE
        checkView.imageTintList = ColorStateList.valueOf(
            if (ColorUtils.calculateLuminance(swatchColor) > 0.55) Color.parseColor("#111318") else Color.WHITE
        )
        labelView.setTextColor(if (isSelected) theme.primaryText else theme.secondaryText)
        FontManager.applyTextStyle(labelView, labelView.context, weight = if (isSelected) 600 else 400)
    }

    fun applyHierarchy(
        root: View,
        theme: Theme,
        skipIds: Set<Int> = emptySet()
    ) {
        if (root.id != View.NO_ID && root.id in skipIds) return
        when (root) {
            is WebView, is ProgressBar -> return
            is SeekBar -> {
                styleSeekBar(root, theme)
                return
            }
            is MaterialSwitch -> {
                styleSwitch(root, theme)
                return
            }
            is MaterialButtonToggleGroup -> {
                stylePillToggleGroup(root, theme)
                return
            }
            is MaterialButton -> return
        }

        val tagStr = root.tag as? String
        when (tagStr) {
            "keep" -> {
                if (root !is ViewGroup) return
            }
            "divider" -> {
                root.setBackgroundColor(theme.dividerColor)
                return
            }
            "section_label" -> {
                if (root is TextView) styleSectionLabel(root, theme)
                return
            }
            "heading" -> {
                if (root is TextView) {
                    root.setTextColor(theme.primaryText)
                    FontManager.applyTextStyle(root, root.context, weight = 600)
                }
                return
            }
            "secondary" -> {
                when (root) {
                    is TextView -> root.setTextColor(theme.secondaryText)
                    is ImageView -> root.imageTintList = ColorStateList.valueOf(theme.mutedText)
                }
            }
            "icon" -> {
                if (root is ImageView) root.imageTintList = ColorStateList.valueOf(theme.iconTint)
            }
            else -> {
                when (root) {
                    is EditText -> {
                        root.setTextColor(theme.primaryText)
                        root.setHintTextColor(theme.mutedText)
                    }
                    is TextView -> root.setTextColor(theme.primaryText)
                    is ImageView -> root.imageTintList = ColorStateList.valueOf(theme.iconTint)
                }
            }
        }

        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyHierarchy(root.getChildAt(i), theme, skipIds)
            }
        }
    }
}
