package com.evo.evorez

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.evo.evorez.databinding.ActivitySetupBinding
import com.evo.evorez.downloads.EvoUpdateChecker
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.OnboardingController
import com.evo.evorez.ui.SettingsDesign

class SetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySetupBinding
    private lateinit var prefs: PrefsManager
    private var isOnboardingMode = false
    private var onboardingController: OnboardingController? = null
    private var roleRequestLaunchedAtMs: Long = 0L
    private var rolePromptThrottled = false

    private val defaultBrowserRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val elapsedMs = SystemClock.elapsedRealtime() - roleRequestLaunchedAtMs
        val isDefault = DefaultBrowserHelper.isDefaultBrowser(this)
        if (isOnboardingMode) {
            if (isDefault && result.resultCode == RESULT_OK) {
                onboardingController?.finishOnboarding()
            } else {
                if (!isDefault && elapsedMs < 300L) {
                    rolePromptThrottled = true
                }
                onboardingController?.refreshDefaultBrowserState(revealFallbackIfNotDefault = !isDefault)
            }
        }
    }

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (isFinishing || isDestroyed || isOnboardingMode) return@OnSharedPreferenceChangeListener
        if (key == PrefsManager.KEY_APP_FONT ||
            key == PrefsManager.KEY_CUSTOM_FONT_PATH ||
            key == PrefsManager.KEY_CUSTOM_FONT_NAME
        ) {
            FontManager.invalidateCache()
        }
        runOnUiThread {
            if (!isFinishing && !isDestroyed && ::binding.isInitialized) {
                updateCategorySummaries()
                applyVisualTheme()
                FontManager.applyToViewTree(window.decorView, this, "SetupActivity")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        prefs = PrefsManager(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        isOnboardingMode = intent.getBooleanExtra(EXTRA_ONBOARDING, false)
        if (isOnboardingMode) {
            val initialPage = savedInstanceState?.getInt(STATE_ONBOARDING_PAGE, 0) ?: 0
            val initialDraftName = savedInstanceState?.getString(STATE_ONBOARDING_DRAFT_NAME)
            onboardingController = OnboardingController(
                activity = this,
                prefs = prefs,
                initialPage = initialPage,
                initialDraftName = initialDraftName,
                onRequestDefaultBrowser = { requestDefaultBrowserFromUi() },
                onComplete = {
                    startActivity(Intent(this, BrowserActivity::class.java))
                    finish()
                }
            )
            return
        }

        binding = ActivitySetupBinding.inflate(layoutInflater)
        setContentView(binding.root)

        SettingsDesign.applyEdgeToEdgeInsets(
            root = binding.setupRoot,
            topAppBar = binding.settingsTopBar,
            scrollTarget = binding.setupScroll
        )
        setupListeners()
        updateCategorySummaries()
        applyVisualTheme()
        prefs.registerListener(settingsListener)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        onboardingController?.let {
            outState.putInt(STATE_ONBOARDING_PAGE, it.currentPage())
            outState.putString(STATE_ONBOARDING_DRAFT_NAME, it.currentDraftName())
        }
    }

    override fun onResume() {
        super.onResume()
        if (isOnboardingMode) {
            onboardingController?.refreshDefaultBrowserState()
            return
        }
        updateCategorySummaries()
        applyVisualTheme()
        FontManager.applyToViewTree(window.decorView, this, "SetupActivity")
    }

    override fun onDestroy() {
        if (!isOnboardingMode) {
            prefs.unregisterListener(settingsListener)
        }
        super.onDestroy()
    }

    private fun applyVisualTheme() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        SettingsDesign.applyChrome(
            activity = this,
            root = binding.setupRoot,
            topAppBar = binding.settingsTopBar,
            titleView = binding.tvSettingsTitle,
            backButton = binding.btnSettingsBack,
            theme = theme
        )
        listOf(
            binding.groupPersonalization,
            binding.groupPrivacySearch,
            binding.groupBrowser,
            binding.groupInfo
        ).forEach { container ->
            container.background = SettingsDesign.makeSectionContainer(this, theme)
        }
        SettingsDesign.applyHierarchy(binding.setupContentColumn, theme)
    }

    private fun setupListeners() {
        binding.btnSettingsBack.setOnClickListener { finish() }

        binding.rowAppearanceSettings.setOnClickListener {
            startActivity(Intent(this, AppearanceSettingsActivity::class.java))
        }
        binding.rowStartPageCustomize.setOnClickListener {
            startActivity(Intent(this, StartPageSettingsActivity::class.java))
        }
        binding.rowToolbarSettings.setOnClickListener {
            startActivity(Intent(this, ToolbarSettingsActivity::class.java))
        }
        binding.rowPrivacySearchSettings.setOnClickListener {
            startActivity(Intent(this, PrivacySearchSettingsActivity::class.java))
        }
        binding.rowSearchSettings.setOnClickListener {
            startActivity(Intent(this, SearchSettingsActivity::class.java))
        }
        binding.rowBrowsingSettings.setOnClickListener {
            startActivity(Intent(this, BrowsingSettingsActivity::class.java))
        }
        binding.rowMediaSettings.setOnClickListener {
            startActivity(Intent(this, MediaSettingsActivity::class.java))
        }
        binding.rowPerformanceSettings.setOnClickListener {
            startActivity(Intent(this, PerformanceSettingsActivity::class.java))
        }
        binding.rowAboutSettings.setOnClickListener {
            startActivity(Intent(this, AboutSettingsActivity::class.java))
        }
    }

    private fun updateCategorySummaries() {
        val themeLabel = when (prefs.themeMode) {
            PrefsManager.ThemeMode.DARK -> getString(R.string.theme_dark)
            PrefsManager.ThemeMode.LIGHT -> getString(R.string.theme_light)
            PrefsManager.ThemeMode.SYSTEM -> getString(R.string.theme_system)
        }
        val accentLabel = when (prefs.accentTheme) {
            PrefsManager.AccentTheme.OBSIDIAN_CRIMSON -> getString(R.string.accent_obsidian)
            PrefsManager.AccentTheme.BLACK_RED -> getString(R.string.accent_red)
            PrefsManager.AccentTheme.BLACK_GREEN -> getString(R.string.accent_green)
            PrefsManager.AccentTheme.BLACK_PURPLE -> getString(R.string.accent_purple)
            PrefsManager.AccentTheme.BLACK_BLUE -> getString(R.string.accent_blue)
            PrefsManager.AccentTheme.BLACK_WHITE -> getString(R.string.accent_mono)
        }
        val surfaceLabel = if (prefs.globalSurfaceStyle.isBlurLike()) {
            "${getString(R.string.surface_style_liquid_glass)} (${prefs.evoBlurTransparency}%)"
        } else if (prefs.glassTintMode == PrefsManager.GlassTintMode.ACCENT) {
            "${getString(R.string.surface_style_opaque)} · Tinted"
        } else {
            getString(R.string.surface_style_opaque)
        }
        binding.tvAppearanceSummary.text = "$themeLabel · $accentLabel · $surfaceLabel"

        val homePreset = when (prefs.homepageLayout) {
            PrefsManager.HomepageLayout.COMPACT -> "Compact"
            PrefsManager.HomepageLayout.MINIMAL -> "Minimal"
            PrefsManager.HomepageLayout.CUSTOM -> "Custom"
        }
        val homeBg = when (prefs.homeBackgroundMode) {
            PrefsManager.HomeBackgroundMode.AMBIENT -> "Ambient"
            PrefsManager.HomeBackgroundMode.WALLPAPER -> "Wallpaper"
            PrefsManager.HomeBackgroundMode.SOLID -> "Solid"
        }
        binding.tvStartPageSummary.text = "$homePreset · $homeBg"

        val layoutLabel = when (prefs.browserBarLayout) {
            PrefsManager.BrowserBarLayout.COMPACT -> getString(R.string.layout_compact)
            PrefsManager.BrowserBarLayout.BOTTOM -> getString(R.string.layout_bottom)
            PrefsManager.BrowserBarLayout.TOP -> getString(R.string.layout_top)
        }
        val barStyleLabel = when (prefs.barStyle) {
            PrefsManager.BarStyle.FLOATING -> getString(R.string.bar_style_floating)
            PrefsManager.BarStyle.DOCK -> getString(R.string.bar_style_dock)
        }
        binding.tvToolbarSummary.text = "$layoutLabel · $barStyleLabel"

        val cookieLabel = when (prefs.cookiePolicy) {
            PrefsManager.CookiePolicy.ALLOW_ALL -> "Accept All"
            PrefsManager.CookiePolicy.BLOCK_THIRD_PARTY -> "No 3rd-Party"
            PrefsManager.CookiePolicy.CLEAR_ON_EXIT -> "Auto-Clear"
        }
        val dnsSuffix = prefs.activeSecureDnsShortName().takeIf { prefs.activeSecureDnsEndpoint() != null }
        binding.tvPrivacySummary.text = if (dnsSuffix != null) {
            "$cookieLabel · DoH: $dnsSuffix"
        } else {
            cookieLabel
        }

        binding.tvSearchSummary.text = buildString {
            append(prefs.searchEngine.label)
            if (prefs.showYoutubeSearchChip) append(" · YouTube chip")
        }

        val swipeLabel = if (prefs.swipeNavigationEnabled) "Swipe nav" else "No swipe nav"
        binding.tvBrowsingSummary.text = "${prefs.fontSizePercent}% zoom · $swipeLabel · Downloads"

        val mediaRepo = com.evo.evorez.media.MediaSettingsRepository.fromContext(this)
        val bgSummary = if (mediaRepo.backgroundPlaybackEnabled) "Background On" else "Background Off"
        val notifSummary = if (mediaRepo.mediaNotificationsEnabled) "Controls On" else "Controls Off"
        binding.tvMediaSummary.text = "$bgSummary · $notifSummary"

        val perfMode = if (prefs.liteModeEnabled) "Lite Mode On" else "Standard"
        val saverLabel = if (prefs.dataSaverEnabled) "Data Saver On" else "Data Saver Off"
        binding.tvPerformanceSummary.text = "$perfMode · $saverLabel"

        val version = EvoUpdateChecker.cleanVersionName(this)
        binding.tvAboutSummary.text = "Version $version · @Evorez"
    }

    private fun requestDefaultBrowserFromUi() {
        if (DefaultBrowserHelper.isDefaultBrowser(this)) {
            onboardingController?.finishOnboarding()
            return
        }
        val roleIntent = if (!rolePromptThrottled) {
            DefaultBrowserHelper.createBrowserRoleRequestIntent(this)
        } else {
            null
        }
        if (roleIntent != null) {
            roleRequestLaunchedAtMs = SystemClock.elapsedRealtime()
            try {
                defaultBrowserRoleLauncher.launch(roleIntent)
            } catch (_: Exception) {
                rolePromptThrottled = true
                DefaultBrowserHelper.openDefaultAppsSettings(this)
            }
        } else {
            DefaultBrowserHelper.openDefaultAppsSettings(this)
        }
    }

    companion object {
        const val EXTRA_ONBOARDING = "extra_onboarding"
        private const val STATE_ONBOARDING_PAGE = "state_onboarding_page"
        private const val STATE_ONBOARDING_DRAFT_NAME = "state_onboarding_draft_name"
    }
}
