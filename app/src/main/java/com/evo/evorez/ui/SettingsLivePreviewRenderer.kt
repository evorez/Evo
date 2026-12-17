package com.evo.evorez.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.graphics.ColorUtils
import com.evo.evorez.PrefsManager
import com.evo.evorez.R
import com.evo.evorez.databinding.LayoutToolbarPreviewCardBinding
import kotlin.math.roundToInt

/**
 * Shared live preview renderer for Appearance & Themes and Address Bar settings screens.
 * Reflects Theme, Accent, Surface Style (Evo Blur / Opaque), Tint (in both Blur & Opaque),
 * Real-time Blur Transparency, Glow, Bar Layout, Bar Style, Swap Tabs/Menu, Group Tab Bar,
 * 3-Dots Toolbar Labels, and App Font.
 */
object SettingsLivePreviewRenderer {

    fun render(
        context: Context,
        prefs: PrefsManager,
        preview: LayoutToolbarPreviewCardBinding,
        theme: SettingsDesign.Theme,
        animated: Boolean = false,
        showExtraWidgets: Boolean = true,
        badgeOverride: String? = null
    ) {
        val density = context.resources.displayMetrics.density
        val isNight = theme.isNight
        val accentColor = EvoThemeTokens.accentColor(prefs.accentTheme, isNight, adaptiveDarkShift = false)
        val layout = prefs.browserBarLayout
        val barStyle = prefs.barStyle
        val isDock = barStyle == PrefsManager.BarStyle.DOCK
        val isTop = layout == PrefsManager.BrowserBarLayout.TOP
        val isTwoRow = layout == PrefsManager.BrowserBarLayout.BOTTOM
        val isGlass = prefs.globalSurfaceStyle.isBlurLike() && !prefs.liteModeEnabled
        val useAccentTint = prefs.glassTintMode == PrefsManager.GlassTintMode.ACCENT
        val glowEnabled = prefs.opaqueRimGlowEnabled

        if (animated) {
            val transition = AutoTransition().apply {
                duration = 210L
                interpolator = DecelerateInterpolator()
            }
            TransitionManager.beginDelayedTransition(preview.previewDeviceFrame, transition)
        }

        // Badge + header
        preview.tvPreviewHeader.setTextColor(theme.secondaryText)
        FontManager.applyTextStyle(preview.tvPreviewHeader, context, weight = 500)

        preview.tvPreviewModeBadge.text = badgeOverride ?: buildString {
            append(if (isGlass) "Evo Blur ${prefs.evoBlurTransparency}%" else context.getString(R.string.tab_bar_bg_opaque))
            if (useAccentTint) append(" · Tint")
            if (glowEnabled) append(" · Glow")
        }
        preview.tvPreviewModeBadge.setTextColor(accentColor)
        preview.tvPreviewModeBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(ColorUtils.setAlphaComponent(accentColor, if (isNight) 38 else 24))
        }
        FontManager.applyTextStyle(preview.tvPreviewModeBadge, context, weight = 600)

