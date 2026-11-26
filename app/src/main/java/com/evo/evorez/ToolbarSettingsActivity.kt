package com.evo.evorez

import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.transition.ChangeBounds
import android.transition.TransitionManager
import android.view.Gravity
import android.view.View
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
import com.evo.evorez.databinding.ActivityToolbarSettingsBinding
import com.evo.evorez.ui.EvoGlassHelper
import com.evo.evorez.ui.FontManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class ToolbarSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityToolbarSettingsBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false

    private val barPositionListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (isFinishing || isDestroyed) return@OnSharedPreferenceChangeListener
        if (key == PrefsManager.KEY_BROWSER_BAR_LAYOUT || key == PrefsManager.KEY_BAR_STYLE) {
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    bindInitialState()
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
        val primaryText = if (isNight) Color.WHITE else Color.BLACK
        val secondaryText = if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val dividerColor = if (isNight) Color.argb(46, 255, 255, 255) else Color.argb(26, 0, 0, 0)
        val accent = prefs.accentTheme

        window.decorView.setBackgroundColor(bg)
        binding.toolbarSettingsRoot.setBackgroundColor(bg)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNight
            isAppearanceLightNavigationBars = !isNight
        }

        binding.toolbarPreviewCard.cardToolbarLivePreview.background = EvoGlassHelper.makeGlassSurface(
            context = this,
            isDark = isNight,
            cornerDp = 22f
        )
        binding.cardToolbarLayoutStyle.background = EvoGlassHelper.makeGlassSurface(
            context = this,
            isDark = isNight,
            cornerDp = 22f
        )
        binding.cardToolbarScrollBehavior.background = EvoGlassHelper.makeGlassSurface(
            context = this,
            isDark = isNight,
            cornerDp = 22f
        )

        EvoGlassHelper.applyTextAndIconTheme(
            root = binding.toolbarSettingsContentColumn,
            primaryText = primaryText,
            secondaryText = secondaryText,
            dividerColor = dividerColor
        )

        val btnBg = resolveAccentColor(isNight, accent)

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

        stylePreviewViewportStatic(isNight, btnBg, primaryText)
        updateStyleCardsAndPreview(animated = false)
    }

    private fun isNightUi(): Boolean {
        return when (prefs.themeMode) {
            PrefsManager.ThemeMode.DARK -> true
            PrefsManager.ThemeMode.LIGHT -> false
            PrefsManager.ThemeMode.SYSTEM -> {
                (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    private fun resolveAccentColor(isNight: Boolean, accent: PrefsManager.AccentTheme): Int {
        return when (accent) {
            PrefsManager.AccentTheme.BLACK_RED -> Color.parseColor("#FF3B30")
            PrefsManager.AccentTheme.BLACK_GREEN -> Color.parseColor("#34C759")
            PrefsManager.AccentTheme.BLACK_PURPLE -> Color.parseColor("#AF52DE")
            PrefsManager.AccentTheme.BLACK_BLUE -> Color.parseColor("#0A84FF")
            PrefsManager.AccentTheme.BLACK_WHITE -> if (isNight) Color.WHITE else Color.parseColor("#1C1C1E")
        }
    }

    private fun dpF(dp: Float): Float = dp * resources.displayMetrics.density

    private fun dpI(dp: Float): Int = dpF(dp).toInt()

    private fun stylePreviewViewportStatic(isNight: Boolean, accentColor: Int, primaryText: Int) {
        val preview = binding.toolbarPreviewCard
        val viewportBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(16f)
            setColor(if (isNight) Color.parseColor("#0D0D12") else Color.parseColor("#FFFFFF"))
            setStroke(
                dpI(1f).coerceAtLeast(1),
                if (isNight) Color.parseColor("#24FFFFFF") else Color.parseColor("#18000000")
            )
        }
        preview.previewViewportFrame.background = viewportBg
        preview.previewViewportFrame.clipToOutline = true

        preview.previewStatusTime.setTextColor(primaryText)
        val dotColor = if (isNight) Color.parseColor("#66FFFFFF") else Color.parseColor("#55000000")
        listOf(preview.previewStatusDot1, preview.previewStatusDot2).forEach { v ->
            v.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(3f)
                setColor(dotColor)
            }
        }

        preview.previewHeroCard.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(12f)
            setColor(
                Color.argb(
                    if (isNight) 34 else 22,
                    Color.red(accentColor),
                    Color.green(accentColor),
                    Color.blue(accentColor)
                )
            )
        }
        preview.previewAccentBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(accentColor)
        }
        preview.previewAccentChip.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(9f)
            setColor(accentColor)
        }

        val skeletonStrong = if (isNight) Color.parseColor("#38FFFFFF") else Color.parseColor("#22000000")
        val skeletonSoft = if (isNight) Color.parseColor("#20FFFFFF") else Color.parseColor("#12000000")
        preview.previewHeroLine1.background = GradientDrawable().apply {
            cornerRadius = dpF(4f)
            setColor(skeletonStrong)
        }
        preview.previewHeroLine2.background = GradientDrawable().apply {
            cornerRadius = dpF(3f)
            setColor(skeletonSoft)
        }
        listOf(preview.previewTextLine1, preview.previewTextLine2, preview.previewTextLine3).forEachIndexed { idx, line ->
            line.background = GradientDrawable().apply {
                cornerRadius = dpF(4f)
                setColor(if (idx == 0) skeletonStrong else skeletonSoft)
            }
        }
    }

    private fun updateStyleCardsAndPreview(animated: Boolean) {
        val isNight = isNightUi()
        val accentColor = resolveAccentColor(isNight, prefs.accentTheme)
        val primaryText = if (isNight) Color.WHITE else Color.BLACK
        val style = prefs.barStyle
        val isFloating = style == PrefsManager.BarStyle.FLOATING
        val isDock = style == PrefsManager.BarStyle.DOCK

        // Style the Floating & Dock visual radio cards
        fun bindStyleCard(
            card: LinearLayout,
            ring: FrameLayout,
            check: View,
            iconBox: FrameLayout,
            iconBar: View,
            selected: Boolean,
            pillShape: Boolean
        ) {
            val cardStroke = if (selected) {
                accentColor
            } else if (isNight) {
                Color.parseColor("#26FFFFFF")
            } else {
                Color.parseColor("#1A000000")
            }
            val cardFill = if (selected) {
                Color.argb(
                    if (isNight) 38 else 24,
                    Color.red(accentColor),
                    Color.green(accentColor),
                    Color.blue(accentColor)
                )
            } else if (isNight) {
                Color.parseColor("#12FFFFFF")
            } else {
                Color.parseColor("#B0FFFFFF")
            }
            card.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(16f)
                setColor(cardFill)
                setStroke(dpI(if (selected) 1.5f else 1f).coerceAtLeast(1), cardStroke)
            }

            ring.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (selected) {
                    setColor(accentColor)
                } else {
                    setColor(Color.TRANSPARENT)
                    setStroke(
                        dpI(1.5f).coerceAtLeast(1),
                        if (isNight) Color.parseColor("#55FFFFFF") else Color.parseColor("#44000000")
                    )
                }
            }
            check.visibility = if (selected) View.VISIBLE else View.GONE
            if (check is android.widget.ImageView) {
                val checkTint = if (isNight && prefs.accentTheme == PrefsManager.AccentTheme.BLACK_WHITE) {
                    Color.BLACK
                } else {
                    Color.WHITE
                }
                check.imageTintList = ColorStateList.valueOf(checkTint)
            }

            iconBox.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(7f)
                setColor(if (isNight) Color.parseColor("#18FFFFFF") else Color.parseColor("#14000000"))
                setStroke(
                    1,
                    if (isNight) Color.parseColor("#24FFFFFF") else Color.parseColor("#1A000000")
                )
            }
            iconBox.clipToOutline = true
            iconBar.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = if (pillShape) {
                    val r = dpF(5f)
                    floatArrayOf(r, r, r, r, r, r, r, r)
                } else {
                    val r = dpF(5f)
                    floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                }
                setColor(if (selected) accentColor else if (isNight) Color.parseColor("#AAFFFFFF") else Color.parseColor("#99000000"))
            }
        }

        bindStyleCard(
            card = binding.cardStyleFloating,
            ring = binding.radioFloatingRing,
            check = binding.radioFloatingCheck,
            iconBox = binding.iconFloatingBox,
            iconBar = binding.iconFloatingPill,
            selected = isFloating,
            pillShape = true
        )
        bindStyleCard(
            card = binding.cardStyleDock,
            ring = binding.radioDockRing,
            check = binding.radioDockCheck,
            iconBox = binding.iconDockBox,
            iconBar = binding.iconDockBar,
            selected = isDock,
            pillShape = false
        )

        // Update Live Preview Card
        val preview = binding.toolbarPreviewCard
        preview.tvPreviewStyleBadge.setText(
            if (isFloating) R.string.bar_style_floating else R.string.bar_style_dock
        )
        preview.tvPreviewStyleBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(999f)
            setColor(
                Color.argb(
                    if (isNight) 44 else 28,
                    Color.red(accentColor),
                    Color.green(accentColor),
                    Color.blue(accentColor)
                )
            )
        }
        preview.tvPreviewStyleBadge.setTextColor(accentColor)

        if (animated) {
            TransitionManager.beginDelayedTransition(
                preview.previewViewportFrame,
                ChangeBounds().apply {
                    duration = 240L
                    interpolator = DecelerateInterpolator()
                }
            )
        }

        val isTopLayout = prefs.browserBarLayout == PrefsManager.BrowserBarLayout.TOP
        val barLp = preview.previewMockBarContainer.layoutParams as FrameLayout.LayoutParams
        if (isFloating) {
            barLp.height = dpI(34f)
            barLp.gravity = (if (isTopLayout) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
            barLp.marginStart = dpI(14f)
            barLp.marginEnd = dpI(14f)
            barLp.topMargin = if (isTopLayout) dpI(24f) else 0
            barLp.bottomMargin = if (isTopLayout) 0 else dpI(10f)
            preview.previewGestureBar.visibility = View.GONE
        } else {
            barLp.height = dpI(42f)
            barLp.gravity = (if (isTopLayout) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
            barLp.marginStart = 0
            barLp.marginEnd = 0
            barLp.topMargin = 0
            barLp.bottomMargin = 0
            preview.previewGestureBar.visibility = if (isTopLayout) View.GONE else View.VISIBLE
        }
        preview.previewMockBarContainer.layoutParams = barLp

        val isGlass = prefs.bottomSearchBarStyle == PrefsManager.SurfaceStyle.BLUR
        val useAccentTint = isGlass && prefs.glassTintMode == PrefsManager.GlassTintMode.ACCENT
        val barFillColor = when {
            useAccentTint -> Color.argb(
                if (isNight) 136 else 188,
                Color.red(accentColor),
                Color.green(accentColor),
                Color.blue(accentColor)
            )
            isGlass && prefs.glassBarMode == PrefsManager.GlassBarMode.FROSTED -> {
                if (isNight) Color.argb(206, 26, 26, 30) else Color.argb(214, 248, 248, 252)
            }
            isGlass -> {
                if (isNight) Color.argb(156, 28, 28, 34) else Color.argb(182, 245, 245, 250)
            }
            else -> {
                if (isNight) Color.parseColor("#FF1C1C1E") else Color.parseColor("#FFF2F2F7")
            }
        }
        val barStrokeColor = if (isNight) Color.parseColor("#20FFFFFF") else Color.parseColor("#1C000000")
        val barCornerRadii = when {
            isFloating -> {
                val r = dpF(17f)
                floatArrayOf(r, r, r, r, r, r, r, r)
            }
            isTopLayout -> {
                val r = dpF(14f)
                floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
            }
            else -> {
                val r = dpF(14f)
                floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }
        preview.previewMockBarContainer.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = barCornerRadii
            setColor(barFillColor)
            setStroke(1, barStrokeColor)
        }
        preview.previewMockBarContainer.clipToOutline = true

        preview.previewBarLock.imageTintList = ColorStateList.valueOf(primaryText)
        preview.previewBarUrl.setTextColor(primaryText)
        preview.previewBarAccentDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(accentColor)
        }
        preview.previewGestureBar.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(2f)
            setColor(if (isNight) Color.parseColor("#55FFFFFF") else Color.parseColor("#44000000"))
        }
    }

    private fun updateGlassBarDesc() {
        val supported = EvoGlassHelper.canUseBarBackdropBlur(this)
        binding.tvGlassBarDesc.setText(
            if (prefs.glassBarMode == PrefsManager.GlassBarMode.BLUR && !supported) {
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

        if (prefs.bottomSearchBarStyle == PrefsManager.SurfaceStyle.OPAQUE) {
            binding.toggleGlassBarMode.check(R.id.btnGlassOff)
        } else {
            when (prefs.glassBarMode) {
                PrefsManager.GlassBarMode.OFF -> binding.toggleGlassBarMode.check(R.id.btnGlassBlur)
                PrefsManager.GlassBarMode.FROSTED -> binding.toggleGlassBarMode.check(R.id.btnGlassFrosted)
                PrefsManager.GlassBarMode.BLUR -> binding.toggleGlassBarMode.check(R.id.btnGlassBlur)
            }
        }
        updateGlassBarDesc()
        updateStyleCardsAndPreview(animated = false)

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
        when (prefs.tabBarPlacement) {
            PrefsManager.TabBarPlacement.TOP_HORIZONTAL -> binding.toggleTabBarPlacement.check(R.id.btnTabBarTop)
            PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL -> binding.toggleTabBarPlacement.check(R.id.btnTabBarBottom)
            PrefsManager.TabBarPlacement.LEFT_VERTICAL -> binding.toggleTabBarPlacement.check(R.id.btnTabBarLeft)
            PrefsManager.TabBarPlacement.RIGHT_VERTICAL -> binding.toggleTabBarPlacement.check(R.id.btnTabBarRight)
        }
        when (prefs.tabBarStyle) {
            PrefsManager.SurfaceStyle.OPAQUE -> binding.toggleTabBarStyle.check(R.id.btnTabBarStyleOpaque)
            PrefsManager.SurfaceStyle.BLUR -> binding.toggleTabBarStyle.check(R.id.btnTabBarStyleBlur)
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
            updateStyleCardsAndPreview(animated = true)
        }

        binding.toggleGlassBarMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            when (checkedId) {
                R.id.btnGlassOff -> {
                    prefs.bottomSearchBarStyle = PrefsManager.SurfaceStyle.OPAQUE
                    prefs.glassBarMode = PrefsManager.GlassBarMode.OFF
                }
                R.id.btnGlassBlur -> {
                    prefs.bottomSearchBarStyle = PrefsManager.SurfaceStyle.BLUR
                    prefs.glassBarMode = PrefsManager.GlassBarMode.BLUR
                }
                else -> {
                    prefs.bottomSearchBarStyle = PrefsManager.SurfaceStyle.BLUR
                    prefs.glassBarMode = PrefsManager.GlassBarMode.FROSTED
                }
            }
            updateGlassBarDesc()
            updateStyleCardsAndPreview(animated = false)
        }

        binding.cardStyleFloating.setOnClickListener {
            if (prefs.barStyle != PrefsManager.BarStyle.FLOATING) {
                prefs.barStyle = PrefsManager.BarStyle.FLOATING
                updateStyleCardsAndPreview(animated = true)
            }
        }

        binding.cardStyleDock.setOnClickListener {
            if (prefs.barStyle != PrefsManager.BarStyle.DOCK) {
                prefs.barStyle = PrefsManager.BarStyle.DOCK
                updateStyleCardsAndPreview(animated = true)
            }
        }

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
                else -> PrefsManager.SurfaceStyle.BLUR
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
                Toast.makeText(this, "Removed $target", Toast.LENGTH_SHORT).show()
                showManageAutoFullscreenSitesDialog()
            }
        }

        builder.setNeutralButton(if (excludedCount > 0) "Reset & Clear Paused" else "Reset Defaults") { _, _ ->
            prefs.resetAutoFullscreenAllowlist()
            prefs.autoFullscreenExcludedHosts = emptySet()
            updateAutoFullscreenSummary()
            Toast.makeText(this, "Fullscreen sites reset to defaults", Toast.LENGTH_SHORT).show()
        }
        builder.show()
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

        MaterialAlertDialogBuilder(this)
            .setTitle("Add Fullscreen Site")
            .setMessage("Exact host and subdomains will enter app-mode fullscreen over HTTPS.")
            .setView(container)
            .setPositiveButton("Add") { _, _ ->
                val added = prefs.addAutoFullscreenHost(input.text?.toString().orEmpty())
                if (added != null) {
                    prefs.setAutoFullscreenSiteExcluded(added, false)
                    updateAutoFullscreenSummary()
                    Toast.makeText(this, "Added $added", Toast.LENGTH_SHORT).show()
                    showManageAutoFullscreenSitesDialog()
                } else {
                    Toast.makeText(this, "Enter a valid domain (e.g. youtube.com)", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                showManageAutoFullscreenSitesDialog()
            }
            .show()
    }
}
