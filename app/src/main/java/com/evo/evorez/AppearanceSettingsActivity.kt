package com.evo.evorez

import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.evo.evorez.databinding.ActivityAppearanceSettingsBinding
import com.evo.evorez.ui.EvoToast
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign
import com.evo.evorez.ui.SettingsLivePreviewRenderer
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

class AppearanceSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppearanceSettingsBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false
    private var isDraggingTransparency = false

    private val customFontLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val result = try {
                FontManager.importCustomFont(this@AppearanceSettingsActivity, uri)
            } catch (t: Throwable) {
                FontManager.ImportResult.Failure(t.message ?: "Could not read selected font file")
            }
            if (isFinishing || isDestroyed) return@launch
            when (result) {
                is FontManager.ImportResult.Success -> {
                    EvoToast.show(
                        this@AppearanceSettingsActivity,(this@AppearanceSettingsActivity).getString(R.string.applied_custom_font_result_displayname, result.displayName),
                        Toast.LENGTH_SHORT
                    )
                }
                is FontManager.ImportResult.Failure -> {
                    EvoToast.show(this@AppearanceSettingsActivity, result.message, Toast.LENGTH_LONG)
                }
            }
            applyFontUiState(applyTree = true)
            renderPreview(animated = false)
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (isFinishing || isDestroyed || isDraggingTransparency) return@OnSharedPreferenceChangeListener
        if (key == PrefsManager.KEY_APP_FONT ||
            key == PrefsManager.KEY_CUSTOM_FONT_PATH ||
            key == PrefsManager.KEY_CUSTOM_FONT_NAME
        ) {
            FontManager.invalidateCache()
        }
        runOnUiThread {
            if (!isFinishing && !isDestroyed) {
                bindState()
                applyVisualTheme()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        prefs = PrefsManager(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityAppearanceSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        SettingsDesign.applyEdgeToEdgeInsets(
            root = binding.appearanceRoot,
            topAppBar = binding.appearanceTopBar,
            scrollTarget = binding.appearanceScroll
        )
        bindState()
        applyVisualTheme()
        setupListeners()
        prefs.registerListener(prefListener)
    }

    override fun onResume() {
        super.onResume()
        bindState()
        applyVisualTheme()
        FontManager.applyToViewTree(window.decorView, this, "AppearanceSettingsActivity")
    }

    override fun onDestroy() {
        prefs.unregisterListener(prefListener)
        super.onDestroy()
    }

    private fun bindState() {
        isBindingState = true
        when (prefs.themeMode) {
            PrefsManager.ThemeMode.SYSTEM -> binding.toggleTheme.check(R.id.btnThemeSystem)
            PrefsManager.ThemeMode.DARK -> binding.toggleTheme.check(R.id.btnThemeDark)
            PrefsManager.ThemeMode.LIGHT -> binding.toggleTheme.check(R.id.btnThemeLight)
        }
        when (prefs.globalSurfaceStyle) {
            PrefsManager.SurfaceStyle.LIQUID_GLASS -> binding.toggleSurfaceStyle.check(R.id.btnSurfaceEvoBlur)
            PrefsManager.SurfaceStyle.OPAQUE -> binding.toggleSurfaceStyle.check(R.id.btnSurfaceOpaque)
        }
        when (prefs.glassTintMode) {
            PrefsManager.GlassTintMode.ACCENT -> binding.toggleGlassTint.check(R.id.btnGlassTintAccent)
            PrefsManager.GlassTintMode.NEUTRAL -> binding.toggleGlassTint.check(R.id.btnGlassTintNeutral)
        }
        // Surface Tint works in BOTH Evo Blur AND Opaque modes
        binding.rowGlassTint.visibility = View.VISIBLE
        val isBlur = prefs.globalSurfaceStyle.isBlurLike()
        binding.layoutBlurTransparency.visibility = if (isBlur) View.VISIBLE else View.GONE
        val transparency = prefs.evoBlurTransparency
        binding.seekBlurTransparency.progress = transparency
        binding.tvBlurTransparencyValue.text = "$transparency%"
        val barSize = prefs.elementSizeScalePercent
        binding.seekAddressBarSize.progress = barSize - 70
        binding.tvAddressBarSizeValue.text = "$barSize%"
        binding.switchGlow.isChecked = prefs.opaqueRimGlowEnabled
        isBindingState = false
    }

    private fun applyVisualTheme() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        SettingsDesign.applyChrome(
            activity = this,
            root = binding.appearanceRoot,
            topAppBar = binding.appearanceTopBar,
            titleView = binding.tvTitle,
            backButton = binding.btnBack,
            theme = theme
        )
        listOf(
            binding.appearancePreviewCard.cardToolbarLivePreview,
            binding.cardThemeColor,
            binding.cardSurfaces,
            binding.cardTypography
        ).forEach { card ->
            card.background = SettingsDesign.makeSectionContainer(this, theme)
        }
        SettingsDesign.applyHierarchy(
            binding.appearanceContent,
            theme,
            skipIds = setOf(R.id.previewDeviceFrame)
        )
        applySwatches(theme)
        applyFontUiState(applyTree = false)
        renderPreview(animated = false)
    }

    private fun renderPreview(animated: Boolean) {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        SettingsLivePreviewRenderer.render(
            context = this,
            prefs = prefs,
            preview = binding.appearancePreviewCard,
            theme = theme,
            animated = animated,
            showExtraWidgets = true
        )
    }

    private fun applySwatches(theme: SettingsDesign.Theme) {
        val active = prefs.accentTheme
        val monoColor = if (theme.isNight) Color.parseColor("#E5E7EB") else Color.parseColor("#181A20")
        SettingsDesign.styleCircularSwatch(
            ringView = binding.swatchBlueRing,
            dotView = binding.swatchBlueDot,
            checkView = binding.swatchBlueCheck,
            labelView = binding.swatchBlueLabel,
            swatchColor = Color.parseColor("#0A84FF"),
            isSelected = active == PrefsManager.AccentTheme.BLACK_BLUE,
            theme = theme
        )
        SettingsDesign.styleCircularSwatch(
            ringView = binding.swatchRedRing,
            dotView = binding.swatchRedDot,
            checkView = binding.swatchRedCheck,
            labelView = binding.swatchRedLabel,
            swatchColor = Color.parseColor("#FF3B30"),
            isSelected = active == PrefsManager.AccentTheme.BLACK_RED,
            theme = theme
        )
        SettingsDesign.styleCircularSwatch(
            ringView = binding.swatchGreenRing,
            dotView = binding.swatchGreenDot,
            checkView = binding.swatchGreenCheck,
            labelView = binding.swatchGreenLabel,
            swatchColor = Color.parseColor("#34C759"),
            isSelected = active == PrefsManager.AccentTheme.BLACK_GREEN,
            theme = theme
        )
        SettingsDesign.styleCircularSwatch(
            ringView = binding.swatchPurpleRing,
            dotView = binding.swatchPurpleDot,
            checkView = binding.swatchPurpleCheck,
            labelView = binding.swatchPurpleLabel,
            swatchColor = Color.parseColor("#AF52DE"),
            isSelected = active == PrefsManager.AccentTheme.BLACK_PURPLE,
            theme = theme
        )
        SettingsDesign.styleCircularSwatch(
            ringView = binding.swatchMonoRing,
            dotView = binding.swatchMonoDot,
            checkView = binding.swatchMonoCheck,
            labelView = binding.swatchMonoLabel,
            swatchColor = monoColor,
            isSelected = active == PrefsManager.AccentTheme.BLACK_WHITE,
            theme = theme
        )
    }

    private fun applyFontUiState(applyTree: Boolean) {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        val density = resources.displayMetrics.density
        val activeFont = prefs.appFont
        val customPath = prefs.customFontPath
        val hasCustomFont = customPath.isNotBlank() && File(customPath).isFile

        binding.tvAppFontSummary.text =
            if (activeFont == PrefsManager.AppFont.CUSTOM && prefs.customFontName.isNotBlank()) {
                prefs.customFontName
            } else {
                activeFont.label
            }

        val chips = listOf(
            binding.chipFontSystem to PrefsManager.AppFont.SYSTEM_DEFAULT,
            binding.chipFontNewRoman to PrefsManager.AppFont.NEW_ROMAN,
            binding.chipFontTypewriter to PrefsManager.AppFont.TYPEWRITER,
            binding.chipFontModernDisplay to PrefsManager.AppFont.MODERN_DISPLAY,
            binding.chipFontCustom to PrefsManager.AppFont.CUSTOM
        )
        chips.forEach { (chip, font) ->
            val selected = activeFont == font
            chip.typeface = FontManager.getPreviewTypeface(this, font, weight = 500, italic = false)
            chip.setTextColor(if (selected) theme.accent else theme.secondaryText)
            chip.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * density
                setColor(if (selected) theme.accentTintBg else theme.selectorTrackColor)
                if (selected) {
                    setStroke((1f * density).roundToInt().coerceAtLeast(1), theme.accent)
                }
            }
        }

        binding.tvFontPreviewSample.typeface =
            FontManager.getPreviewTypeface(this, activeFont, weight = 400, italic = false)
        binding.tvFontPreviewSample.setTextColor(theme.secondaryText)

        if (hasCustomFont || activeFont == PrefsManager.AppFont.CUSTOM) {
            binding.tvCustomFontFile.visibility = View.VISIBLE
            binding.tvCustomFontFile.text = if (hasCustomFont) {
                getString(R.string.font_imported, prefs.customFontName.ifBlank { "custom_app_font.ttf" })
            } else {
                getString(R.string.font_not_imported)
            }
        } else {
            binding.tvCustomFontFile.visibility = View.GONE
        }

        SettingsDesign.styleButtonOutlined(binding.btnImportCustomFont, theme, primaryAccent = true)
        SettingsDesign.styleButtonOutlined(binding.btnResetAppFont, theme, primaryAccent = false)
        val canReset = activeFont != PrefsManager.AppFont.SYSTEM_DEFAULT || hasCustomFont
        binding.btnResetAppFont.isEnabled = canReset
        binding.btnResetAppFont.alpha = if (canReset) 1f else 0.45f

        if (applyTree) {
            FontManager.applyToViewTree(window.decorView, this, "AppearanceSettingsActivity")
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.toggleTheme.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            val newTheme = when (checkedId) {
                R.id.btnThemeLight -> PrefsManager.ThemeMode.LIGHT
                R.id.btnThemeSystem -> PrefsManager.ThemeMode.SYSTEM
                else -> PrefsManager.ThemeMode.DARK
            }
            if (prefs.themeMode != newTheme) {
                prefs.themeMode = newTheme
                prefs.applyTheme()
                applyVisualTheme()
            }
        }

        val selectAccent: (PrefsManager.AccentTheme) -> Unit = { accent ->
            if (prefs.accentTheme != accent) {
                prefs.accentTheme = accent
                applyVisualTheme()
            }
        }
        binding.swatchBlue.setOnClickListener { selectAccent(PrefsManager.AccentTheme.BLACK_BLUE) }
        binding.swatchRed.setOnClickListener { selectAccent(PrefsManager.AccentTheme.BLACK_RED) }
        binding.swatchGreen.setOnClickListener { selectAccent(PrefsManager.AccentTheme.BLACK_GREEN) }
        binding.swatchPurple.setOnClickListener { selectAccent(PrefsManager.AccentTheme.BLACK_PURPLE) }
        binding.swatchMono.setOnClickListener { selectAccent(PrefsManager.AccentTheme.BLACK_WHITE) }

        binding.toggleSurfaceStyle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            val targetStyle = when (checkedId) {
                R.id.btnSurfaceEvoBlur -> PrefsManager.SurfaceStyle.LIQUID_GLASS
                else -> PrefsManager.SurfaceStyle.OPAQUE
            }
            if (targetStyle == PrefsManager.SurfaceStyle.LIQUID_GLASS && prefs.liteModeEnabled) {
                prefs.liteModeEnabled = false
            }
            prefs.globalSurfaceStyle = targetStyle
            binding.layoutBlurTransparency.visibility =
                if (targetStyle.isBlurLike()) View.VISIBLE else View.GONE
            applyVisualTheme()
        }

        binding.toggleGlassTint.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.glassTintMode = when (checkedId) {
                R.id.btnGlassTintNeutral -> PrefsManager.GlassTintMode.NEUTRAL
                else -> PrefsManager.GlassTintMode.ACCENT
            }
            applyVisualTheme()
        }

        binding.seekBlurTransparency.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isBindingState) return
                val clamped = progress.coerceIn(0, 300)
                binding.tvBlurTransparencyValue.text = "$clamped%"
                prefs.evoBlurTransparency = clamped
                renderPreview(animated = false)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isDraggingTransparency = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                isDraggingTransparency = false
            }
        })

        binding.seekAddressBarSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isBindingState) return
                val clamped = (70 + progress).coerceIn(70, 150)
                binding.tvAddressBarSizeValue.text = "$clamped%"
                prefs.elementSizeScalePercent = clamped
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.switchGlow.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.opaqueRimGlowEnabled = isChecked
                renderPreview(animated = false)
            }
        }

        val selectFont: (PrefsManager.AppFont) -> Unit = { font ->
            if (font == PrefsManager.AppFont.CUSTOM &&
                (prefs.customFontPath.isBlank() || !File(prefs.customFontPath).isFile)
            ) {
                openCustomFontPicker()
            } else {
                prefs.appFont = font
                FontManager.invalidateCache()
                applyFontUiState(applyTree = true)
                renderPreview(animated = false)
            }
        }
        binding.chipFontSystem.setOnClickListener { selectFont(PrefsManager.AppFont.SYSTEM_DEFAULT) }
        binding.chipFontNewRoman.setOnClickListener { selectFont(PrefsManager.AppFont.NEW_ROMAN) }
        binding.chipFontTypewriter.setOnClickListener { selectFont(PrefsManager.AppFont.TYPEWRITER) }
        binding.chipFontModernDisplay.setOnClickListener { selectFont(PrefsManager.AppFont.MODERN_DISPLAY) }
        binding.chipFontCustom.setOnClickListener { selectFont(PrefsManager.AppFont.CUSTOM) }

        binding.btnImportCustomFont.setOnClickListener { openCustomFontPicker() }

        binding.btnResetAppFont.setOnClickListener {
            prefs.resetAppFont(this)
            FontManager.invalidateCache()
            applyFontUiState(applyTree = true)
            renderPreview(animated = false)
            EvoToast.show(this,R.string.reset_to_system_default_font, Toast.LENGTH_SHORT)
        }
    }

    private fun openCustomFontPicker() {
        customFontLauncher.launch(
            arrayOf(
                "font/ttf",
                "font/otf",
                "application/x-font-ttf",
                "application/x-font-otf",
                "application/font-sfnt",
                "*/*"
            )
        )
    }
}
