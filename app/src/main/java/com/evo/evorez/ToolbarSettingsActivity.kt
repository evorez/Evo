package com.evo.evorez
import com.evo.evorez.ui.EvoToast

import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import android.transition.AutoTransition
import android.transition.TransitionManager
import com.evo.evorez.databinding.ActivityToolbarSettingsBinding
import com.evo.evorez.ui.EvoGlassHelper
import com.evo.evorez.ui.EvoThemeTokens
import com.evo.evorez.ui.FontManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.roundToInt

class ToolbarSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityToolbarSettingsBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false

    private val barPositionListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (isFinishing || isDestroyed) return@OnSharedPreferenceChangeListener
        if (key == PrefsManager.KEY_BROWSER_BAR_LAYOUT ||
            key == PrefsManager.KEY_SWAP_TABS_AND_MENU ||
            key == PrefsManager.KEY_SHOW_TOOLBAR_LABELS ||
            key == PrefsManager.KEY_SHOW_MENU_SHEET_LABELS ||
            key == PrefsManager.KEY_OPAQUE_RIM_GLOW_ENABLED ||
            key == "bar_style" ||
            key == "glass_bar_mode" ||
            key == "bottom_search_bar_surface_style" ||
            key == "glass_tint_mode" ||
            key == "accent_theme"
        ) {
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    bindInitialState()
                    applyVisualTheme()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        prefs = PrefsManager(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityToolbarSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applySystemBarInsets()
        bindInitialState()
        applyVisualTheme()
        setupListeners()
        prefs.registerListener(barPositionListener)
    }

    override fun onDestroy() {
        prefs.unregisterListener(barPositionListener)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        bindInitialState()
        FontManager.applyToViewTree(window.decorView, this)
    }

    private fun applySystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.toolbarSettingsRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.toolbarSettingsRoot.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right
            )
            binding.toolbarSettingsScroll.updatePadding(bottom = bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.toolbarSettingsRoot)
    }

    private fun applyVisualTheme() {
        val isNight = when (prefs.themeMode) {
            PrefsManager.ThemeMode.DARK -> true
            PrefsManager.ThemeMode.LIGHT -> false
            PrefsManager.ThemeMode.SYSTEM -> {
                (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            }
        }
        val bg = if (isNight) Color.BLACK else Color.parseColor("#F2F2F7")
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) EvoThemeTokens.glassSurface(this, prefs, isNight) else null
        val primaryText = glassPalette?.primaryTextColor ?: if (isNight) Color.WHITE else Color.BLACK
        val secondaryText = glassPalette?.secondaryTextColor ?: if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val dividerColor = if (isNight) Color.argb(46, 255, 255, 255) else Color.argb(26, 0, 0, 0)
        val accent = prefs.accentTheme
        val density = resources.displayMetrics.density

        window.decorView.setBackgroundColor(bg)
        binding.toolbarSettingsRoot.setBackgroundColor(bg)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNight
            isAppearanceLightNavigationBars = !isNight
        }

        val makeCardBg: () -> GradientDrawable = {
            if (glassPalette != null) {
                EvoThemeTokens.makeGlassDrawable(glassPalette, density, 22f)
            } else {
                EvoGlassHelper.makeGlassSurface(context = this, isDark = isNight, cornerDp = 22f) as GradientDrawable
            }
        }
        binding.toolbarPreviewCard.cardToolbarLivePreview.background = makeCardBg()
        binding.cardToolbarLayoutStyle.background = makeCardBg()
        binding.cardToolbarScrollBehavior.background = makeCardBg()
        binding.cardTabBarSettings.background = makeCardBg()
        binding.cardFullscreenVideo.background = makeCardBg()

        EvoGlassHelper.applyTextAndIconTheme(
            root = binding.toolbarSettingsContentColumn,
            primaryText = primaryText,
            secondaryText = secondaryText,
            dividerColor = dividerColor
        )

        val btnBg = EvoThemeTokens.accentColor(accent, isNight, adaptiveDarkShift = false)

        val toggleBg = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Color.argb(42, Color.red(btnBg), Color.green(btnBg), Color.blue(btnBg)), Color.TRANSPARENT)
        )
        val toggleFg = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(btnBg, primaryText)
        )
        val toggleStroke = ColorStateList.valueOf(dividerColor)
        listOf<MaterialButtonToggleGroup>(
            binding.toggleBarLayout,
            binding.toggleGlassBarMode,
            binding.toggleScrollToolbarMode,
            binding.toggleTabBarPlacement,
            binding.toggleTabBarStyle,
            binding.toggleTabBarProgressStyle,
            binding.togglePopupVideoMode
        ).forEach { group ->
            for (i in 0 until group.childCount) {
                val btn = group.getChildAt(i) as? MaterialButton ?: continue
                btn.backgroundTintList = toggleBg
                btn.setTextColor(toggleFg)
                btn.strokeColor = toggleStroke
            }
        }

        updateBarStyleRadioCards(isNight = isNight, accentColor = btnBg)
        updateLivePreviewCard(isNight = isNight, accentColor = btnBg, animated = false)
    }

    private fun isNightTheme(): Boolean = when (prefs.themeMode) {
        PrefsManager.ThemeMode.DARK -> true
        PrefsManager.ThemeMode.LIGHT -> false
        PrefsManager.ThemeMode.SYSTEM -> {
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun activeAccentColorForUi(isNight: Boolean): Int =
        EvoThemeTokens.accentColor(prefs.accentTheme, isNight, adaptiveDarkShift = false)

    private fun updateBarStyleRadioCards(isNight: Boolean, accentColor: Int) {
        val density = resources.displayMetrics.density
        val floatingSelected = prefs.barStyle == PrefsManager.BarStyle.FLOATING
        val dockSelected = prefs.barStyle == PrefsManager.BarStyle.DOCK

        val unselectedFill = if (isNight) Color.argb(20, 255, 255, 255) else Color.argb(14, 0, 0, 0)
        val unselectedStroke = if (isNight) Color.argb(40, 255, 255, 255) else Color.argb(28, 0, 0, 0)
        val selectedFill = Color.argb(34, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))

        fun styleCard(card: LinearLayout, selected: Boolean) {
            card.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16f * density
                setColor(if (selected) selectedFill else unselectedFill)
                setStroke(
                    ((if (selected) 1.5f else 1f) * density).roundToInt().coerceAtLeast(1),
                    if (selected) accentColor else unselectedStroke
                )
            }
        }

        styleCard(binding.cardStyleFloating, floatingSelected)
        styleCard(binding.cardStyleDock, dockSelected)

        val checkIconTint = if (isNight && prefs.accentTheme == PrefsManager.AccentTheme.BLACK_WHITE) {
            Color.BLACK
        } else {
            Color.WHITE
        }

        fun styleRadio(outer: FrameLayout, check: View, selected: Boolean) {
            outer.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (selected) {
                    setColor(accentColor)
                    setStroke(0, Color.TRANSPARENT)
                } else {
                    setColor(Color.TRANSPARENT)
                    setStroke((1.5f * density).roundToInt().coerceAtLeast(1), unselectedStroke)
                }
            }
            check.visibility = if (selected) View.VISIBLE else View.GONE
            if (check is android.widget.ImageView) {
                check.imageTintList = ColorStateList.valueOf(checkIconTint)
            }
        }

        styleRadio(binding.radioFloatingOuter, binding.radioFloatingCheck, floatingSelected)
        styleRadio(binding.radioDockOuter, binding.radioDockCheck, dockSelected)

        // Wireframe diagrams inside cards
        val frameStroke = if (isNight) Color.argb(56, 255, 255, 255) else Color.argb(46, 0, 0, 0)
        val frameBg = if (isNight) Color.argb(36, 0, 0, 0) else Color.argb(20, 0, 0, 0)
        listOf(binding.diagramFloatingBox, binding.diagramDockBox).forEach { box ->
            box.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 8f * density
                setColor(frameBg)
                setStroke((1f * density).roundToInt().coerceAtLeast(1), frameStroke)
            }
        }
        binding.diagramFloatingPill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(if (floatingSelected) accentColor else unselectedStroke)
        }
        binding.diagramDockBar.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            val r = 6f * density
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setColor(if (dockSelected) accentColor else unselectedStroke)
        }
    }

    private fun updateLivePreviewCard(isNight: Boolean, accentColor: Int, animated: Boolean) {
        val density = resources.displayMetrics.density
        val preview = binding.toolbarPreviewCard
        val isDock = prefs.barStyle == PrefsManager.BarStyle.DOCK
        val layoutMode = prefs.browserBarLayout
        val isTop = layoutMode == PrefsManager.BrowserBarLayout.TOP
        val isTwoRow = layoutMode == PrefsManager.BrowserBarLayout.BOTTOM
        val isGlass = prefs.bottomSearchBarStyle.isBlurLike()
        val useAccentTint = prefs.glassTintMode == PrefsManager.GlassTintMode.ACCENT

        if (animated) {
            val transition = AutoTransition().apply {
                duration = 260L
                interpolator = DecelerateInterpolator()
            }
            TransitionManager.beginDelayedTransition(preview.previewDeviceFrame, transition)
        }

        // Badge label
        preview.tvPreviewModeBadge.text = getString(
            if (isDock) R.string.bar_style_dock else R.string.bar_style_floating
        )
        preview.tvPreviewModeBadge.setTextColor(accentColor)
        preview.tvPreviewModeBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(Color.argb(32, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
        }

        // Tight cropped toolbar-only preview strip (no start-page widgets)
        val frameStroke = if (isNight) Color.argb(46, 255, 255, 255) else Color.argb(34, 0, 0, 0)
        val ambientStart = if (isNight) {
            Color.argb(44, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        } else {
            Color.argb(40, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        }
        val ambientEnd = if (isNight) Color.parseColor("#111319") else Color.parseColor("#ECEFF5")
        preview.previewAmbientBackdrop.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(ambientStart, ambientEnd)
        )
        preview.previewDeviceFrame.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18f * density
            setColor(ambientEnd)
            setStroke((1f * density).roundToInt().coerceAtLeast(1), frameStroke)
        }
        preview.previewDeviceFrame.clipToOutline = true
        preview.previewDeviceFrame.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, 18f * density)
            }
        }

        val lineColor = if (isNight) Color.WHITE else Color.parseColor("#1C1C1E")
        listOf(preview.previewDockGestureBar, preview.previewFloatingGestureBar).forEach { bar ->
            bar.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(lineColor)
            }
        }

        // Preview toolbar placement & glass/dock surface
        val swapped = prefs.swapTabsAndMenu
        val leftChip = if (swapped) preview.previewMenuChipBg else preview.previewTabsChipBg
        val rightChip = if (swapped) preview.previewTabsChipBg else preview.previewMenuChipBg
        val firstAddrChild = preview.previewAddressRow.getChildAt(0)
        if (firstAddrChild !== leftChip) {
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

        val frameLp = preview.previewDeviceFrame.layoutParams
        val targetFrameH = if (isTwoRow) (136f * density).roundToInt() else (112f * density).roundToInt()
        if (frameLp.height != targetFrameH) {
            frameLp.height = targetFrameH
            preview.previewDeviceFrame.layoutParams = frameLp
        }

        // Mock webpage content behind translucent bar
        preview.previewMockWebpageContent.gravity = if (isTop) Gravity.BOTTOM else Gravity.TOP
        preview.previewMockWebpageContent.setPadding(
            (16f * density).roundToInt(),
            if (isTop) 0 else (12f * density).roundToInt(),
            (16f * density).roundToInt(),
            if (isTop) (12f * density).roundToInt() else 0
        )
        preview.previewMockPageChip.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
        }
        val lineTint = if (isNight) Color.argb(38, 255, 255, 255) else Color.argb(24, 0, 0, 0)
        preview.previewMockPageLine1.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(lineTint)
        }
        preview.previewMockPageCard.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * density
            setColor(if (isNight) Color.argb(24, 255, 255, 255) else Color.argb(18, 0, 0, 0))
            setStroke((0.75f * density).roundToInt().coerceAtLeast(1), lineTint)
        }

        val lp = preview.previewToolbarContainer.layoutParams as FrameLayout.LayoutParams
        if (isDock) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.marginStart = 0
            lp.marginEnd = 0
            if (isTop) {
                lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                lp.topMargin = 0
                lp.bottomMargin = 0
            } else {
                lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                lp.topMargin = 0
                lp.bottomMargin = 0
            }
        } else {
            val hMargin = (14f * density).roundToInt()
            val vMargin = (12f * density).roundToInt()
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.marginStart = hMargin
            lp.marginEnd = hMargin
            if (isTop) {
                lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                lp.topMargin = (12f * density).roundToInt()
                lp.bottomMargin = 0
            } else {
                lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                lp.topMargin = 0
                lp.bottomMargin = vMargin
            }
        }
        preview.previewToolbarContainer.layoutParams = lp

        val isLiquidGlass = EvoThemeTokens.isLiquidGlassSearchBar(prefs)
        val glassPalette = if (isLiquidGlass) EvoThemeTokens.glassSurface(this, prefs, isNight) else null
        val previewSurface: android.graphics.drawable.Drawable = if (!isGlass) {
            val opaqueFill = if (isNight) Color.BLACK else Color.WHITE
            val topCornerDp = when {
                !isDock -> if (isTwoRow) 24f else 999f
                isTop -> 0f
                else -> 18f
            }
            val bottomCornerDp = when {
                !isDock -> if (isTwoRow) 24f else 999f
                isTop -> 18f
                else -> 0f
            }
            EvoGlassHelper.makeOpaqueInnerGlowDrawable(
                density = density,
                fillColor = opaqueFill,
                isDark = isNight,
                isIncognito = false,
                topCornerDp = topCornerDp,
                bottomCornerDp = bottomCornerDp,
                innerGlowEnabled = prefs.opaqueRimGlowEnabled
            )
        } else {
            val barFill = when {
                useAccentTint -> Color.argb(
                    64,
                    Color.red(accentColor),
                    Color.green(accentColor),
                    Color.blue(accentColor)
                )
                glassPalette != null -> glassPalette.liveTintColor
                isNight -> Color.argb(64, 22, 24, 30)
                else -> Color.argb(64, 255, 255, 255)
            }
            val barStroke = if (!useAccentTint && glassPalette != null) {
                glassPalette.specularTopColor
            } else if (isNight) {
                Color.parseColor("#20FFFFFF")
            } else {
                Color.argb(46, 0, 0, 0)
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
                    cornerRadius = if (isTwoRow) 24f * density else 999f
                }
                setColor(barFill)
                setStroke(
                    ((if (!useAccentTint && glassPalette != null) glassPalette.rimWidthDp else 1f) * density)
                        .roundToInt()
                        .coerceAtLeast(1),
                    barStroke
                )
            }
        }
        preview.previewToolbarSurface.background = previewSurface
        preview.previewToolbarSurface.clipToOutline = true
        preview.previewToolbarSurface.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                val w = view.width
                val h = view.height
                if (w <= 0 || h <= 0) return
                if (!isDock) {
                    val radiusPx = if (isTwoRow) 24f * density else minOf(w, h) / 2f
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

        val barTextColor = when {
            useAccentTint -> Color.WHITE
            isGlass && glassPalette != null -> glassPalette.primaryTextColor
            isNight -> Color.WHITE
            else -> Color.parseColor("#1C1C1E")
        }
        val chipBgColor = if (isNight || useAccentTint) Color.argb(26, 255, 255, 255) else Color.argb(16, 0, 0, 0)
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
        preview.previewUrlText.setTextColor(barTextColor)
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
        val showLabels = prefs.showToolbarLabels
        val navLabelVis = if (showLabels) View.VISIBLE else View.GONE
        listOf(
            preview.previewNavTabsLabel,
            preview.previewNavForwardLabel,
            preview.previewNavHomeLabel,
            preview.previewNavMenuLabel
        ).forEach { tv ->
            tv.visibility = navLabelVis
            tv.setTextColor(barTextColor)
        }
    }

    private fun updateGlassBarDesc() {
        val supported = EvoGlassHelper.canUseBarBackdropBlur(this)
        val wantsGlass = prefs.glassBarMode == PrefsManager.GlassBarMode.LIQUID_GLASS
        binding.tvGlassBarDesc.setText(
            if (wantsGlass && !supported) {
                R.string.pref_glass_bar_fallback_desc
            } else {
                R.string.pref_glass_bar_desc
            }
        )
    }

    private fun updateAutoFullscreenSummary() {
        val count = prefs.autoFullscreenAllowlist.size
        val excluded = prefs.autoFullscreenExcludedHosts.size
        binding.tvAutoFullscreenSitesState.text = buildString {
            append("$count ${if (count == 1) "site" else "sites"}")
            if (excluded > 0) append(" · $excluded paused")
            if (!prefs.autoFullscreenAppModeEnabled) append(" (Off)")
        }
    }

    private fun bindInitialState() {
        isBindingState = true

        when (prefs.browserBarLayout) {
            PrefsManager.BrowserBarLayout.COMPACT -> binding.toggleBarLayout.check(R.id.btnBarCompact)
            PrefsManager.BrowserBarLayout.BOTTOM -> binding.toggleBarLayout.check(R.id.btnBarBottom)
            PrefsManager.BrowserBarLayout.TOP -> binding.toggleBarLayout.check(R.id.btnBarTop)
        }

        if (prefs.bottomSearchBarStyle == PrefsManager.SurfaceStyle.OPAQUE ||
            prefs.glassBarMode == PrefsManager.GlassBarMode.OFF
        ) {
            binding.toggleGlassBarMode.check(R.id.btnGlassOff)
        } else {
            binding.toggleGlassBarMode.check(R.id.btnGlassLiquidGlass)
        }
        updateGlassBarDesc()

        when (prefs.scrollToolbarMode) {
            PrefsManager.ScrollToolbarMode.MINIMIZE -> binding.toggleScrollToolbarMode.check(R.id.btnScrollMinimize)
            PrefsManager.ScrollToolbarMode.HIDE -> binding.toggleScrollToolbarMode.check(R.id.btnScrollHide)
            PrefsManager.ScrollToolbarMode.OFF -> binding.toggleScrollToolbarMode.check(R.id.btnScrollOff)
        }

        when (prefs.popupVideoMode) {
            PrefsManager.PopupVideoMode.IN_APP_MINIPLAYER -> binding.togglePopupVideoMode.check(R.id.btnPopupInApp)
            PrefsManager.PopupVideoMode.SYSTEM_PIP_ON_EXIT -> binding.togglePopupVideoMode.check(R.id.btnPopupSystemPip)
        }

        binding.switchAutoMinimizeIdle.isChecked = prefs.autoMinimizeToolbarIdle
        binding.switchOpaqueRimGlow.isChecked = prefs.opaqueRimGlowEnabled
        binding.switchSwapTabsAndMenu.isChecked = prefs.swapTabsAndMenu
        binding.switchShowToolbarLabels.isChecked = prefs.showToolbarLabels
        binding.switchShowMenuLabels.isChecked = prefs.showMenuSheetLabels
        when (prefs.tabBarPlacement) {
            PrefsManager.TabBarPlacement.TOP_HORIZONTAL -> binding.toggleTabBarPlacement.check(R.id.btnTabBarTop)
            PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL -> binding.toggleTabBarPlacement.check(R.id.btnTabBarBottom)
            PrefsManager.TabBarPlacement.LEFT_VERTICAL -> binding.toggleTabBarPlacement.check(R.id.btnTabBarLeft)
            PrefsManager.TabBarPlacement.RIGHT_VERTICAL -> binding.toggleTabBarPlacement.check(R.id.btnTabBarRight)
        }
        when (prefs.tabBarStyle) {
            PrefsManager.SurfaceStyle.OPAQUE -> binding.toggleTabBarStyle.check(R.id.btnTabBarStyleOpaque)
            PrefsManager.SurfaceStyle.LIQUID_GLASS -> binding.toggleTabBarStyle.check(R.id.btnTabBarStyleLiquidGlass)
        }
        when (prefs.tabBarProgressStyle) {
            PrefsManager.TabBarProgressStyle.RAINBOW -> binding.toggleTabBarProgressStyle.check(R.id.btnTabProgressRainbow)
            PrefsManager.TabBarProgressStyle.ACCENT -> binding.toggleTabBarProgressStyle.check(R.id.btnTabProgressAccent)
        }
        binding.switchAutoFullscreenSites.isChecked = prefs.autoFullscreenAppModeEnabled
        updateAutoFullscreenSummary()

        isBindingState = false
    }

    private fun setupListeners() {
        binding.btnToolbarBack.setOnClickListener { finish() }

        binding.toggleBarLayout.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.browserBarLayout = when (checkedId) {
                R.id.btnBarBottom -> PrefsManager.BrowserBarLayout.BOTTOM
                R.id.btnBarTop -> PrefsManager.BrowserBarLayout.TOP
                else -> PrefsManager.BrowserBarLayout.COMPACT
            }
            val night = isNightTheme()
            updateLivePreviewCard(night, activeAccentColorForUi(night), animated = true)
        }

        binding.toggleGlassBarMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            when (checkedId) {
                R.id.btnGlassOff -> {
                    prefs.bottomSearchBarStyle = PrefsManager.SurfaceStyle.OPAQUE
                    prefs.glassBarMode = PrefsManager.GlassBarMode.OFF
                }
                else -> {
                    prefs.bottomSearchBarStyle = PrefsManager.SurfaceStyle.LIQUID_GLASS
                    prefs.glassBarMode = PrefsManager.GlassBarMode.LIQUID_GLASS
                }
            }
            updateGlassBarDesc()
            val night = isNightTheme()
            updateLivePreviewCard(night, activeAccentColorForUi(night), animated = true)
        }

        binding.switchOpaqueRimGlow.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.opaqueRimGlowEnabled = isChecked
                val night = isNightTheme()
                updateLivePreviewCard(night, activeAccentColorForUi(night), animated = true)
            }
        }

        val selectBarStyle: (PrefsManager.BarStyle) -> Unit = { selected ->
            if (prefs.barStyle != selected) {
                prefs.barStyle = selected
            }
            val night = isNightTheme()
            val accentColor = activeAccentColorForUi(night)
            updateBarStyleRadioCards(isNight = night, accentColor = accentColor)
            updateLivePreviewCard(isNight = night, accentColor = accentColor, animated = true)
        }
        binding.cardStyleFloating.setOnClickListener { selectBarStyle(PrefsManager.BarStyle.FLOATING) }
        binding.cardStyleDock.setOnClickListener { selectBarStyle(PrefsManager.BarStyle.DOCK) }

        binding.toggleScrollToolbarMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.scrollToolbarMode = when (checkedId) {
                R.id.btnScrollHide -> PrefsManager.ScrollToolbarMode.HIDE
                R.id.btnScrollOff -> PrefsManager.ScrollToolbarMode.OFF
                else -> PrefsManager.ScrollToolbarMode.MINIMIZE
            }
        }

        binding.togglePopupVideoMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.popupVideoMode = when (checkedId) {
                R.id.btnPopupSystemPip -> PrefsManager.PopupVideoMode.SYSTEM_PIP_ON_EXIT
                else -> PrefsManager.PopupVideoMode.IN_APP_MINIPLAYER
            }
        }

        binding.switchAutoMinimizeIdle.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.autoMinimizeToolbarIdle = isChecked
            }
        }

        binding.switchSwapTabsAndMenu.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.swapTabsAndMenu = isChecked
                val night = isNightTheme()
                updateLivePreviewCard(night, activeAccentColorForUi(night), animated = true)
            }
        }

        binding.switchShowToolbarLabels.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.showToolbarLabels = isChecked
                val night = isNightTheme()
                updateLivePreviewCard(night, activeAccentColorForUi(night), animated = true)
            }
        }

        binding.switchShowMenuLabels.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.showMenuSheetLabels = isChecked
            }
        }

        binding.toggleTabBarPlacement.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.tabBarPlacement = when (checkedId) {
                R.id.btnTabBarTop -> PrefsManager.TabBarPlacement.TOP_HORIZONTAL
                R.id.btnTabBarLeft -> PrefsManager.TabBarPlacement.LEFT_VERTICAL
                R.id.btnTabBarRight -> PrefsManager.TabBarPlacement.RIGHT_VERTICAL
                else -> PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL
            }
        }

        binding.toggleTabBarStyle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.tabBarStyle = when (checkedId) {
                R.id.btnTabBarStyleOpaque -> PrefsManager.SurfaceStyle.OPAQUE
                else -> PrefsManager.SurfaceStyle.LIQUID_GLASS
            }
        }

        binding.toggleTabBarProgressStyle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.tabBarProgressStyle = when (checkedId) {
                R.id.btnTabProgressRainbow -> PrefsManager.TabBarProgressStyle.RAINBOW
                else -> PrefsManager.TabBarProgressStyle.ACCENT
            }
        }

        binding.switchAutoFullscreenSites.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.autoFullscreenAppModeEnabled = isChecked
                updateAutoFullscreenSummary()
            }
        }

        binding.rowAutoFullscreenSites.setOnClickListener {
            showManageAutoFullscreenSitesDialog()
        }
    }

    private fun showManageAutoFullscreenSitesDialog() {
        val sites = prefs.autoFullscreenAllowlist.sorted().toTypedArray()
        val excludedCount = prefs.autoFullscreenExcludedHosts.size
        val title = if (excludedCount > 0) {
            "Fullscreen Sites ($excludedCount paused)"
        } else {
            "Fullscreen Sites"
        }
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setPositiveButton("Add Site") { _, _ ->
                showAddAutoFullscreenSiteDialog()
            }
            .setNegativeButton("Done", null)

        if (sites.isEmpty()) {
            builder.setMessage("No sites in the fullscreen allowlist. Tap Add Site or Reset Defaults.")
        } else {
            val labels = sites.map { "$it  (tap to remove)" }.toTypedArray()
            builder.setItems(labels) { _, which ->
                val target = sites[which]
                prefs.removeAutoFullscreenHost(target)
                updateAutoFullscreenSummary()
                EvoToast.show(this, "Removed $target", Toast.LENGTH_SHORT)
                showManageAutoFullscreenSitesDialog()
            }
        }

        builder.setNeutralButton(if (excludedCount > 0) "Reset & Clear Paused" else "Reset Defaults") { _, _ ->
            prefs.resetAutoFullscreenAllowlist()
            prefs.autoFullscreenExcludedHosts = emptySet()
            updateAutoFullscreenSummary()
            EvoToast.show(this, "Fullscreen sites reset to defaults", Toast.LENGTH_SHORT)
        }
        FontManager.showStyled(builder, this, "ToolbarSettingsActivity.AutoFullscreenSites")
    }

    private fun showAddAutoFullscreenSiteDialog() {
        val density = resources.displayMetrics.density
        val padH = (20 * density).toInt()
        val padV = (8 * density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, 0)
        }
        val input = EditText(this).apply {
            hint = "example.com"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
        }
        container.addView(input)

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("Add Fullscreen Site")
            .setMessage("Exact host and subdomains will enter app-mode fullscreen over HTTPS.")
            .setView(container)
            .setPositiveButton("Add") { _, _ ->
                val added = prefs.addAutoFullscreenHost(input.text?.toString().orEmpty())
                if (added != null) {
                    prefs.setAutoFullscreenSiteExcluded(added, false)
                    updateAutoFullscreenSummary()
                    EvoToast.show(this, "Added $added", Toast.LENGTH_SHORT)
                    showManageAutoFullscreenSitesDialog()
                } else {
                    EvoToast.show(this, "Enter a valid domain (e.g. youtube.com)", Toast.LENGTH_SHORT)
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                showManageAutoFullscreenSitesDialog()
            }
        FontManager.showStyled(builder, this, "ToolbarSettingsActivity.AddFullscreenSite")
    }
}