        // Ambient wallpaper backdrop so Evo Blur transparency + Opaque tint read immediately
        val frameBgTop = if (isNight) Color.parseColor("#111319") else Color.parseColor("#E6EAF2")
        val frameBgMid = ColorUtils.blendARGB(frameBgTop, accentColor, if (isNight) 0.16f else 0.10f)
        val frameBgBot = if (isNight) Color.parseColor("#0A0B0F") else Color.parseColor("#F5F7FA")
        preview.previewAmbientBackdrop.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(frameBgTop, frameBgMid, frameBgBot)
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * density
        }
        preview.previewDeviceFrame.clipToOutline = true
        preview.previewDeviceFrame.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, 16f * density)
            }
        }

        // Mock webpage elements positioned behind the bar
        preview.previewMockWebpageContent.gravity = if (isTop) Gravity.BOTTOM else Gravity.TOP
        preview.previewMockWebpageContent.setPadding(
            (16f * density).roundToInt(),
            if (isTop) (6f * density).roundToInt() else (14f * density).roundToInt(),
            (16f * density).roundToInt(),
            if (isTop) (14f * density).roundToInt() else (6f * density).roundToInt()
        )
        preview.previewMockPageChip.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(ColorUtils.setAlphaComponent(accentColor, 175))
        }
        val lineTint = if (isNight) Color.argb(56, 255, 255, 255) else Color.argb(38, 0, 0, 0)
        preview.previewMockPageLine1.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(lineTint)
        }
        preview.previewMockPageCard.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 12f * density
            setColor(
                ColorUtils.blendARGB(
                    if (isNight) Color.parseColor("#1D212B") else Color.WHITE,
                    accentColor,
                    if (isNight) 0.22f else 0.14f
                )
            )
            setStroke((0.8f * density).roundToInt().coerceAtLeast(1), lineTint)
        }

        // Gesture handles
        val handleColor = if (isNight) Color.WHITE else Color.parseColor("#1C1C1E")
        listOf(preview.previewDockGestureBar, preview.previewFloatingGestureBar).forEach { bar ->
            bar.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(handleColor)
            }
        }

        // Swap Tabs & 3-Dots Menu positions
        val swapped = prefs.swapTabsAndMenu
        val leftChip = if (swapped) preview.previewMenuChipBg else preview.previewTabsChipBg
        val rightChip = if (swapped) preview.previewTabsChipBg else preview.previewMenuChipBg
        // M45: tabs & 3-dots sit OUTSIDE the pill as separate bubble chips (real bar parity).
        val chromeRow = preview.previewChromeRow
        if (chromeRow.getChildAt(0) !== leftChip) {
            (leftChip.parent as? ViewGroup)?.removeView(leftChip)
            (rightChip.parent as? ViewGroup)?.removeView(rightChip)
            (leftChip.layoutParams as? LinearLayout.LayoutParams)?.let { lpChip ->
                lpChip.marginStart = 0
                lpChip.marginEnd = (5f * density).roundToInt()
                leftChip.layoutParams = lpChip
            }
            (rightChip.layoutParams as? LinearLayout.LayoutParams)?.let { lpChip ->
                lpChip.marginStart = (5f * density).roundToInt()
                lpChip.marginEnd = 0
                rightChip.layoutParams = lpChip
            }
            chromeRow.addView(leftChip, 0)
            chromeRow.addView(rightChip)
        }

        // M45: preview follows the Address bar size slider.
        val previewBarScale = prefs.elementSizeScalePercent / 100f
        preview.previewAddressRow.layoutParams?.let { lpRow ->
            val h = (34f * density * previewBarScale).roundToInt().coerceAtLeast(1)
            if (lpRow.height != h) {
                lpRow.height = h
                preview.previewAddressRow.layoutParams = lpRow
            }
        }
        listOf(
            preview.previewTabsChipBg, preview.previewShareChipBg,
            preview.previewReloadChipBg, preview.previewMenuChipBg
        ).forEach { chip ->
            chip.layoutParams?.let { lp ->
                val s = (30f * density * previewBarScale).roundToInt().coerceAtLeast(1)
                if (lp.width != s || lp.height != s) {
                    lp.width = s
                    lp.height = s
                    chip.layoutParams = lp
                }
            }
        }
        val navFirst = if (swapped) preview.previewNavMenuItem else preview.previewNavTabsItem
        val navLast = if (swapped) preview.previewNavTabsItem else preview.previewNavMenuItem
        if (preview.previewNavRow.getChildAt(0) !== navFirst) {
            preview.previewNavRow.removeView(preview.previewNavTabsItem)
            preview.previewNavRow.removeView(preview.previewNavMenuItem)
            preview.previewNavRow.addView(navFirst, 0)
            preview.previewNavRow.addView(navLast)
        }

        preview.previewNavRow.visibility = if (isTwoRow) View.VISIBLE else View.GONE
        preview.previewDockGestureBar.visibility = if (isDock && !isTop) View.VISIBLE else View.GONE
        preview.previewFloatingGestureBar.visibility = if (!isDock && !isTop) View.VISIBLE else View.GONE

        val frameLp = preview.previewDeviceFrame.layoutParams
        val targetFrameH = if (isTwoRow) (156f * density).roundToInt() else (132f * density).roundToInt()
        if (frameLp.height != targetFrameH) {
            frameLp.height = targetFrameH
            preview.previewDeviceFrame.layoutParams = frameLp
        }

        // Container position (Dock vs Floating, Top vs Bottom)
        val lp = preview.previewToolbarContainer.layoutParams as FrameLayout.LayoutParams
        if (isDock) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.marginStart = 0
            lp.marginEnd = 0
            lp.gravity = (if (isTop) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
            lp.topMargin = 0
            lp.bottomMargin = 0
        } else {
            val hMargin = (14f * density).roundToInt()
            val vMargin = (12f * density).roundToInt()
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.marginStart = hMargin
            lp.marginEnd = hMargin
            lp.gravity = (if (isTop) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
            lp.topMargin = if (isTop) vMargin else 0
            lp.bottomMargin = if (isTop) 0 else vMargin
        }
        preview.previewToolbarContainer.layoutParams = lp

        // Compute Address Bar surface drawable
        val glassPalette = if (isGlass) EvoThemeTokens.glassSurface(context, prefs, isNight) else null
        val topCornerDp = when {
            !isDock -> if (isTwoRow) 22f else 999f
            isTop -> 0f
            else -> 18f
        }
        val bottomCornerDp = when {
            !isDock -> if (isTwoRow) 22f else 999f
            isTop -> 18f
            else -> 0f
        }

        val previewSurface = if (!isGlass) {
            val baseOpaque = if (isNight) Color.BLACK else Color.WHITE
            val opaqueFill = if (useAccentTint) {
                EvoThemeTokens.tintedOpaqueFill(baseOpaque, accentColor, isNight)
            } else {
                baseOpaque
            }
            if (useAccentTint && !glowEnabled) {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    val topPx = if (topCornerDp >= 900f) 999f else topCornerDp * density
                    val botPx = if (bottomCornerDp >= 900f) 999f else bottomCornerDp * density
                    cornerRadii = floatArrayOf(topPx, topPx, topPx, topPx, botPx, botPx, botPx, botPx)
                    setColor(opaqueFill)
                    setStroke(
                        (0.9f * density).roundToInt().coerceAtLeast(1),
                        EvoThemeTokens.tintedOpaqueStroke(accentColor, isNight)
                    )
                }
            } else {
                EvoGlassHelper.makeOpaqueInnerGlowDrawable(
                    density = density,
                    fillColor = opaqueFill,
                    isDark = isNight,
                    isIncognito = false,
                    topCornerDp = topCornerDp,
                    bottomCornerDp = bottomCornerDp,
                    innerGlowEnabled = glowEnabled
                )
            }
        } else {
            val alpha = EvoThemeTokens.blurTintAlpha(prefs)
            val neutralBase = if (isNight) Color.rgb(22, 22, 28) else Color.rgb(255, 255, 255)
            val tintedRgb = if (useAccentTint) {
                ColorUtils.blendARGB(neutralBase, accentColor, if (isNight) 0.34f else 0.24f)
            } else {
                neutralBase
            }
            val barFill = ColorUtils.setAlphaComponent(tintedRgb, alpha)
            val barStroke = when {
                glowEnabled && isNight -> Color.argb(150, 255, 255, 255)
                glowEnabled -> Color.argb(235, 255, 255, 255)
                useAccentTint -> EvoThemeTokens.tintedOpaqueStroke(accentColor, isNight)
                else -> glassPalette?.rimColor ?: theme.strokeColor
            }
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                if (isDock) {
                    val r = 18f * density
                    cornerRadii = if (isTop) {
                        floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
                    } else {
                        floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                    }
                } else {
                    cornerRadius = if (isTwoRow) 22f * density else 999f
                }
                setColor(barFill)
                setStroke(
                    ((if (glowEnabled) 1.25f else 0.85f) * density).roundToInt().coerceAtLeast(1),
                    barStroke
                )
            }
        }

        preview.previewToolbarSurface.background = previewSurface
        preview.previewToolbarSurface.clipToOutline = true
        preview.previewToolbarSurface.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val w = view.width
                val h = view.height
                if (w <= 0 || h <= 0) return
                if (!isDock) {
                    val radiusPx = if (isTwoRow) 22f * density else minOf(w, h) / 2f
                    outline.setRoundRect(0, 0, w, h, radiusPx)
                } else {
                    val r = (18f * density).roundToInt()
                    if (isTop) {
                        outline.setRoundRect(0, -r, w, h, r.toFloat())
                    } else {
                        outline.setRoundRect(0, 0, w, h + r, r.toFloat())
                    }
                }
            }
        }
        EvoGlassHelper.applySoftShadow(
            preview.previewToolbarContainer,
            if (glowEnabled && !isDock) (if (isNight) 6f else 8f) else 0f,
            isDark = isNight
        )

        // Bar foreground (always legible across tinted/neutral dark/light)
        val barTextColor = if (isNight) Color.WHITE else Color.parseColor("#111318")
        val chipBgColor = if (isNight) {
            Color.argb(if (useAccentTint) 36 else 26, 255, 255, 255)
        } else {
            Color.argb(if (useAccentTint) 24 else 16, 0, 0, 0)
        }
        listOf(
            preview.previewTabsChipBg,
            preview.previewShareChipBg,
            preview.previewReloadChipBg,
            preview.previewMenuChipBg
        ).forEach { chip ->
            chip.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(chipBgColor)
            }
        }

        preview.previewTabsCount.setTextColor(barTextColor)
        preview.previewUrlText.setTextColor(if (isGlass) accentColor else barTextColor)
        FontManager.applyTextStyle(preview.previewTabsCount, context, weight = 700)
        FontManager.applyTextStyle(preview.previewUrlText, context, weight = 400)
        listOf(
            preview.previewTabsIcon,
            preview.previewShareIcon,
            preview.previewSearchIcon,
            preview.previewReloadIcon,
            preview.previewMenuIcon,
            preview.previewNavTabsIcon,
            preview.previewNavForwardIcon,
            preview.previewNavHomeIcon,
            preview.previewNavMenuIcon
        ).forEach { iv ->
            iv.imageTintList = ColorStateList.valueOf(barTextColor)
        }

        // Extra widgets: Group Tab Bar strip + 3-Dots Toolbar preview
        if (showExtraWidgets) {
            renderExtraWidgets(
                context = context,
                prefs = prefs,
                preview = preview,
                isNight = isNight,
                isTop = isTop,
                isTwoRow = isTwoRow,
                isDock = isDock,
                isGlass = isGlass,
                useAccentTint = useAccentTint,
                glowEnabled = glowEnabled,
                accentColor = accentColor,
                barTextColor = barTextColor,
                density = density
            )
        } else {
            preview.previewTabStrip.visibility = View.GONE
            preview.previewThreeDotsMini.visibility = View.GONE
        }
    }

    private fun renderExtraWidgets(
        context: Context,
        prefs: PrefsManager,
        preview: LayoutToolbarPreviewCardBinding,
        isNight: Boolean,
        isTop: Boolean,
        isTwoRow: Boolean,
        isDock: Boolean,
        isGlass: Boolean,
        useAccentTint: Boolean,
        glowEnabled: Boolean,
        accentColor: Int,
        barTextColor: Int,
        density: Float
    ) {
        val basePillColor = when {
            isGlass -> {
                val base = if (isNight) Color.rgb(22, 22, 28) else Color.WHITE
                val rgb = if (useAccentTint) ColorUtils.blendARGB(base, accentColor, 0.28f) else base
                ColorUtils.setAlphaComponent(rgb, EvoThemeTokens.blurTintAlpha(prefs).coerceAtLeast(52))
            }
            useAccentTint -> EvoThemeTokens.tintedOpaqueFill(
                if (isNight) Color.BLACK else Color.WHITE,
                accentColor,
                isNight
            )
            else -> if (isNight) Color.parseColor("#181A20") else Color.WHITE
        }
        val pillStroke = if (glowEnabled) {
            if (isNight) Color.argb(120, 255, 255, 255) else Color.argb(210, 255, 255, 255)
        } else if (isNight) {
            Color.argb(38, 255, 255, 255)
        } else {
            Color.argb(32, 0, 0, 0)
        }

        // 1. Mini Group Tab Bar placement + loading ring style
        preview.previewTabStrip.visibility = View.VISIBLE
        val placement = prefs.tabBarPlacement
        val isVertical = placement == PrefsManager.TabBarPlacement.LEFT_VERTICAL ||
            placement == PrefsManager.TabBarPlacement.RIGHT_VERTICAL
        preview.previewTabStrip.orientation = if (isVertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        val tabLp = preview.previewTabStrip.layoutParams as FrameLayout.LayoutParams
        val m = (10f * density).roundToInt()
        val barClearancePx = ((if (isTwoRow) 94f else if (isDock) 58f else 66f) * density).roundToInt()
        tabLp.setMargins(m, m, m, m)
        when (placement) {
            PrefsManager.TabBarPlacement.TOP_HORIZONTAL -> {
                tabLp.gravity = Gravity.TOP or Gravity.START
                tabLp.topMargin = if (isTop) barClearancePx else m
            }
            PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL -> {
                tabLp.gravity = Gravity.BOTTOM or Gravity.START
                tabLp.bottomMargin = if (!isTop) barClearancePx else m
            }
            PrefsManager.TabBarPlacement.LEFT_VERTICAL -> {
                tabLp.gravity = (if (isTop) Gravity.BOTTOM else Gravity.TOP) or Gravity.START
            }
            PrefsManager.TabBarPlacement.RIGHT_VERTICAL -> {
                tabLp.gravity = (if (isTop) Gravity.BOTTOM else Gravity.TOP) or Gravity.END
            }
        }
        preview.previewTabStrip.layoutParams = tabLp
        preview.previewTabStrip.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(basePillColor)
            setStroke((0.8f * density).roundToInt().coerceAtLeast(1), pillStroke)
        }

        val isRainbow = prefs.tabBarProgressStyle == PrefsManager.TabBarProgressStyle.RAINBOW
        preview.previewTabRing.background = if (isRainbow) {
            GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#FF3B30"),
                    Color.parseColor("#FFCC00"),
                    Color.parseColor("#34C759"),
                    Color.parseColor("#0A84FF"),
                    Color.parseColor("#AF52DE")
                )
            ).apply {
                shape = GradientDrawable.OVAL
            }
        } else {
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(accentColor)
            }
        }
        preview.previewTabDot1.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (isNight) Color.parseColor("#242834") else Color.WHITE)
        }
        preview.previewTabDot2.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (isNight) Color.argb(90, 255, 255, 255) else Color.argb(70, 0, 0, 0))
        }

        // 2. Mini 3-Dots Toolbar preview (reflects Show 3-dots toolbar labels)
        preview.previewThreeDotsMini.visibility = View.VISIBLE
        val threeDotsLp = preview.previewThreeDotsMini.layoutParams as FrameLayout.LayoutParams
        threeDotsLp.gravity = if (isTop) Gravity.BOTTOM or Gravity.END else Gravity.TOP or Gravity.END
        threeDotsLp.topMargin = if (isTop) 0 else (10f * density).roundToInt()
        threeDotsLp.bottomMargin = if (isTop) (10f * density).roundToInt() else 0
        threeDotsLp.marginEnd = if (placement == PrefsManager.TabBarPlacement.RIGHT_VERTICAL) {
            (40f * density).roundToInt()
        } else {
            (12f * density).roundToInt()
        }
        preview.previewThreeDotsMini.layoutParams = threeDotsLp
        preview.previewThreeDotsMini.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 11f * density
            setColor(basePillColor)
            setStroke((0.8f * density).roundToInt().coerceAtLeast(1), pillStroke)
        }
        preview.previewThreeDotsIcon1.imageTintList = ColorStateList.valueOf(barTextColor)
        preview.previewThreeDotsIcon2.imageTintList = ColorStateList.valueOf(barTextColor)
        val showLabels = prefs.showMenuSheetLabels
        val labelVis = if (showLabels) View.VISIBLE else View.GONE
        listOf(preview.previewThreeDotsLabel1, preview.previewThreeDotsLabel2).forEach { tv ->
            tv.visibility = labelVis
            tv.setTextColor(barTextColor)
            FontManager.applyTextStyle(tv, context, weight = 500)
        }
    }
}
