package com.evo.evorez

import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.evo.evorez.databinding.ActivityToolbarAppearanceBinding
import com.evo.evorez.databinding.LayoutChromeSliderRowBinding
import com.evo.evorez.ui.EvoToast
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign
import com.evo.evorez.ui.SettingsLivePreviewRenderer
import java.util.Locale
import kotlin.math.roundToInt

class ToolbarAppearanceActivity : AppCompatActivity() {

    private lateinit var binding: ActivityToolbarAppearanceBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false
    private var lastBottomPrefLayout: PrefsManager.BrowserBarLayout = PrefsManager.BrowserBarLayout.COMPACT

    private data class SliderBindingRef(
        val row: LayoutChromeSliderRowBinding,
        val refresh: (SettingsDesign.Theme) -> Unit
    )

    private val sliderRefs = mutableListOf<SliderBindingRef>()

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (isFinishing || isDestroyed) return@OnSharedPreferenceChangeListener
        if (key == PrefsManager.KEY_BROWSER_BAR_LAYOUT ||
            key == "bar_style" ||
            key == "theme_mode" ||
            key == "accent_theme" ||
            key == PrefsManager.KEY_APP_FONT ||
            key in PrefsManager.CHROME_CUSTOMIZATION_KEYS
        ) {
            runOnUiThread {
                if (!isFinishing && !isDestroyed && !isBindingState) {
                    bindAllControls()
                    renderLivePreview(animated = false)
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
        binding = ActivityToolbarAppearanceBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (prefs.browserBarLayout != PrefsManager.BrowserBarLayout.TOP) {
            lastBottomPrefLayout = prefs.browserBarLayout
        }

        applyInsets()
        setupSliders()
        setupActions()
        bindAllControls()
        applyVisualTheme()
        prefs.registerListener(prefListener)
    }

    override fun onDestroy() {
        prefs.unregisterListener(prefListener)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        bindAllControls()
        applyVisualTheme()
        FontManager.applyToViewTree(window.decorView, this, "ToolbarAppearanceActivity")
    }

    private fun applyInsets() {
        val density = resources.displayMetrics.density
        val extraBottomPx = (24f * density).roundToInt()
        val baseAppBarLeft = binding.toolbarAppearanceTopBar.paddingLeft
        val baseAppBarRight = binding.toolbarAppearanceTopBar.paddingRight
        val baseScrollLeft = binding.toolbarAppearanceScroll.paddingLeft
        val baseScrollRight = binding.toolbarAppearanceScroll.paddingRight
        val basePreviewLeft = binding.previewPinnedContainer.paddingLeft
        val basePreviewRight = binding.previewPinnedContainer.paddingRight

        ViewCompat.setOnApplyWindowInsetsListener(binding.toolbarAppearanceRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.toolbarAppearanceTopBar.updatePadding(
                left = baseAppBarLeft + bars.left,
                top = bars.top,
                right = baseAppBarRight + bars.right
            )
            binding.toolbarAppearanceScroll.updatePadding(
                left = baseScrollLeft + bars.left,
                right = baseScrollRight + bars.right,
                bottom = bars.bottom + extraBottomPx
            )
            if (binding.previewLandScroll != null) {
                binding.previewPinnedContainer.updatePadding(
                    left = basePreviewLeft + bars.left,
                    right = basePreviewRight
                )
                binding.previewLandScroll?.updatePadding(bottom = bars.bottom + extraBottomPx)
            } else {
                binding.previewPinnedContainer.updatePadding(
                    left = basePreviewLeft + bars.left,
                    right = basePreviewRight + bars.right
                )
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.toolbarAppearanceRoot)
    }

    private fun setupActions() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnResetAll.setOnClickListener {
            prefs.resetAllChromeCustomization()
            bindAllControls()
            applyVisualTheme()
            EvoToast.show(this, "Toolbar & address bar reset to defaults", Toast.LENGTH_SHORT)
        }

        binding.togglePreset.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            val preset = when (checkedId) {
                R.id.btnPresetCompact -> PrefsManager.ChromePreset.COMPACT
                R.id.btnPresetComfortable -> PrefsManager.ChromePreset.COMFORTABLE
                R.id.btnPresetDefault -> PrefsManager.ChromePreset.DEFAULT
                else -> return@addOnButtonCheckedListener
            }
            prefs.applyChromePreset(preset)
            bindAllControls()
            renderLivePreview(animated = true)
            updatePresetAndResetUi(SettingsDesign.resolveTheme(this, prefs))
        }

        binding.toggleBarPosition.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            if (checkedId == R.id.btnPosTop) {
                if (prefs.browserBarLayout != PrefsManager.BrowserBarLayout.TOP) {
                    lastBottomPrefLayout = prefs.browserBarLayout
                }
                prefs.browserBarLayout = PrefsManager.BrowserBarLayout.TOP
                binding.switchShowNavToolbar.visibility = View.GONE
            } else {
                val targetBottom = if (lastBottomPrefLayout == PrefsManager.BrowserBarLayout.BOTTOM) {
                    PrefsManager.BrowserBarLayout.BOTTOM
                } else {
                    PrefsManager.BrowserBarLayout.COMPACT
                }
                prefs.browserBarLayout = targetBottom
                binding.switchShowNavToolbar.visibility = View.VISIBLE
            }
            renderLivePreview(animated = true)
            SettingsDesign.stylePillToggleGroup(binding.toggleBarPosition, SettingsDesign.resolveTheme(this, prefs))
        }

        binding.switchShowNavToolbar.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            val target = if (isChecked) {
                PrefsManager.BrowserBarLayout.BOTTOM
            } else {
                PrefsManager.BrowserBarLayout.COMPACT
            }
            lastBottomPrefLayout = target
            if (prefs.browserBarLayout != PrefsManager.BrowserBarLayout.TOP) {
                prefs.browserBarLayout = target
                renderLivePreview(animated = true)
            }
        }
    }

    private fun setupSliders() {
        sliderRefs.clear()

        // Overall chrome scale (80% .. 125%)
        bindIntSlider(
            row = binding.rowChromeScale,
            label = "Browser chrome scale",
            min = 80,
            max = 125,
            defaultVal = PrefsManager.DEFAULT_CHROME_SCALE_PERCENT,
            unit = "%",
            getter = { prefs.chromeScalePercent },
            setter = { prefs.chromeScalePercent = it }
        )

        // Address Bar controls
        bindIntSlider(
            row = binding.rowAddrHeight,
            label = "Address bar height",
            min = 34,
            max = 60,
            defaultVal = PrefsManager.DEFAULT_ADDR_BAR_HEIGHT_DP,
            unit = "dp",
            getter = { prefs.addressBarHeightDp },
            setter = { prefs.addressBarHeightDp = it }
        )
        bindIntSlider(
            row = binding.rowAddrWidth,
            label = "Address bar width",
            min = 65,
            max = 100,
            defaultVal = PrefsManager.DEFAULT_ADDR_BAR_WIDTH_PERCENT,
            unit = "%",
            getter = { prefs.addressBarWidthPercent },
            setter = { prefs.addressBarWidthPercent = it }
        )
        bindHalfSpSlider(
            row = binding.rowAddrTextSize,
            label = "URL text size",
            minSp = 10.0f,
            maxSp = 19.0f,
            defaultSp = PrefsManager.DEFAULT_ADDR_URL_TEXT_SP,
            getter = { prefs.addressBarUrlTextSizeSp },
            setter = { prefs.addressBarUrlTextSizeSp = it }
        )
        bindIntSlider(
            row = binding.rowAddrIconSize,
            label = "Address bar icon size",
            min = 14,
            max = 28,
            defaultVal = PrefsManager.DEFAULT_ADDR_ICON_SIZE_DP,
            unit = "dp",
            getter = { prefs.addressBarIconSizeDp },
            setter = { prefs.addressBarIconSizeDp = it },
            onUserChanged = { refreshIndividualIconSliders() }
        )
        bindIntSlider(
            row = binding.rowAddrCornerRadius,
            label = "Address bar corner radius",
            min = 0,
            max = 32,
            defaultVal = PrefsManager.DEFAULT_ADDR_CORNER_RADIUS_DP,
            unit = "dp",
            getter = { prefs.addressBarCornerRadiusDp },
            setter = { prefs.addressBarCornerRadiusDp = it }
        )
        bindIntSlider(
            row = binding.rowAddrHPadding,
            label = "Horizontal padding",
            min = 0,
            max = 24,
            defaultVal = PrefsManager.DEFAULT_ADDR_H_PADDING_DP,
            unit = "dp",
            getter = { prefs.addressBarHorizontalPaddingDp },
            setter = { prefs.addressBarHorizontalPaddingDp = it }
        )
        bindIntSlider(
            row = binding.rowAddrElementSpacing,
            label = "Element spacing",
            min = 0,
            max = 14,
            defaultVal = PrefsManager.DEFAULT_ADDR_ELEMENT_SPACING_DP,
            unit = "dp",
            getter = { prefs.addressBarElementSpacingDp },
            setter = { prefs.addressBarElementSpacingDp = it }
        )

        // Toolbar controls
        bindIntSlider(
            row = binding.rowToolbarHeight,
            label = "Toolbar height",
            min = 32,
            max = 64,
            defaultVal = PrefsManager.DEFAULT_TOOLBAR_HEIGHT_DP,
            unit = "dp",
            getter = { prefs.toolbarHeightDp },
            setter = { prefs.toolbarHeightDp = it }
        )
        bindIntSlider(
            row = binding.rowToolbarNavIconSize,
            label = "Navigation icon size",
            min = 14,
            max = 28,
            defaultVal = PrefsManager.DEFAULT_TOOLBAR_NAV_ICON_DP,
            unit = "dp",
            getter = { prefs.toolbarNavIconSizeDp },
            setter = { prefs.toolbarNavIconSizeDp = it }
        )
        bindIntSlider(
            row = binding.rowToolbarButtonSpacing,
            label = "Button spacing",
            min = 0,
            max = 20,
            defaultVal = PrefsManager.DEFAULT_TOOLBAR_BUTTON_SPACING_DP,
            unit = "dp",
            getter = { prefs.toolbarButtonSpacingDp },
            setter = { prefs.toolbarButtonSpacingDp = it }
        )
        bindIntSlider(
            row = binding.rowToolbarHPadding,
            label = "Toolbar horizontal padding",
            min = 0,
            max = 28,
            defaultVal = PrefsManager.DEFAULT_TOOLBAR_H_PADDING_DP,
            unit = "dp",
            getter = { prefs.toolbarHorizontalPaddingDp },
            setter = { prefs.toolbarHorizontalPaddingDp = it }
        )
        bindIntSlider(
            row = binding.rowToolbarVPadding,
            label = "Toolbar vertical padding",
            min = 0,
            max = 16,
            defaultVal = PrefsManager.DEFAULT_TOOLBAR_V_PADDING_DP,
            unit = "dp",
            getter = { prefs.toolbarVerticalPaddingDp },
            setter = { prefs.toolbarVerticalPaddingDp = it }
        )
        bindIntSlider(
            row = binding.rowToolbarCornerRadius,
            label = "Toolbar corner radius",
            min = 0,
            max = 32,
            defaultVal = PrefsManager.DEFAULT_TOOLBAR_CORNER_RADIUS_DP,
            unit = "dp",
            getter = { prefs.toolbarCornerRadiusDp },
            setter = { prefs.toolbarCornerRadiusDp = it }
        )

        // Individual icon sizes (-1 = Auto follow main slider)
        bindIndividualIconSlider(
            row = binding.rowIconTabs,
            label = "Tabs icon",
            min = 14,
            max = 28,
            autoGetter = { prefs.addressBarIconSizeDp },
            getter = { prefs.iconSizeTabsDp },
            setter = { prefs.iconSizeTabsDp = it }
        )
        bindIndividualIconSlider(
            row = binding.rowIconShare,
            label = "Share icon",
            min = 14,
            max = 28,
            autoGetter = { prefs.addressBarIconSizeDp },
            getter = { prefs.iconSizeShareDp },
            setter = { prefs.iconSizeShareDp = it }
        )
        bindIndividualIconSlider(
            row = binding.rowIconShield,
            label = "Shield icon",
            min = 14,
            max = 30,
            autoGetter = { prefs.addressBarIconSizeDp + 8 },
            getter = { prefs.iconSizeShieldDp },
            setter = { prefs.iconSizeShieldDp = it }
        )
        bindIndividualIconSlider(
            row = binding.rowIconReload,
            label = "Reload icon",
            min = 14,
            max = 28,
            autoGetter = { prefs.addressBarIconSizeDp },
            getter = { prefs.iconSizeReloadDp },
            setter = { prefs.iconSizeReloadDp = it }
        )
        bindIndividualIconSlider(
            row = binding.rowIconMenu,
            label = "Menu icon",
            min = 14,
            max = 28,
            autoGetter = { prefs.addressBarIconSizeDp },
            getter = { prefs.iconSizeMenuDp },
            setter = { prefs.iconSizeMenuDp = it }
        )
        bindIndividualIconSlider(
            row = binding.rowIconLock,
            label = "Security / search icon",
            min = 12,
            max = 24,
            autoGetter = { (prefs.addressBarIconSizeDp - 1).coerceIn(12, 24) },
            getter = { prefs.iconSizeLockDp },
            setter = { prefs.iconSizeLockDp = it }
        )
    }

    private fun bindIntSlider(
        row: LayoutChromeSliderRowBinding,
        label: String,
        min: Int,
        max: Int,
        defaultVal: Int,
        unit: String,
        getter: () -> Int,
        setter: (Int) -> Unit,
        onUserChanged: (() -> Unit)? = null
    ) {
        row.tvSliderLabel.text = label
        row.seekSlider.max = max - min

        fun updateRowVisual(theme: SettingsDesign.Theme, value: Int) {
            row.tvSliderValue.text = if (unit == "%") "$value%" else "$value $unit"
            val isDefault = value == defaultVal
            row.btnSliderReset.isEnabled = !isDefault
            row.btnSliderReset.alpha = if (isDefault) 0.28f else 0.95f
            styleValueBadge(row, theme, highlighted = !isDefault)
        }

        val refresh: (SettingsDesign.Theme) -> Unit = { theme ->
            val v = getter().coerceIn(min, max)
            row.seekSlider.progress = v - min
            updateRowVisual(theme, v)
        }
        sliderRefs.add(SliderBindingRef(row, refresh))

        row.seekSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isBindingState || !fromUser) return
                val value = (min + progress).coerceIn(min, max)
                setter(value)
                val theme = SettingsDesign.resolveTheme(this@ToolbarAppearanceActivity, prefs)
                updateRowVisual(theme, value)
                onUserChanged?.invoke()
                updatePresetAndResetUi(theme)
                renderLivePreview(animated = false)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        row.btnSliderReset.setOnClickListener {
            setter(defaultVal)
            isBindingState = true
            row.seekSlider.progress = defaultVal - min
            isBindingState = false
            val theme = SettingsDesign.resolveTheme(this, prefs)
            updateRowVisual(theme, defaultVal)
            onUserChanged?.invoke()
            updatePresetAndResetUi(theme)
            renderLivePreview(animated = true)
        }
    }

    private fun bindHalfSpSlider(
        row: LayoutChromeSliderRowBinding,
        label: String,
        minSp: Float,
        maxSp: Float,
        defaultSp: Float,
        getter: () -> Float,
        setter: (Float) -> Unit
    ) {
        row.tvSliderLabel.text = label
        val steps = ((maxSp - minSp) * 2f).roundToInt()
        row.seekSlider.max = steps

        fun formatSp(v: Float): String {
            return if (kotlin.math.abs(v - v.roundToInt()) < 0.05f) {
                "${v.roundToInt()} sp"
            } else {
                String.format(Locale.US, "%.1f sp", v)
            }
        }

        fun updateRowVisual(theme: SettingsDesign.Theme, valueSp: Float) {
            row.tvSliderValue.text = formatSp(valueSp)
            val isDefault = kotlin.math.abs(valueSp - defaultSp) < 0.05f
            row.btnSliderReset.isEnabled = !isDefault
            row.btnSliderReset.alpha = if (isDefault) 0.28f else 0.95f
            styleValueBadge(row, theme, highlighted = !isDefault)
        }

        val refresh: (SettingsDesign.Theme) -> Unit = { theme ->
            val v = getter().coerceIn(minSp, maxSp)
            row.seekSlider.progress = ((v - minSp) * 2f).roundToInt().coerceIn(0, steps)
            updateRowVisual(theme, v)
        }
        sliderRefs.add(SliderBindingRef(row, refresh))

        row.seekSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isBindingState || !fromUser) return
                val valueSp = (minSp + progress * 0.5f).coerceIn(minSp, maxSp)
                setter(valueSp)
                val theme = SettingsDesign.resolveTheme(this@ToolbarAppearanceActivity, prefs)
                updateRowVisual(theme, valueSp)
                updatePresetAndResetUi(theme)
                renderLivePreview(animated = false)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        row.btnSliderReset.setOnClickListener {
            setter(defaultSp)
            isBindingState = true
            row.seekSlider.progress = ((defaultSp - minSp) * 2f).roundToInt().coerceIn(0, steps)
            isBindingState = false
            val theme = SettingsDesign.resolveTheme(this, prefs)
            updateRowVisual(theme, defaultSp)
            updatePresetAndResetUi(theme)
            renderLivePreview(animated = true)
        }
    }

    private fun bindIndividualIconSlider(
        row: LayoutChromeSliderRowBinding,
        label: String,
        min: Int,
        max: Int,
        autoGetter: () -> Int,
        getter: () -> Int,
        setter: (Int) -> Unit
    ) {
        row.tvSliderLabel.text = label
        row.seekSlider.max = max - min

        fun updateRowVisual(theme: SettingsDesign.Theme, overrideVal: Int) {
            val isAuto = overrideVal < 0
            val shown = if (isAuto) autoGetter().coerceIn(min, max) else overrideVal.coerceIn(min, max)
            row.tvSliderValue.text = if (isAuto) "Auto ($shown dp)" else "$shown dp"
            row.btnSliderReset.isEnabled = !isAuto
            row.btnSliderReset.alpha = if (isAuto) 0.28f else 0.95f
            styleValueBadge(row, theme, highlighted = !isAuto)
        }

        val refresh: (SettingsDesign.Theme) -> Unit = { theme ->
            val overrideVal = getter()
            val shown = if (overrideVal < 0) autoGetter().coerceIn(min, max) else overrideVal.coerceIn(min, max)
            row.seekSlider.progress = shown - min
            updateRowVisual(theme, overrideVal)
        }
        sliderRefs.add(SliderBindingRef(row, refresh))

        row.seekSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isBindingState || !fromUser) return
                val value = (min + progress).coerceIn(min, max)
                setter(value)
                val theme = SettingsDesign.resolveTheme(this@ToolbarAppearanceActivity, prefs)
                updateRowVisual(theme, value)
                updatePresetAndResetUi(theme)
                renderLivePreview(animated = false)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        row.btnSliderReset.setOnClickListener {
            setter(-1)
            val fallback = autoGetter().coerceIn(min, max)
            isBindingState = true
            row.seekSlider.progress = fallback - min
            isBindingState = false
            val theme = SettingsDesign.resolveTheme(this, prefs)
            updateRowVisual(theme, -1)
            updatePresetAndResetUi(theme)
            renderLivePreview(animated = true)
        }
    }

    private fun refreshIndividualIconSliders() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        isBindingState = true
        sliderRefs.takeLast(6).forEach { it.refresh(theme) }
        isBindingState = false
    }

    private fun styleValueBadge(
        row: LayoutChromeSliderRowBinding,
        theme: SettingsDesign.Theme,
        highlighted: Boolean
    ) {
        val density = resources.displayMetrics.density
        row.tvSliderValue.setTextColor(if (highlighted) theme.accent else theme.secondaryText)
        row.tvSliderValue.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(if (highlighted) theme.accentTintBg else theme.selectorTrackColor)
            if (highlighted) {
                setStroke((0.8f * density).roundToInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(theme.accent, 90))
            }
        }
        row.btnSliderReset.imageTintList = ColorStateList.valueOf(
            if (highlighted) theme.accent else theme.secondaryText
        )
    }

    private fun bindAllControls() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        isBindingState = true

        val layout = prefs.browserBarLayout
        if (layout == PrefsManager.BrowserBarLayout.TOP) {
            binding.toggleBarPosition.check(R.id.btnPosTop)
            binding.switchShowNavToolbar.visibility = View.GONE
        } else {
            lastBottomPrefLayout = layout
            binding.toggleBarPosition.check(R.id.btnPosBottom)
            binding.switchShowNavToolbar.visibility = View.VISIBLE
            binding.switchShowNavToolbar.isChecked = layout == PrefsManager.BrowserBarLayout.BOTTOM
        }

        sliderRefs.forEach { it.refresh(theme) }
        updatePresetAndResetUi(theme)

        isBindingState = false
    }

    private fun updatePresetAndResetUi(theme: SettingsDesign.Theme) {
        val wasBinding = isBindingState
        isBindingState = true
        val preset = prefs.detectChromePreset()
        when (preset) {
            PrefsManager.ChromePreset.COMPACT -> binding.togglePreset.check(R.id.btnPresetCompact)
            PrefsManager.ChromePreset.DEFAULT -> binding.togglePreset.check(R.id.btnPresetDefault)
            PrefsManager.ChromePreset.COMFORTABLE -> binding.togglePreset.check(R.id.btnPresetComfortable)
            null -> binding.togglePreset.clearChecked()
        }
        binding.tvActivePresetBadge.text = when (preset) {
            PrefsManager.ChromePreset.COMPACT -> "Compact"
            PrefsManager.ChromePreset.DEFAULT -> "Default"
            PrefsManager.ChromePreset.COMFORTABLE -> "Comfortable"
            null -> "Custom"
        }
        SettingsDesign.stylePillToggleGroup(binding.togglePreset, theme)

        val isDefault = preset == PrefsManager.ChromePreset.DEFAULT
        binding.btnResetAll.isEnabled = !isDefault
        binding.btnResetAll.alpha = if (isDefault) 0.45f else 1f
        isBindingState = wasBinding
    }

    private fun applyVisualTheme() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        SettingsDesign.applyChrome(
            activity = this,
            root = binding.toolbarAppearanceRoot,
            topAppBar = binding.toolbarAppearanceTopBar,
            titleView = binding.tvTitle,
            backButton = binding.btnBack,
            theme = theme
        )
        binding.livePreviewCard.cardToolbarLivePreview.background =
            SettingsDesign.makeSectionContainer(this, theme)
        binding.cardPresetsPlacement.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardAddressBarControls.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardToolbarControls.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardIndividualIcons.background = SettingsDesign.makeSectionContainer(this, theme)

        SettingsDesign.applyHierarchy(
            binding.toolbarAppearanceContent,
            theme,
            skipIds = setOf(R.id.cardToolbarLivePreview)
        )
        binding.previewDivider.setBackgroundColor(theme.dividerColor)

        SettingsDesign.styleButtonOutlined(binding.btnResetAll, theme, primaryAccent = true)
        SettingsDesign.stylePillToggleGroup(binding.togglePreset, theme)
        SettingsDesign.stylePillToggleGroup(binding.toggleBarPosition, theme)
        SettingsDesign.styleSwitch(binding.switchShowNavToolbar, theme)

        sliderRefs.forEach { ref ->
            SettingsDesign.styleSeekBar(ref.row.seekSlider, theme)
            ref.row.tvSliderLabel.setTextColor(theme.primaryText)
            ref.refresh(theme)
        }
        updatePresetAndResetUi(theme)
        renderLivePreview(animated = false)
    }

    private fun renderLivePreview(animated: Boolean) {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        val badge = "${prefs.effectiveAddressBarHeightDp().roundToInt()}dp · ${prefs.chromeScalePercent}%"
        SettingsLivePreviewRenderer.render(
            context = this,
            prefs = prefs,
            preview = binding.livePreviewCard,
            theme = theme,
            animated = animated,
            showExtraWidgets = false,
            badgeOverride = badge
        )
    }
}
