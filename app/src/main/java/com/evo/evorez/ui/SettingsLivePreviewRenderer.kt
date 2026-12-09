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
            append(if (isGlass) "Evo Blur ${prefs.evoBlurTransparency}%" else "Opaque")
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
        if (preview.previewAddressRow.getChildAt(0) !== leftChip) {
            preview.previewAddressRow.removeView(preview.previewTabsChipBg)
            preview.previewAddressRow.removeView(preview.previewMenuChipBg)
            (leftChip.layoutParams as? LinearLayout.LayoutParams)?.let { lpChip ->
                lpChip.marginStart = 0
                lpChip.marginEnd = (4f * density).roundToInt()
                leftChip.layoutParams = lpChip
            }
            (rightChip.layoutParams as? LinearLayout.LayoutParams)?.let { lpChip ->
                lpChip.marginStart = 0
                lpChip.marginEnd = 0
                rightChip.layoutParams = lpChip
            }
            preview.previewAddressRow.addView(leftChip, 0)
            preview.previewAddressRow.addView(rightChip)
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

        // Proportional live chrome customization metrics
        val previewScale = 0.85f
        val addrHeightPx = (prefs.effectiveAddressBarHeightDp() * previewScale * density).roundToInt().coerceIn(
            (26f * density).roundToInt(),
            (54f * density).roundToInt()
        )
        val navHeightPx = (prefs.effectiveToolbarHeightDp() * 0.68f * density).roundToInt().coerceIn(
            (20f * density).roundToInt(),
            (46f * density).roundToInt()
        )
        val toolbarVPadPx = (prefs.effectiveToolbarVerticalPaddingDp() * 0.9f * density).roundToInt().coerceIn(0, (14f * density).roundToInt())
        val toolbarHPadPx = (prefs.effectiveToolbarHorizontalPaddingDp() * 0.85f * density).roundToInt().coerceIn(0, (24f * density).roundToInt())
        val addrHPadPx = (prefs.effectiveAddressBarHorizontalPaddingDp() * 0.8f * density).roundToInt().coerceIn(0, (20f * density).roundToInt())
        val elemGapPx = (prefs.effectiveAddressBarElementSpacingDp() * 0.85f * density).roundToInt().coerceIn(0, (14f * density).roundToInt())
        val navBtnGapPx = (prefs.effectiveToolbarButtonSpacingDp() * 0.6f * density).roundToInt().coerceIn(0, (14f * density).roundToInt())

        val frameLp = preview.previewDeviceFrame.layoutParams
        val extraPreviewH = ((addrHeightPx - (34f * density).roundToInt()).coerceAtLeast(0)) +
            (if (isTwoRow) (navHeightPx - (26f * density).roundToInt()).coerceAtLeast(0) else 0) +
            (toolbarVPadPx * 2)
        val targetFrameH = (if (isTwoRow) (156f * density).roundToInt() else (132f * density).roundToInt()) + extraPreviewH
        if (frameLp.height != targetFrameH) {
            frameLp.height = targetFrameH
            preview.previewDeviceFrame.layoutParams = frameLp
        }

        // Container position & width % (Dock vs Floating, Top vs Bottom)
        val lp = preview.previewToolbarContainer.layoutParams as FrameLayout.LayoutParams
        val widthFraction = (prefs.addressBarWidthPercent / 100f).coerceIn(0.65f, 1f)
        val availFrameW = preview.previewDeviceFrame.width.takeIf { it > 0 }
            ?: (context.resources.displayMetrics.widthPixels - (60f * density).roundToInt()).coerceAtLeast((220f * density).roundToInt())
        if (isDock) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.marginStart = 0
            lp.marginEnd = 0
            lp.gravity = (if (isTop) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
            lp.topMargin = 0
            lp.bottomMargin = 0
        } else {
            val vMargin = (12f * density).roundToInt()
            val maxFloatingW = (availFrameW - toolbarHPadPx * 2).coerceAtLeast((160f * density).roundToInt())
            if (widthFraction >= 0.999f) {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                lp.marginStart = toolbarHPadPx
                lp.marginEnd = toolbarHPadPx
            } else {
                lp.width = (maxFloatingW * widthFraction).roundToInt().coerceAtLeast((150f * density).roundToInt())
                lp.marginStart = 0
                lp.marginEnd = 0
            }
            lp.gravity = (if (isTop) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
            lp.topMargin = if (isTop) vMargin else 0
            lp.bottomMargin = if (isTop) 0 else vMargin
        }
        preview.previewToolbarContainer.layoutParams = lp

        // Apply address bar & toolbar paddings, heights, element spacing
        val surfaceHPad = if (isDock) maxOf((4f * density).roundToInt(), toolbarHPadPx / 2) else (4f * density).roundToInt() + (addrHPadPx / 2)
        val surfaceVPad = (2f * density).roundToInt() + toolbarVPadPx
        preview.previewToolbarSurface.setPadding(surfaceHPad, surfaceVPad, surfaceHPad, surfaceVPad)

        (preview.previewAddressRow.layoutParams as? LinearLayout.LayoutParams)?.let { addrLp ->
            val targetAddrW = if (isDock && widthFraction < 0.999f) {
                ((availFrameW - surfaceHPad * 2) * widthFraction).roundToInt().coerceAtLeast((150f * density).roundToInt())
            } else {
                ViewGroup.LayoutParams.MATCH_PARENT
            }
            if (addrLp.height != addrHeightPx || addrLp.width != targetAddrW) {
                addrLp.height = addrHeightPx
                addrLp.width = targetAddrW
                preview.previewAddressRow.layoutParams = addrLp
            }
        }
        preview.previewAddressRow.setPadding(addrHPadPx / 2, 0, addrHPadPx / 2, 0)

        (preview.previewNavRow.layoutParams as? LinearLayout.LayoutParams)?.let { navLp ->
            if (navLp.height != navHeightPx) {
                navLp.height = navHeightPx
                preview.previewNavRow.layoutParams = navLp
            }
        }

        // Apply icon sizes & chip backgrounds in preview
        fun previewIconPx(dp: Float): Int =
            (dp * 0.82f * density).roundToInt().coerceIn((10f * density).roundToInt(), (28f * density).roundToInt())
        fun previewChipPx(iconPx: Int): Int =
            maxOf((22f * density).roundToInt(), iconPx + (9f * density).roundToInt()).coerceAtMost((addrHeightPx - (2f * density).roundToInt()).coerceAtLeast((20f * density).roundToInt()))

        val tabsIconPx = previewIconPx(prefs.effectiveTabsIconDp())
        val shareIconPx = previewIconPx(prefs.effectiveShareIconDp())
        val reloadIconPx = previewIconPx(prefs.effectiveReloadIconDp())
        val menuIconPx = previewIconPx(prefs.effectiveMenuIconDp())
        val lockIconPx = previewIconPx(prefs.effectiveLockIconDp())
        val navIconPx = (prefs.effectiveNavIconDp() * 0.72f * density).roundToInt().coerceIn((10f * density).roundToInt(), (24f * density).roundToInt())

        fun setViewBox(v: View, w: Int, h: Int = w) {
            val vLp = v.layoutParams ?: return
            if (vLp.width != w || vLp.height != h) {
                vLp.width = w
                vLp.height = h
                v.layoutParams = vLp
            }
        }
        setViewBox(preview.previewTabsIcon, tabsIconPx)
        setViewBox(preview.previewShareIcon, shareIconPx)
        setViewBox(preview.previewReloadIcon, reloadIconPx)
        setViewBox(preview.previewMenuIcon, menuIconPx)
        setViewBox(preview.previewSearchIcon, lockIconPx)
        setViewBox(preview.previewTabsChipBg, previewChipPx(tabsIconPx))
        setViewBox(preview.previewShareChipBg, previewChipPx(shareIconPx))
        setViewBox(preview.previewReloadChipBg, previewChipPx(reloadIconPx))
        setViewBox(preview.previewMenuChipBg, previewChipPx(menuIconPx))
        preview.previewTabsCount.setTextSize(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            (prefs.effectiveTabsIconDp() * 0.42f).coerceIn(6.5f, 11.5f)
        )
        preview.previewUrlText.setTextSize(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            (prefs.effectiveUrlTextSizeSp() * 0.88f).coerceIn(8.5f, 17.5f)
        )

        listOf(
            preview.previewNavTabsIcon,
            preview.previewNavForwardIcon,
            preview.previewNavHomeIcon,
            preview.previewNavMenuIcon
        ).forEach { iv -> setViewBox(iv, navIconPx) }

        listOf(
            preview.previewNavTabsItem,
            preview.previewNavForwardItem,
            preview.previewNavHomeItem,
            preview.previewNavMenuItem
        ).forEach { navItem ->
            (navItem.layoutParams as? LinearLayout.LayoutParams)?.let { itemLp ->
                val halfGap = navBtnGapPx / 2
                if (itemLp.marginStart != halfGap || itemLp.marginEnd != halfGap) {
                    itemLp.marginStart = halfGap
                    itemLp.marginEnd = halfGap
                    navItem.layoutParams = itemLp
                }
            }
        }

        // Apply element spacing inside previewAddressRow
        val baseChipGap = (2f * density).roundToInt() + elemGapPx
        (preview.previewShareChipBg.layoutParams as? LinearLayout.LayoutParams)?.let { mlp ->
            mlp.marginStart = baseChipGap
            mlp.marginEnd = baseChipGap
            preview.previewShareChipBg.layoutParams = mlp
        }
        (preview.previewReloadChipBg.layoutParams as? LinearLayout.LayoutParams)?.let { mlp ->
            mlp.marginStart = baseChipGap
            mlp.marginEnd = baseChipGap
            preview.previewReloadChipBg.layoutParams = mlp
        }
        (preview.previewSearchIcon.layoutParams as? LinearLayout.LayoutParams)?.let { mlp ->
            mlp.marginEnd = (3f * density).roundToInt() + (elemGapPx / 2)
            preview.previewSearchIcon.layoutParams = mlp
        }

        // Compute Address Bar / Toolbar surface drawable with custom corner radius
        val glassPalette = if (isGlass) EvoThemeTokens.glassSurface(context, prefs, isNight) else null
        val customAddrRadiusDp = prefs.effectiveAddressCornerRadiusDp(floating = !isDock)
        val customToolbarRadiusDp = prefs.effectiveToolbarCornerRadiusDp(floating = !isDock)
        val effectiveFloatingRadiusDp = if (isTwoRow) {
            if (customToolbarRadiusDp >= 900f) 22f else customToolbarRadiusDp.coerceAtMost(28f)
        } else {
            if (customAddrRadiusDp >= 900f) 999f else customAddrRadiusDp.coerceAtMost(28f)
        }
        val effectiveDockRadiusDp = if (customToolbarRadiusDp >= 900f) 18f else customToolbarRadiusDp.coerceAtMost(28f)
        val topCornerDp = when {
            !isDock -> effectiveFloatingRadiusDp
            isTop -> 0f
            else -> effectiveDockRadiusDp
        }
        val bottomCornerDp = when {
            !isDock -> effectiveFloatingRadiusDp
            isTop -> effectiveDockRadiusDp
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
                    val r = effectiveDockRadiusDp * density
                    cornerRadii = if (isTop) {
                        floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
                    } else {
                        floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                    }
                } else {
                    cornerRadius = if (effectiveFloatingRadiusDp >= 900f) 999f else effectiveFloatingRadiusDp * density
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
                    val radiusPx = if (effectiveFloatingRadiusDp >= 900f) {
                        minOf(w, h) / 2f
                    } else {
                        minOf(effectiveFloatingRadiusDp * density, minOf(w, h) / 2f)
                    }
                    outline.setRoundRect(0, 0, w, h, radiusPx)
                } else {
                    val r = (effectiveDockRadiusDp * density).roundToInt()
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
