package com.evo.evorez

import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Toast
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
import com.evo.evorez.databinding.ActivitySetupBinding
import com.evo.evorez.ui.EvoGlassHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySetupBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false

    private val pickBgImageLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val saved = prefs.saveWallpaperFromUri(this, uri)
            updateWallpaperRowState()
            Toast.makeText(
                this,
                if (saved) "Start Page background saved" else "Failed to load image",
                Toast.LENGTH_SHORT
            ).show()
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
            binding.toggleGlassBarMode,
            binding.toggleBarLayout,
            binding.toggleBarPlacement,
            binding.toggleBarEdgeGap,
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

    private fun updateWallpaperRowState() {
        binding.tvAppearanceWallpaperState.text = if (prefs.homepageBgUri.isNotBlank()) {
            "Custom photo active"
        } else {
            "Default theme"
        }
    }

    private fun showWallpaperDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Start Page Background")
            .setMessage("Select a photo from device storage for your Evo Start Page background, or restore the default theme.")
            .setPositiveButton("Choose Photo") { _, _ ->
                pickBgImageLauncher.launch(arrayOf("image/*"))
            }
            .setNeutralButton("Reset") { _, _ ->
                prefs.clearWallpaper(this)
                updateWallpaperRowState()
                Toast.makeText(this, "Background restored", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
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
        binding.switchAutoFullscreenSites.isChecked = prefs.autoFullscreenAppModeEnabled
        updateAutoFullscreenSummary()
        binding.switchGlossyBlur.isChecked = prefs.glossyBlurEnabled

        when (prefs.glassBarMode) {
            PrefsManager.GlassBarMode.OFF -> binding.toggleGlassBarMode.check(R.id.btnGlassOff)
            PrefsManager.GlassBarMode.FROSTED -> binding.toggleGlassBarMode.check(R.id.btnGlassFrosted)
            PrefsManager.GlassBarMode.BLUR -> binding.toggleGlassBarMode.check(R.id.btnGlassBlur)
        }
        updateGlassBarDesc()

        when (prefs.themeMode) {
            PrefsManager.ThemeMode.SYSTEM -> binding.toggleTheme.check(R.id.btnThemeSystem)
            PrefsManager.ThemeMode.DARK -> binding.toggleTheme.check(R.id.btnThemeDark)
            PrefsManager.ThemeMode.LIGHT -> binding.toggleTheme.check(R.id.btnThemeLight)
        }

        when (prefs.browserBarLayout) {
            PrefsManager.BrowserBarLayout.COMPACT -> binding.toggleBarLayout.check(R.id.btnBarCompact)
            PrefsManager.BrowserBarLayout.BOTTOM -> binding.toggleBarLayout.check(R.id.btnBarBottom)
            PrefsManager.BrowserBarLayout.TOP -> binding.toggleBarLayout.check(R.id.btnBarTop)
        }

        when (prefs.barPlacementMode) {
            PrefsManager.BarPlacementMode.DOCKED -> binding.toggleBarPlacement.check(R.id.btnPlacementDocked)
            PrefsManager.BarPlacementMode.FLOATING_OVERLAY -> binding.toggleBarPlacement.check(R.id.btnPlacementOverlay)
            PrefsManager.BarPlacementMode.AUTO -> binding.toggleBarPlacement.check(R.id.btnPlacementAuto)
        }

        when (prefs.barEdgeGap) {
            PrefsManager.BarEdgeGap.FLUSH -> binding.toggleBarEdgeGap.check(R.id.btnEdgeGapFlush)
            PrefsManager.BarEdgeGap.SMALL -> binding.toggleBarEdgeGap.check(R.id.btnEdgeGapSmall)
            PrefsManager.BarEdgeGap.DEFAULT -> binding.toggleBarEdgeGap.check(R.id.btnEdgeGapDefault)
        }

        binding.tvSearchEngineState.text = prefs.searchEngine.label

        when (prefs.homepageLayout) {
            PrefsManager.HomepageLayout.STANDARD -> binding.toggleHomeLayout.check(R.id.btnLayoutStandard)
            PrefsManager.HomepageLayout.COMPACT -> binding.toggleHomeLayout.check(R.id.btnLayoutCompact)
            PrefsManager.HomepageLayout.MINIMAL -> binding.toggleHomeLayout.check(R.id.btnLayoutMinimal)
        }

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

        binding.switchAutoFullscreenSites.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.autoFullscreenAppModeEnabled = isChecked
                updateAutoFullscreenSummary()
            }
        }

        binding.rowAutoFullscreenSites.setOnClickListener {
            showManageAutoFullscreenSitesDialog()
        }

        binding.switchGlossyBlur.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.glossyBlurEnabled = isChecked
                applyVisualTheme()
            }
        }

        binding.toggleGlassBarMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.glassBarMode = when (checkedId) {
                R.id.btnGlassOff -> PrefsManager.GlassBarMode.OFF
                R.id.btnGlassBlur -> PrefsManager.GlassBarMode.BLUR
                else -> PrefsManager.GlassBarMode.FROSTED
            }
            updateGlassBarDesc()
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

        binding.toggleBarLayout.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.browserBarLayout = when (checkedId) {
                R.id.btnBarBottom -> PrefsManager.BrowserBarLayout.BOTTOM
                R.id.btnBarTop -> PrefsManager.BrowserBarLayout.TOP
                else -> PrefsManager.BrowserBarLayout.COMPACT
            }
        }

        binding.toggleBarPlacement.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.barPlacementMode = when (checkedId) {
                R.id.btnPlacementDocked -> PrefsManager.BarPlacementMode.DOCKED
                R.id.btnPlacementOverlay -> PrefsManager.BarPlacementMode.FLOATING_OVERLAY
                else -> PrefsManager.BarPlacementMode.AUTO
            }
        }

        binding.toggleBarEdgeGap.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.barEdgeGap = when (checkedId) {
                R.id.btnEdgeGapFlush -> PrefsManager.BarEdgeGap.FLUSH
                R.id.btnEdgeGapSmall -> PrefsManager.BarEdgeGap.SMALL
                else -> PrefsManager.BarEdgeGap.DEFAULT
            }
        }

        binding.rowAppearanceWallpaper.setOnClickListener {
            showWallpaperDialog()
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
            prefs.homepageLayout = when (checkedId) {
                R.id.btnLayoutCompact -> PrefsManager.HomepageLayout.COMPACT
                R.id.btnLayoutMinimal -> PrefsManager.HomepageLayout.MINIMAL
                else -> PrefsManager.HomepageLayout.STANDARD
            }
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
            if (!isBindingState) prefs.showYoutubeSearchChip = isChecked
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

    private fun updateAutoFullscreenSummary() {
        val count = prefs.autoFullscreenAllowlist.size
        val excluded = prefs.autoFullscreenExcludedHosts.size
        binding.tvAutoFullscreenSitesState.text = buildString {
            append("$count ${if (count == 1) "site" else "sites"}")
            if (excluded > 0) append(" · $excluded paused")
            if (!prefs.autoFullscreenAppModeEnabled) append(" (Off)")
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
