package com.evo.evorez

import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.evo.evorez.databinding.ActivitySetupBinding
import com.evo.evorez.downloads.ApkInstallHelper
import com.evo.evorez.downloads.EvoUpdateChecker
import com.evo.evorez.ui.EvoGlassHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class SetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySetupBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false

    private val updateUnknownSourcesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (::apkInstallHelper.isInitialized) {
            apkInstallHelper.onUnknownSourcesSettingsReturned()
        }
    }

    private val updateInstallerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (::apkInstallHelper.isInitialized) {
            apkInstallHelper.onInstallerResult(result.resultCode)
        }
    }

    private lateinit var apkInstallHelper: ApkInstallHelper

    private val pickBgImageLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            lifecycleScope.launch {
                val result = prefs.saveWallpaperFromUri(this@SetupActivity, uri)
                if (isDestroyed) return@launch
                when (result) {
                    is ImageImporter.ImportResult.Success -> {
                        prefs.homeBackgroundMode = PrefsManager.HomeBackgroundMode.WALLPAPER
                        updateWallpaperRowState()
                        updateStartPageSummary()
                        Toast.makeText(
                            this@SetupActivity,
                            "Start Page wallpaper saved",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    is ImageImporter.ImportResult.Failure -> {
                        updateWallpaperRowState()
                        updateStartPageSummary()
                        updateAboutDebugLogUi()
                        Toast.makeText(
                            this@SetupActivity,
                            result.message,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = PrefsManager(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivitySetupBinding.inflate(layoutInflater)
        setContentView(binding.root)
        apkInstallHelper = ApkInstallHelper(
            activity = this,
            prefs = prefs,
            unknownSourcesLauncher = updateUnknownSourcesLauncher,
            installerLauncher = updateInstallerLauncher
        )

        applySystemBarInsets()
        bindInitialState()
        applyVisualTheme()
        setupListeners()
    }

    private fun applySystemBarInsets() {
        val baseDockMargin = (18 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.setupRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.setupRoot.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right
            )
            binding.setupScroll.updatePadding(bottom = bars.bottom)

            val lp = binding.floatingBottomDock.layoutParams as FrameLayout.LayoutParams
            lp.bottomMargin = bars.bottom + baseDockMargin
            binding.floatingBottomDock.layoutParams = lp
            insets
        }
        ViewCompat.requestApplyInsets(binding.setupRoot)
    }

    private fun isNightUi(): Boolean {
        return when (prefs.themeMode) {
            PrefsManager.ThemeMode.DARK -> true
            PrefsManager.ThemeMode.LIGHT -> false
            PrefsManager.ThemeMode.SYSTEM ->
                (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun applyVisualTheme() {
        val blurEnabled = EvoGlassHelper.canUseRealBlur(this, prefs)
        val accent = prefs.accentTheme
        val isNight = isNightUi()

        val bgColor = if (isNight) Color.BLACK else Color.parseColor("#F2F2F7")
        val primaryText = if (isNight) Color.WHITE else Color.BLACK
        val secondaryText = if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val dividerColor = if (isNight) Color.argb(46, 255, 255, 255) else Color.argb(26, 0, 0, 0)

        binding.setupRoot.setBackgroundColor(bgColor)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNight
            isAppearanceLightNavigationBars = !isNight
        }

        binding.cardAppearance.background = EvoGlassHelper.makeGlassSurface(
            this, isNight, 22f
        )
        binding.cardBehavior.background = EvoGlassHelper.makeGlassSurface(
            this, isNight, 22f
        )
        binding.cardBrowserCustom.background = EvoGlassHelper.makeGlassSurface(
            this, isNight, 22f
        )
        binding.cardAbout.background = EvoGlassHelper.makeGlassSurface(
            this, isNight, 22f
        )
        EvoGlassHelper.applyBlurSurface(
            blurView = binding.floatingBottomDock,
            target = binding.setupBlurTarget,
            windowBackground = window.decorView.background,
            isDark = isNight,
            cornerDp = 28f,
            blurEnabled = blurEnabled,
            shadowDp = 3f
        )

        EvoGlassHelper.applyTextAndIconTheme(
            root = binding.setupContentColumn,
            primaryText = primaryText,
            secondaryText = secondaryText,
            dividerColor = dividerColor
        )

        val (btnBg, btnFg) = when (accent) {
            PrefsManager.AccentTheme.BLACK_RED -> Color.parseColor("#FF3B30") to Color.WHITE
            PrefsManager.AccentTheme.BLACK_GREEN -> Color.parseColor("#34C759") to Color.WHITE
            PrefsManager.AccentTheme.BLACK_PURPLE -> Color.parseColor("#AF52DE") to Color.WHITE
            PrefsManager.AccentTheme.BLACK_BLUE -> Color.parseColor("#0A84FF") to Color.WHITE
            PrefsManager.AccentTheme.BLACK_WHITE -> if (isNight) {
                Color.WHITE to Color.BLACK
            } else {
                Color.parseColor("#1C1C1E") to Color.WHITE
            }
        }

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
            binding.toggleAccentTheme,
            binding.toggleTheme,
            binding.toggleGlassMode,
            binding.toggleGlassTint,
            binding.toggleHomeLayout
        ).forEach { group ->
            for (i in 0 until group.childCount) {
                val btn = group.getChildAt(i) as? MaterialButton ?: continue
                btn.backgroundTintList = toggleBg
                btn.setTextColor(toggleFg)
                btn.strokeColor = toggleStroke
            }
        }

        binding.ivSetupBrand.imageTintList = null
        binding.btnBackToBrowser.backgroundTintList = ColorStateList.valueOf(btnBg)
        binding.btnBackToBrowser.setTextColor(btnFg)
        binding.btnBackToBrowser.iconTint = null
        binding.btnPinShortcut.iconTint = ColorStateList.valueOf(primaryText)
        binding.btnCopyDebugLog.strokeColor = toggleStroke
        binding.btnCopyDebugLog.setTextColor(btnBg)
        binding.btnClearDebugLog.strokeColor = toggleStroke
        binding.btnClearDebugLog.setTextColor(secondaryText)
    }

    override fun onResume() {
        super.onResume()
        updateToolbarSummary()
        updateStartPageSummary()
        updatePrivacySearchSummary()
        updateWallpaperRowState()
        updateAboutDebugLogUi()
        isBindingState = true
        when (prefs.homepageLayout) {
            PrefsManager.HomepageLayout.COMPACT -> binding.toggleHomeLayout.check(R.id.btnLayoutCompact)
            PrefsManager.HomepageLayout.MINIMAL -> binding.toggleHomeLayout.check(R.id.btnLayoutMinimal)
            PrefsManager.HomepageLayout.CUSTOM -> binding.toggleHomeLayout.check(R.id.btnLayoutCustom)
        }
        binding.switchYoutubeChip.isChecked = prefs.showYoutubeSearchChip
        isBindingState = false
    }

    private fun updatePrivacySearchSummary() {
        val cookieLabel = when (prefs.cookiePolicy) {
            PrefsManager.CookiePolicy.ALLOW_ALL -> "Accept All"
            PrefsManager.CookiePolicy.BLOCK_THIRD_PARTY -> "No 3rd-Party"
            PrefsManager.CookiePolicy.CLEAR_ON_EXIT -> "Auto-Clear"
        }
        binding.tvPrivacySearchSummary.text = "${prefs.searchEngine.label} · $cookieLabel"
    }

    private fun updateStartPageSummary() {
        val bg = when (prefs.homeBackgroundMode) {
            PrefsManager.HomeBackgroundMode.AMBIENT -> "Ambient"
            PrefsManager.HomeBackgroundMode.WALLPAPER -> "Wallpaper"
            PrefsManager.HomeBackgroundMode.SOLID -> "Solid"
        }
        val search = when (prefs.homeSearchPosition) {
            PrefsManager.HomeSearchPosition.CENTER -> "Center search"
            PrefsManager.HomeSearchPosition.BOTTOM -> "Bottom search"
            PrefsManager.HomeSearchPosition.TOP -> "Top search"
        }
        binding.tvStartPageSummary.text = "$bg · $search · ${prefs.homeFavoritesColumns} cols"
    }

    private fun updateToolbarSummary() {
        val layoutLabel = when (prefs.browserBarLayout) {
            PrefsManager.BrowserBarLayout.COMPACT -> getString(R.string.layout_compact)
            PrefsManager.BrowserBarLayout.BOTTOM -> getString(R.string.layout_bottom)
            PrefsManager.BrowserBarLayout.TOP -> getString(R.string.layout_top)
        }
        val gapLabel = when (prefs.barEdgeGap) {
            PrefsManager.BarEdgeGap.FLUSH -> getString(R.string.bar_edge_gap_flush)
            PrefsManager.BarEdgeGap.SMALL -> getString(R.string.bar_edge_gap_small)
            PrefsManager.BarEdgeGap.DEFAULT -> getString(R.string.bar_edge_gap_default)
        }
        val scrollLabel = when (prefs.scrollToolbarMode) {
            PrefsManager.ScrollToolbarMode.MINIMIZE -> getString(R.string.scroll_toolbar_minimize)
            PrefsManager.ScrollToolbarMode.HIDE -> getString(R.string.scroll_toolbar_hide)
            PrefsManager.ScrollToolbarMode.OFF -> getString(R.string.scroll_toolbar_off)
        }
        binding.tvToolbarSummary.text = "$layoutLabel · $gapLabel · $scrollLabel"
    }

    private fun updateWallpaperRowState() {
        val hasWallpaper = prefs.homepageBgUri.isNotBlank()
        binding.tvAppearanceWallpaperState.text = if (hasWallpaper) {
            "Custom photo active · Dim ${prefs.wallpaperDimPercent}% · Blur ${prefs.wallpaperBlurRadius}"
        } else {
            "Default theme"
        }
        binding.layoutWallpaperControls.visibility = if (hasWallpaper) android.view.View.VISIBLE else android.view.View.GONE
        binding.seekWallpaperDim.progress = prefs.wallpaperDimPercent
        binding.tvWallpaperDimLabel.text = "Background Dim: ${prefs.wallpaperDimPercent}%"
        binding.seekWallpaperBlur.progress = prefs.wallpaperBlurRadius
        binding.tvWallpaperBlurLabel.text = "Background Blur: ${prefs.wallpaperBlurRadius}"
    }

    private fun showWallpaperDialog() {
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("Start Page Wallpaper")
            .setMessage("Choose a photo for your Evo Start Page background. It will be saved privately and scaled for your screen.")
            .setPositiveButton("Choose Photo") { _, _ ->
                pickBgImageLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
            .setNegativeButton(android.R.string.cancel, null)

        if (prefs.homepageBgUri.isNotBlank()) {
            builder.setNeutralButton(R.string.pref_wallpaper_remove) { _, _ ->
                prefs.clearWallpaper(this)
                prefs.homeBackgroundMode = PrefsManager.HomeBackgroundMode.SOLID
                updateWallpaperRowState()
                updateStartPageSummary()
                Toast.makeText(this, "Wallpaper removed", Toast.LENGTH_SHORT).show()
            }
        }
        builder.show()
    }

    private fun bindInitialState() {
        isBindingState = true

        when (prefs.accentTheme) {
            PrefsManager.AccentTheme.BLACK_RED -> binding.toggleAccentTheme.check(R.id.btnAccentRed)
            PrefsManager.AccentTheme.BLACK_GREEN -> binding.toggleAccentTheme.check(R.id.btnAccentGreen)
            PrefsManager.AccentTheme.BLACK_PURPLE -> binding.toggleAccentTheme.check(R.id.btnAccentPurple)
            PrefsManager.AccentTheme.BLACK_BLUE -> binding.toggleAccentTheme.check(R.id.btnAccentBlue)
            PrefsManager.AccentTheme.BLACK_WHITE -> binding.toggleAccentTheme.check(R.id.btnAccentWhite)
        }

        binding.switchImmersive.isChecked = prefs.immersiveMode
        binding.switchKeepScreenOn.isChecked = prefs.keepScreenOn
        when (prefs.glassMode) {
            PrefsManager.GlassMode.OFF -> binding.toggleGlassMode.check(R.id.btnGlassOff)
            PrefsManager.GlassMode.SUBTLE -> binding.toggleGlassMode.check(R.id.btnGlassSubtle)
            PrefsManager.GlassMode.STRONG -> binding.toggleGlassMode.check(R.id.btnGlassStrong)
        }
        when (prefs.glassTintMode) {
            PrefsManager.GlassTintMode.ACCENT -> binding.toggleGlassTint.check(R.id.btnGlassTintAccent)
            PrefsManager.GlassTintMode.NEUTRAL -> binding.toggleGlassTint.check(R.id.btnGlassTintNeutral)
        }
        updateToolbarSummary()

        when (prefs.themeMode) {
            PrefsManager.ThemeMode.SYSTEM -> binding.toggleTheme.check(R.id.btnThemeSystem)
            PrefsManager.ThemeMode.DARK -> binding.toggleTheme.check(R.id.btnThemeDark)
            PrefsManager.ThemeMode.LIGHT -> binding.toggleTheme.check(R.id.btnThemeLight)
        }

        updatePrivacySearchSummary()

        when (prefs.homepageLayout) {
            PrefsManager.HomepageLayout.COMPACT -> binding.toggleHomeLayout.check(R.id.btnLayoutCompact)
            PrefsManager.HomepageLayout.MINIMAL -> binding.toggleHomeLayout.check(R.id.btnLayoutMinimal)
            PrefsManager.HomepageLayout.CUSTOM -> binding.toggleHomeLayout.check(R.id.btnLayoutCustom)
        }
        updateStartPageSummary()

        updatePageZoomSummary()
        binding.tvUpdateVersionState.text =
            "Installed ${EvoUpdateChecker.currentVersionLabel(this)} · GitHub Releases"
        updateAboutDebugLogUi()
        binding.switchDataSaver.isChecked = prefs.dataSaverEnabled
        binding.switchSwipeNav.isChecked = prefs.swipeNavigationEnabled
        binding.switchYoutubeChip.isChecked = prefs.showYoutubeSearchChip
        updateWallpaperRowState()

        isBindingState = false
    }

    private fun setupListeners() {
        binding.toggleAccentTheme.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.accentTheme = when (checkedId) {
                R.id.btnAccentGreen -> PrefsManager.AccentTheme.BLACK_GREEN
                R.id.btnAccentPurple -> PrefsManager.AccentTheme.BLACK_PURPLE
                R.id.btnAccentRed -> PrefsManager.AccentTheme.BLACK_RED
                R.id.btnAccentWhite -> PrefsManager.AccentTheme.BLACK_WHITE
                else -> PrefsManager.AccentTheme.BLACK_BLUE
            }
            applyVisualTheme()
        }

        binding.switchImmersive.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.immersiveMode = isChecked
        }

        binding.switchKeepScreenOn.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.keepScreenOn = isChecked
        }

        binding.rowToolbarSettings.setOnClickListener {
            startActivity(Intent(this, ToolbarSettingsActivity::class.java))
        }

        binding.toggleGlassMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.glassMode = when (checkedId) {
                R.id.btnGlassOff -> PrefsManager.GlassMode.OFF
                R.id.btnGlassStrong -> PrefsManager.GlassMode.STRONG
                else -> PrefsManager.GlassMode.SUBTLE
            }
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
            }
        }

        binding.rowAppearanceWallpaper.setOnClickListener {
            showWallpaperDialog()
        }

        binding.seekWallpaperDim.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val dim = progress.coerceIn(0, 85)
                binding.tvWallpaperDimLabel.text = "Background Dim: $dim%"
                if (!isBindingState && fromUser) {
                    prefs.wallpaperDimPercent = dim
                    binding.tvAppearanceWallpaperState.text =
                        "Custom photo active · Dim $dim% · Blur ${prefs.wallpaperBlurRadius}"
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.seekWallpaperBlur.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val blur = progress.coerceIn(0, 24)
                binding.tvWallpaperBlurLabel.text = "Background Blur: $blur"
                if (!isBindingState && fromUser) {
                    prefs.wallpaperBlurRadius = blur
                    binding.tvAppearanceWallpaperState.text =
                        "Custom photo active · Dim ${prefs.wallpaperDimPercent}% · Blur $blur"
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.btnRemoveWallpaper.setOnClickListener {
            prefs.clearWallpaper(this)
            prefs.homeBackgroundMode = PrefsManager.HomeBackgroundMode.SOLID
            updateWallpaperRowState()
            updateStartPageSummary()
            Toast.makeText(this, "Wallpaper removed", Toast.LENGTH_SHORT).show()
        }

        binding.btnBackToBrowser.setOnClickListener {
            finish()
        }

        binding.btnPinShortcut.setOnClickListener {
            pinHomeScreenShortcut()
        }

        binding.rowPrivacySearchSettings.setOnClickListener {
            startActivity(Intent(this, PrivacySearchSettingsActivity::class.java))
        }

        binding.toggleHomeLayout.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            val preset = when (checkedId) {
                R.id.btnLayoutMinimal -> PrefsManager.HomepageLayout.MINIMAL
                R.id.btnLayoutCustom -> PrefsManager.HomepageLayout.CUSTOM
                else -> PrefsManager.HomepageLayout.COMPACT
            }
            prefs.applyHomepagePreset(preset)
            updateStartPageSummary()
            isBindingState = true
            binding.switchYoutubeChip.isChecked = prefs.showYoutubeSearchChip
            isBindingState = false
        }

        binding.rowStartPageCustomize.setOnClickListener {
            startActivity(Intent(this, StartPageSettingsActivity::class.java))
        }

        binding.rowPageZoom.setOnClickListener {
            showPageZoomPreviewDialog()
        }

        binding.rowCheckUpdates.setOnClickListener {
            EvoUpdateChecker.checkAndPrompt(this, apkInstallHelper)
        }

        binding.btnCopyDebugLog.setOnClickListener {
            val report = LocalDebugLog.formatReport(this)
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Evo Debug Log", report))
            Toast.makeText(this, "Debug log copied (${LocalDebugLog.count(this)} entries)", Toast.LENGTH_SHORT).show()
        }

        binding.btnClearDebugLog.setOnClickListener {
            LocalDebugLog.clear(this)
            updateAboutDebugLogUi()
            Toast.makeText(this, "Local debug log cleared", Toast.LENGTH_SHORT).show()
        }

        binding.switchDataSaver.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.dataSaverEnabled = isChecked
        }

        binding.switchSwipeNav.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.swipeNavigationEnabled = isChecked
        }

        binding.switchYoutubeChip.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.showYoutubeSearchChip = isChecked
                prefs.markHomepageCustomized()
                isBindingState = true
                binding.toggleHomeLayout.check(R.id.btnLayoutCustom)
                isBindingState = false
            }
        }
    }

    private fun updateAboutDebugLogUi() {
        val count = LocalDebugLog.count(this)
        binding.tvAboutVersion.text = "Evo ${EvoUpdateChecker.currentVersionLabel(this)}"
        binding.tvDebugLogStatus.text = if (count == 0) {
            "Local error log · No caught exceptions"
        } else {
            "Local error log · $count caught exception${if (count == 1) "" else "s"} (last 50)"
        }
        binding.btnClearDebugLog.isEnabled = count > 0
    }

    private fun updatePageZoomSummary() {
        binding.tvPageZoomState.text = "${prefs.fontSizePercent}% · Preview & adjust"
    }

    private fun showPageZoomPreviewDialog() {
        val originalPct = prefs.fontSizePercent
        var draftPct = originalPct
        val isNight = isNightUi()
        val density = resources.displayMetrics.density
        val primaryText = if (isNight) Color.WHITE else Color.BLACK
        val secondaryText = if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val accent = when (prefs.accentTheme) {
            PrefsManager.AccentTheme.BLACK_RED -> Color.parseColor("#FF3B30")
            PrefsManager.AccentTheme.BLACK_GREEN -> Color.parseColor("#34C759")
            PrefsManager.AccentTheme.BLACK_PURPLE -> Color.parseColor("#AF52DE")
            PrefsManager.AccentTheme.BLACK_BLUE -> Color.parseColor("#0A84FF")
            PrefsManager.AccentTheme.BLACK_WHITE -> if (isNight) Color.WHITE else Color.parseColor("#1C1C1E")
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val hPad = (20 * density).toInt()
            val vPad = (12 * density).toInt()
            setPadding(hPad, vPad, hPad, (4 * density).toInt())
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * density).toInt() }
        }
        val tvPct = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(primaryText)
        }
        val btnReset = MaterialButton(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            text = "Reset to 100%"
            isAllCaps = false
            textSize = 12f
        }
        headerRow.addView(tvPct)
        headerRow.addView(btnReset)
        container.addView(headerRow)

        val previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = EvoGlassHelper.makeGlassSurface(
                context = this@SetupActivity,
                isDark = isNight,
                cornerDp = 16f,
                fillOverride = if (isNight) Color.argb(170, 28, 28, 32) else Color.argb(235, 248, 248, 252)
            )
            val pad = (14 * density).toInt()
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (14 * density).toInt() }
        }

        val tvPreviewMeta = TextView(this).apply {
            text = "example.org · Reading preview"
            setTextColor(accent)
            typeface = Typeface.DEFAULT_BOLD
        }
        val tvPreviewTitle = TextView(this).apply {
            text = "How web pages scale with Evo"
            setTextColor(primaryText)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (4 * density).toInt() }
        }
        val tvPreviewBody = TextView(this).apply {
            text = "Adjusting Page Zoom changes article and body text size across websites while keeping controls crisp and readable."
            setTextColor(secondaryText)
            setLineSpacing(0f, 1.25f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * density).toInt() }
        }
        val miniChip = TextView(this).apply {
            text = "Sample card · 4 min read"
            setTextColor(primaryText)
            background = EvoGlassHelper.makeGlassSurface(this@SetupActivity, isNight, 10f)
            setPadding((10 * density).toInt(), (5 * density).toInt(), (10 * density).toInt(), (5 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10 * density).toInt() }
        }
        previewCard.addView(tvPreviewMeta)
        previewCard.addView(tvPreviewTitle)
        previewCard.addView(tvPreviewBody)
        previewCard.addView(miniChip)
        container.addView(previewCard)

        val seekBar = SeekBar(this).apply {
            max = 70
            progress = (originalPct - 80).coerceIn(0, 70)
        }
        container.addView(seekBar)

        val rangeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (2 * density).toInt() }
        }
        rangeRow.addView(TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            text = "80%"
            textSize = 11.5f
            setTextColor(secondaryText)
        })
        rangeRow.addView(TextView(this).apply {
            text = "150%"
            textSize = 11.5f
            setTextColor(secondaryText)
        })
        container.addView(rangeRow)

        fun renderDraft(pct: Int) {
            draftPct = pct.coerceIn(80, 150)
            val scale = draftPct / 100f
            tvPct.text = "Zoom: $draftPct%"
            tvPreviewMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * scale)
            tvPreviewTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * scale)
            tvPreviewBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale)
            miniChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * scale)
            btnReset.isEnabled = draftPct != 100
        }

        renderDraft(originalPct)

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                renderDraft(80 + progress)
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        btnReset.setOnClickListener {
            seekBar.progress = 20 // 80 + 20 = 100%
            renderDraft(100)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Page Zoom")
            .setView(container)
            .setPositiveButton("Apply") { _, _ ->
                prefs.fontSizePercent = draftPct
                updatePageZoomSummary()
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                prefs.fontSizePercent = originalPct
                updatePageZoomSummary()
            }
            .setOnCancelListener {
                prefs.fontSizePercent = originalPct
                updatePageZoomSummary()
            }
            .show()
    }

    private fun pinHomeScreenShortcut() {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            Toast.makeText(this, R.string.pin_not_supported, Toast.LENGTH_LONG).show()
            return
        }
        val launchIntent = Intent(this, LauncherActivity::class.java).apply {
            action = LauncherActivity.ACTION_OPEN_BROWSER
        }
        val shortcut = ShortcutInfoCompat.Builder(this, "evo_direct_pin")
            .setShortLabel(getString(R.string.app_name))
            .setLongLabel(getString(R.string.shortcut_browser_long))
            .setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher))
            .setIntent(launchIntent)
            .build()

        ShortcutManagerCompat.requestPinShortcut(this, shortcut, null)
        Toast.makeText(this, R.string.pin_requested, Toast.LENGTH_SHORT).show()
    }
}
