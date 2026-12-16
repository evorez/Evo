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
import android.widget.SeekBar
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
import com.evo.evorez.ui.EvoThemeTokens
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign
import com.evo.evorez.ui.SettingsLivePreviewRenderer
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
            key == PrefsManager.KEY_EVO_BLUR_TRANSPARENCY ||
            key == PrefsManager.KEY_TAB_BAR_PLACEMENT ||
            key == PrefsManager.KEY_TAB_BAR_PROGRESS_STYLE ||
            key == PrefsManager.KEY_APP_FONT ||
            key == "bar_style" ||
            key == "glass_bar_mode" ||
            key == "bottom_search_bar_surface_style" ||
            key == "glass_tint_mode" ||
            key == "accent_theme" ||
            key == "theme_mode"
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
        applyVisualTheme()
        FontManager.applyToViewTree(window.decorView, this)
    }

    private fun applySystemBarInsets() {
        SettingsDesign.applyEdgeToEdgeInsets(
            root = binding.toolbarSettingsRoot,
            topAppBar = binding.toolbarTopBar,
            scrollTarget = binding.toolbarSettingsScroll
        )
    }

    private fun applyVisualTheme() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        val isNight = theme.isNight
        val accent = prefs.accentTheme
        val btnBg = EvoThemeTokens.accentColor(accent, isNight, adaptiveDarkShift = false)

        SettingsDesign.applyChrome(
            activity = this,
            root = binding.toolbarSettingsRoot,
            topAppBar = binding.toolbarTopBar,
            titleView = binding.tvToolbarTitle,
            backButton = binding.btnToolbarBack,
            theme = theme
        )

        binding.toolbarPreviewCard.cardToolbarLivePreview.background =
            SettingsDesign.makeSectionContainer(this, theme)
        binding.cardToolbarLayoutStyle.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardAddressBarSize.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardThreeDotsToolbar.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardToolbarScrollBehavior.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardTabBarSettings.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardFullscreenVideo.background = SettingsDesign.makeSectionContainer(this, theme)

        SettingsDesign.applyHierarchy(
            binding.toolbarSettingsContentColumn,
            theme,
            skipIds = setOf(R.id.cardToolbarLivePreview)
        )
        binding.toolbarPreviewCard.tvPreviewHeader.setTextColor(theme.secondaryText)

        updateBarStyleRadioCards(isNight = isNight, accentColor = btnBg)
        updateLivePreviewCard(animated = false)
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

    private fun updateLivePreviewCard(animated: Boolean) {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        val isDock = prefs.barStyle == PrefsManager.BarStyle.DOCK
        SettingsLivePreviewRenderer.render(
            context = this,
            prefs = prefs,
            preview = binding.toolbarPreviewCard,
            theme = theme,
            animated = animated,
            showExtraWidgets = true,
            badgeOverride = getString(if (isDock) R.string.bar_style_dock else R.string.bar_style_floating)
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

    private fun formatAddressBarSize(dp: Float): String =
        if (dp % 1f == 0f) "${dp.toInt()} dp"
        else String.format(java.util.Locale.US, "%.1f dp", dp)

    private fun bindInitialState() {
        isBindingState = true

        when (prefs.browserBarLayout) {
            PrefsManager.BrowserBarLayout.COMPACT -> binding.toggleBarLayout.check(R.id.btnBarCompact)
            PrefsManager.BrowserBarLayout.BOTTOM -> binding.toggleBarLayout.check(R.id.btnBarBottom)
            PrefsManager.BrowserBarLayout.TOP -> binding.toggleBarLayout.check(R.id.btnBarTop)
        }

        when (prefs.scrollToolbarMode) {
            PrefsManager.ScrollToolbarMode.MINIMIZE -> binding.toggleScrollToolbarMode.check(R.id.btnScrollMinimize)
            PrefsManager.ScrollToolbarMode.HIDE -> binding.toggleScrollToolbarMode.check(R.id.btnScrollHide)
            PrefsManager.ScrollToolbarMode.OFF -> binding.toggleScrollToolbarMode.check(R.id.btnScrollOff)
        }

        binding.switchAutoMinimizeIdle.isChecked = prefs.autoMinimizeToolbarIdle
        binding.switchSwapTabsAndMenu.isChecked = prefs.swapTabsAndMenu
        binding.seekAddressBarSize.progress = ((prefs.addressBarHeightDp - 36f) / 0.5f).roundToInt()
        binding.tvAddressBarSizeState.text = formatAddressBarSize(prefs.addressBarHeightDp)
        binding.seekBottomBarSize.progress = ((prefs.bottomBarHeightDp - 36f) / 0.5f).roundToInt().coerceIn(0, 72)
        binding.tvBottomBarSizeState.text = formatAddressBarSize(prefs.bottomBarHeightDp)
        binding.seekTabBarChipScale.progress = (prefs.tabBarChipScalePercent - 70).coerceIn(0, 80)
        binding.tvTabBarChipScaleState.text = "${prefs.tabBarChipScalePercent}%"
        binding.seekToolbarButtonSize.progress = ((prefs.toolbarButtonDp - 26f) / 0.4f).roundToInt().coerceIn(0, 45)
        binding.tvToolbarButtonSizeState.text = formatAddressBarSize(prefs.toolbarButtonDp)
        binding.switchShowMenuLabels.isChecked = prefs.showMenuSheetLabels
        when (prefs.tabBarPlacement) {
            PrefsManager.TabBarPlacement.TOP_HORIZONTAL -> binding.toggleTabBarPlacement.check(R.id.btnTabBarTop)
            PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL -> binding.toggleTabBarPlacement.check(R.id.btnTabBarBottom)
            PrefsManager.TabBarPlacement.LEFT_VERTICAL -> binding.toggleTabBarPlacement.check(R.id.btnTabBarLeft)
            PrefsManager.TabBarPlacement.RIGHT_VERTICAL -> binding.toggleTabBarPlacement.check(R.id.btnTabBarRight)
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
            updateLivePreviewCard(animated = true)
        }

        val selectBarStyle: (PrefsManager.BarStyle) -> Unit = { selected ->
            if (prefs.barStyle != selected) {
                prefs.barStyle = selected
            }
            val night = isNightTheme()
            val accentColor = activeAccentColorForUi(night)
            updateBarStyleRadioCards(isNight = night, accentColor = accentColor)
            updateLivePreviewCard(animated = true)
        }
        binding.cardStyleFloating.setOnClickListener { selectBarStyle(PrefsManager.BarStyle.FLOATING) }
        binding.cardStyleDock.setOnClickListener { selectBarStyle(PrefsManager.BarStyle.DOCK) }

        binding.seekAddressBarSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isBindingState) return
                val dp = 36f + progress * 0.5f
                prefs.addressBarHeightDp = dp
                binding.tvAddressBarSizeState.text = formatAddressBarSize(dp)
                updateLivePreviewCard(animated = false)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.btnAddressBarSizeReset.setOnClickListener {
            binding.seekAddressBarSize.progress = 33
        }

        binding.seekBottomBarSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isBindingState) return
                val dp = 36f + progress * 0.5f
                prefs.bottomBarHeightDp = dp
                binding.tvBottomBarSizeState.text = formatAddressBarSize(prefs.bottomBarHeightDp)
                updateLivePreviewCard(animated = false)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.btnBottomBarSizeReset.setOnClickListener {
            binding.seekBottomBarSize.progress = 33
        }

        binding.seekTabBarChipScale.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isBindingState) return
                val pct = (70 + progress).coerceIn(70, 150)
                prefs.tabBarChipScalePercent = pct
                binding.tvTabBarChipScaleState.text = "${prefs.tabBarChipScalePercent}%"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.btnTabBarChipScaleReset.setOnClickListener {
            binding.seekTabBarChipScale.progress = 30
        }

        binding.seekToolbarButtonSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isBindingState) return
                val dp = 26f + progress * 0.4f
                prefs.toolbarButtonDp = dp
                binding.tvToolbarButtonSizeState.text = formatAddressBarSize(prefs.toolbarButtonDp)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.btnToolbarButtonSizeReset.setOnClickListener {
            binding.seekToolbarButtonSize.progress = 19
        }

        binding.toggleScrollToolbarMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.scrollToolbarMode = when (checkedId) {
                R.id.btnScrollHide -> PrefsManager.ScrollToolbarMode.HIDE
                R.id.btnScrollOff -> PrefsManager.ScrollToolbarMode.OFF
                else -> PrefsManager.ScrollToolbarMode.MINIMIZE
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
                updateLivePreviewCard(animated = true)
            }
        }

        binding.switchShowMenuLabels.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.showMenuSheetLabels = isChecked
                updateLivePreviewCard(animated = true)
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
            updateLivePreviewCard(animated = true)
        }

        binding.toggleTabBarProgressStyle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.tabBarProgressStyle = when (checkedId) {
                R.id.btnTabProgressRainbow -> PrefsManager.TabBarProgressStyle.RAINBOW
                else -> PrefsManager.TabBarProgressStyle.ACCENT
            }
            updateLivePreviewCard(animated = false)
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
                EvoToast.show(this,this.getString(R.string.removed_target, target), Toast.LENGTH_SHORT)
                showManageAutoFullscreenSitesDialog()
            }
        }

        builder.setNeutralButton(if (excludedCount > 0) "Reset & Clear Paused" else "Reset Defaults") { _, _ ->
            prefs.resetAutoFullscreenAllowlist()
            prefs.autoFullscreenExcludedHosts = emptySet()
            updateAutoFullscreenSummary()
            EvoToast.show(this,R.string.fullscreen_sites_reset_to_defaults, Toast.LENGTH_SHORT)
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
                    EvoToast.show(this,this.getString(R.string.added_added, added), Toast.LENGTH_SHORT)
                    showManageAutoFullscreenSitesDialog()
                } else {
                    EvoToast.show(this,R.string.enter_a_valid_domain_e_g_youtube_com, Toast.LENGTH_SHORT)
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                showManageAutoFullscreenSitesDialog()
            }
        FontManager.showStyled(builder, this, "ToolbarSettingsActivity.AddFullscreenSite")
    }
}
