package com.evo.evorez

import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.SeekBar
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
import com.evo.evorez.ui.EvoGlassHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySetupBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false

    private val pickBgImageLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                val saved = prefs.saveWallpaperFromUri(this@SetupActivity, uri)
                withContext(Dispatchers.Main) {
                    if (isDestroyed) return@withContext
                    if (saved) {
                        prefs.homeBackgroundMode = PrefsManager.HomeBackgroundMode.WALLPAPER
                    }
                    updateWallpaperRowState()
                    updateStartPageSummary()
                    Toast.makeText(
                        this@SetupActivity,
                        if (saved) {
                            "Start Page wallpaper saved"
                        } else {
                            "Couldn't decode selected image. Please try another photo."
                        },
                        Toast.LENGTH_SHORT
                    ).show()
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

        applySystemBarInsets()
        bindInitialState()
        applyVisualTheme()
        setupListeners()
    }

    private fun applySystemBarInsets() {
        val baseDockMargin = (18 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.setupScroll) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.updatePadding(top = bars.top, bottom = bars.bottom)

            val lp = binding.floatingBottomDock.layoutParams as FrameLayout.LayoutParams
            lp.bottomMargin = bars.bottom + baseDockMargin
            binding.floatingBottomDock.layoutParams = lp
            insets
        }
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
            binding.toggleHomeLayout,
            binding.toggleCookiePolicy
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
        val exitCheckTint = ColorStateList.valueOf(btnBg)
        listOf(
            binding.cbExitHistory,
            binding.cbExitCache,
            binding.cbExitCookies,
            binding.cbExitSiteStorage,
            binding.cbExitPermissions,
            binding.cbExitAutofill,
            binding.cbExitHttpAuth,
            binding.cbExitDownloads
        ).forEach { cb ->
            cb.buttonTintList = exitCheckTint
        }
    }

    override fun onResume() {
        super.onResume()
        updateToolbarSummary()
        updateStartPageSummary()
        updateWallpaperRowState()
        isBindingState = true
        when (prefs.homepageLayout) {
            PrefsManager.HomepageLayout.STANDARD -> binding.toggleHomeLayout.check(R.id.btnLayoutStandard)
            PrefsManager.HomepageLayout.COMPACT -> binding.toggleHomeLayout.check(R.id.btnLayoutCompact)
            PrefsManager.HomepageLayout.MINIMAL -> binding.toggleHomeLayout.check(R.id.btnLayoutMinimal)
            PrefsManager.HomepageLayout.CUSTOM -> binding.toggleHomeLayout.check(R.id.btnLayoutCustom)
        }
        binding.switchYoutubeChip.isChecked = prefs.showYoutubeSearchChip
        isBindingState = false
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

        binding.tvSearchEngineState.text = prefs.searchEngine.label

        when (prefs.homepageLayout) {
            PrefsManager.HomepageLayout.STANDARD -> binding.toggleHomeLayout.check(R.id.btnLayoutStandard)
            PrefsManager.HomepageLayout.COMPACT -> binding.toggleHomeLayout.check(R.id.btnLayoutCompact)
            PrefsManager.HomepageLayout.MINIMAL -> binding.toggleHomeLayout.check(R.id.btnLayoutMinimal)
            PrefsManager.HomepageLayout.CUSTOM -> binding.toggleHomeLayout.check(R.id.btnLayoutCustom)
        }
        updateStartPageSummary()

        when (prefs.cookiePolicy) {
            PrefsManager.CookiePolicy.ALLOW_ALL -> binding.toggleCookiePolicy.check(R.id.btnCookieAllow)
            PrefsManager.CookiePolicy.BLOCK_THIRD_PARTY -> binding.toggleCookiePolicy.check(R.id.btnCookieBlock3p)
            PrefsManager.CookiePolicy.CLEAR_ON_EXIT -> binding.toggleCookiePolicy.check(R.id.btnCookieAutoClear)
        }

        val pct = prefs.fontSizePercent
        binding.seekFontSize.progress = (pct - 80).coerceIn(0, 70)
        binding.tvFontSizeLabel.text = "Page Zoom: $pct%"
        binding.switchHttpsUpgrade.isChecked = prefs.httpsUpgradeEnabled
        binding.switchHttpsOnly.isChecked = prefs.httpsOnlyMode
        binding.switchDataSaver.isChecked = prefs.dataSaverEnabled
        binding.switchSwipeNav.isChecked = prefs.swipeNavigationEnabled
        binding.switchYoutubeChip.isChecked = prefs.showYoutubeSearchChip
        binding.cbExitHistory.isChecked = prefs.clearOnExitHistory
        binding.cbExitCache.isChecked = prefs.clearOnExitCache
        binding.cbExitCookies.isChecked = prefs.clearOnExitCookies
        binding.cbExitSiteStorage.isChecked = prefs.clearOnExitSiteStorage
        binding.cbExitPermissions.isChecked = prefs.clearOnExitPermissions
        binding.cbExitAutofill.isChecked = prefs.clearOnExitAutofill
        binding.cbExitHttpAuth.isChecked = prefs.clearOnExitHttpAuth
        binding.cbExitDownloads.isChecked = prefs.clearOnExitDownloadList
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

        binding.rowSearchEngine.setOnClickListener {
            val engines = PrefsManager.SearchEngine.entries
            val labels = engines.map { it.label }.toTypedArray()
            val checked = engines.indexOf(prefs.searchEngine).coerceAtLeast(0)
            MaterialAlertDialogBuilder(this)
                .setTitle("Default Search Engine")
                .setSingleChoiceItems(labels, checked) { dialog, which ->
                    val chosen = engines[which]
                    prefs.searchEngine = chosen
                    binding.tvSearchEngineState.text = chosen.label
                    dialog.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        binding.toggleHomeLayout.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            val preset = when (checkedId) {
                R.id.btnLayoutCompact -> PrefsManager.HomepageLayout.COMPACT
                R.id.btnLayoutMinimal -> PrefsManager.HomepageLayout.MINIMAL
                R.id.btnLayoutCustom -> PrefsManager.HomepageLayout.CUSTOM
                else -> PrefsManager.HomepageLayout.STANDARD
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

        binding.toggleCookiePolicy.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.cookiePolicy = when (checkedId) {
                R.id.btnCookieBlock3p -> PrefsManager.CookiePolicy.BLOCK_THIRD_PARTY
                R.id.btnCookieAutoClear -> PrefsManager.CookiePolicy.CLEAR_ON_EXIT
                else -> PrefsManager.CookiePolicy.ALLOW_ALL
            }
            if (prefs.cookiePolicy == PrefsManager.CookiePolicy.CLEAR_ON_EXIT && !prefs.clearOnExitCookies) {
                prefs.clearOnExitCookies = true
                isBindingState = true
                binding.cbExitCookies.isChecked = true
                isBindingState = false
            }
        }

        binding.cbExitHistory.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.clearOnExitHistory = isChecked
        }
        binding.cbExitCache.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.clearOnExitCache = isChecked
        }
        binding.cbExitCookies.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.clearOnExitCookies = isChecked
        }
        binding.cbExitSiteStorage.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.clearOnExitSiteStorage = isChecked
        }
        binding.cbExitPermissions.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.clearOnExitPermissions = isChecked
        }
        binding.cbExitAutofill.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.clearOnExitAutofill = isChecked
        }
        binding.cbExitHttpAuth.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.clearOnExitHttpAuth = isChecked
        }
        binding.cbExitDownloads.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.clearOnExitDownloadList = isChecked
        }

        binding.seekFontSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val pct = (80 + progress).coerceIn(80, 150)
                binding.tvFontSizeLabel.text = "Page Zoom: $pct%"
                if (!isBindingState) prefs.fontSizePercent = pct
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.switchHttpsUpgrade.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.httpsUpgradeEnabled = isChecked
        }

        binding.switchHttpsOnly.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.httpsOnlyMode = isChecked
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
