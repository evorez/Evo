package com.arenalauncher.app

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.FrameLayout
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
import androidx.core.view.updatePadding
import com.arenalauncher.app.databinding.ActivitySetupBinding

class SetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySetupBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false

    private val pickBgImageLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            prefs.homepageBgUri = uri.toString()
            Toast.makeText(this, "Homepage background updated", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivitySetupBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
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

    private fun applyVisualTheme() {
        val blurEnabled = prefs.glossyBlurEnabled
        val accent = prefs.accentTheme

        val glowRes = when (accent) {
            PrefsManager.AccentTheme.BLACK_RED -> R.drawable.bg_glow_red
            PrefsManager.AccentTheme.BLACK_GREEN -> R.drawable.bg_glow_green
            PrefsManager.AccentTheme.BLACK_PURPLE -> R.drawable.bg_glow_purple
            PrefsManager.AccentTheme.BLACK_BLUE -> R.drawable.bg_glow_blue
            PrefsManager.AccentTheme.BLACK_WHITE -> R.drawable.bg_glow_white
        }
        val cardRes = when (accent) {
            PrefsManager.AccentTheme.BLACK_RED -> R.drawable.bg_glass_card_red
            PrefsManager.AccentTheme.BLACK_GREEN -> R.drawable.bg_glass_card_green
            PrefsManager.AccentTheme.BLACK_PURPLE -> R.drawable.bg_glass_card_purple
            PrefsManager.AccentTheme.BLACK_BLUE -> R.drawable.bg_glass_card_blue
            PrefsManager.AccentTheme.BLACK_WHITE -> R.drawable.bg_glass_card_white
        }

        binding.ambientGlowLayer.setBackgroundResource(glowRes)
        binding.ambientGlowLayer.visibility = if (blurEnabled) View.VISIBLE else View.GONE

        binding.cardAppearance.setBackgroundResource(cardRes)
        binding.cardLaunchMode.setBackgroundResource(cardRes)
        binding.cardStartPage.setBackgroundResource(cardRes)
        binding.cardBehavior.setBackgroundResource(cardRes)
        binding.cardBrowserCustom.setBackgroundResource(cardRes)

        val isNight = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val (btnBg, btnFg) = when (accent) {
            PrefsManager.AccentTheme.BLACK_RED -> Color.parseColor("#EF4444") to Color.WHITE
            PrefsManager.AccentTheme.BLACK_GREEN -> Color.parseColor("#22C55E") to Color.parseColor("#052E16")
            PrefsManager.AccentTheme.BLACK_PURPLE -> Color.parseColor("#A855F7") to Color.WHITE
            PrefsManager.AccentTheme.BLACK_BLUE -> Color.parseColor("#3B82F6") to Color.WHITE
            PrefsManager.AccentTheme.BLACK_WHITE -> if (isNight) {
                Color.WHITE to Color.BLACK
            } else {
                Color.parseColor("#0F172A") to Color.WHITE
            }
        }
        binding.btnLaunchNow.backgroundTintList = ColorStateList.valueOf(btnBg)
        binding.btnLaunchNow.setTextColor(btnFg)
        binding.btnLaunchNow.iconTint = ColorStateList.valueOf(btnFg)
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

        when (prefs.launchMode) {
            PrefsManager.LaunchMode.CUSTOM_TAB -> binding.rbCustomTab.isChecked = true
            PrefsManager.LaunchMode.WEBVIEW -> binding.rbWebView.isChecked = true
        }

        when (prefs.startPage) {
            PrefsManager.StartPage.CHAT -> binding.toggleStartPage.check(R.id.btnPageChat)
            PrefsManager.StartPage.LEADERBOARD -> binding.toggleStartPage.check(R.id.btnPageLeaderboard)
            PrefsManager.StartPage.CUSTOM -> binding.toggleStartPage.check(R.id.btnPageCustom)
        }

        binding.etCustomUrl.setText(prefs.customUrl)
        updateCustomUrlVisibility(prefs.startPage == PrefsManager.StartPage.CUSTOM)

        when (prefs.homeScreenMode) {
            PrefsManager.HomeScreenMode.BROWSER -> binding.toggleHomeScreen.check(R.id.btnHomeBrowser)
            PrefsManager.HomeScreenMode.ARENA -> binding.toggleHomeScreen.check(R.id.btnHomeArena)
        }

        binding.switchAutoLaunch.isChecked = prefs.autoLaunch
        binding.switchImmersive.isChecked = prefs.immersiveMode
        binding.switchKeepScreenOn.isChecked = prefs.keepScreenOn
        binding.switchGlossyBlur.isChecked = prefs.glossyBlurEnabled

        when (prefs.themeMode) {
            PrefsManager.ThemeMode.SYSTEM -> binding.toggleTheme.check(R.id.btnThemeSystem)
            PrefsManager.ThemeMode.DARK -> binding.toggleTheme.check(R.id.btnThemeDark)
            PrefsManager.ThemeMode.LIGHT -> binding.toggleTheme.check(R.id.btnThemeLight)
        }

        when (prefs.searchEngine) {
            PrefsManager.SearchEngine.GOOGLE -> binding.toggleSearchEngine.check(R.id.btnSearchGoogle)
            PrefsManager.SearchEngine.DUCKDUCKGO -> binding.toggleSearchEngine.check(R.id.btnSearchDuck)
            PrefsManager.SearchEngine.BING -> binding.toggleSearchEngine.check(R.id.btnSearchBing)
        }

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
        binding.tvFontSizeLabel.text = "Webpage Font Size: $pct%"
        binding.switchHttpsUpgrade.isChecked = prefs.httpsUpgradeEnabled
        binding.switchDataSaver.isChecked = prefs.dataSaverEnabled
        binding.switchSwipeNav.isChecked = prefs.swipeNavigationEnabled

        isBindingState = false
    }

    private fun setupListeners() {
        binding.toggleAccentTheme.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.accentTheme = when (checkedId) {
                R.id.btnAccentGreen -> PrefsManager.AccentTheme.BLACK_GREEN
                R.id.btnAccentPurple -> PrefsManager.AccentTheme.BLACK_PURPLE
                R.id.btnAccentBlue -> PrefsManager.AccentTheme.BLACK_BLUE
                R.id.btnAccentWhite -> PrefsManager.AccentTheme.BLACK_WHITE
                else -> PrefsManager.AccentTheme.BLACK_RED
            }
            applyVisualTheme()
        }

        binding.rgLaunchMode.setOnCheckedChangeListener { _, checkedId ->
            if (isBindingState) return@setOnCheckedChangeListener
            prefs.launchMode = if (checkedId == R.id.rbWebView) {
                PrefsManager.LaunchMode.WEBVIEW
            } else {
                PrefsManager.LaunchMode.CUSTOM_TAB
            }
        }

        binding.toggleStartPage.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            val page = when (checkedId) {
                R.id.btnPageLeaderboard -> PrefsManager.StartPage.LEADERBOARD
                R.id.btnPageCustom -> PrefsManager.StartPage.CUSTOM
                else -> PrefsManager.StartPage.CHAT
            }
            prefs.startPage = page
            updateCustomUrlVisibility(page == PrefsManager.StartPage.CUSTOM)
        }

        binding.toggleHomeScreen.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.homeScreenMode = if (checkedId == R.id.btnHomeArena) {
                PrefsManager.HomeScreenMode.ARENA
            } else {
                PrefsManager.HomeScreenMode.BROWSER
            }
        }

        binding.switchAutoLaunch.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.autoLaunch = isChecked
        }

        binding.switchImmersive.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.immersiveMode = isChecked
        }

        binding.switchKeepScreenOn.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.keepScreenOn = isChecked
        }

        binding.switchGlossyBlur.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.glossyBlurEnabled = isChecked
                applyVisualTheme()
            }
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

        binding.btnLaunchNow.setOnClickListener {
            if (!persistCustomUrlIfNeeded()) return@setOnClickListener
            prefs.setupCompleted = true
            ArenaLauncherHelper.launch(this, prefs)
        }

        binding.btnOpenBrowser.setOnClickListener {
            startActivity(Intent(this, BrowserActivity::class.java))
        }

        binding.btnPinShortcut.setOnClickListener {
            pinHomeScreenShortcut()
        }

        binding.toggleSearchEngine.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.searchEngine = when (checkedId) {
                R.id.btnSearchDuck -> PrefsManager.SearchEngine.DUCKDUCKGO
                R.id.btnSearchBing -> PrefsManager.SearchEngine.BING
                else -> PrefsManager.SearchEngine.GOOGLE
            }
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
        }

        binding.seekFontSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val pct = (80 + progress).coerceIn(80, 150)
                binding.tvFontSizeLabel.text = "Webpage Font Size: $pct%"
                if (!isBindingState) prefs.fontSizePercent = pct
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.btnPickHomeBg.setOnClickListener {
            pickBgImageLauncher.launch(arrayOf("image/*"))
        }

        binding.btnResetHomeBg.setOnClickListener {
            prefs.homepageBgUri = ""
            Toast.makeText(this, "Solid background restored", Toast.LENGTH_SHORT).show()
        }

        binding.switchHttpsUpgrade.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.httpsUpgradeEnabled = isChecked
        }

        binding.switchDataSaver.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.dataSaverEnabled = isChecked
        }

        binding.switchSwipeNav.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.swipeNavigationEnabled = isChecked
        }
    }

    private fun updateCustomUrlVisibility(visible: Boolean) {
        binding.tilCustomUrl.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun persistCustomUrlIfNeeded(): Boolean {
        if (prefs.startPage != PrefsManager.StartPage.CUSTOM) return true
        val raw = binding.etCustomUrl.text?.toString()?.trim().orEmpty()
        val normalized = if (raw.startsWith("http://") || raw.startsWith("https://")) {
            raw
        } else {
            "https://$raw"
        }
        if (!Patterns.WEB_URL.matcher(normalized).matches()) {
            binding.tilCustomUrl.error = getString(R.string.invalid_url)
            return false
        }
        binding.tilCustomUrl.error = null
        prefs.customUrl = normalized
        return true
    }

    private fun pinHomeScreenShortcut() {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            Toast.makeText(this, getString(R.string.pin_not_supported), Toast.LENGTH_LONG).show()
            return
        }

        val launchIntent = Intent(this, LauncherActivity::class.java).apply {
            action = LauncherActivity.ACTION_LAUNCH_CONFIGURED
        }

        val shortcut = ShortcutInfoCompat.Builder(this, "arena_direct_pin")
            .setShortLabel(getString(R.string.app_name))
            .setLongLabel(getString(R.string.shortcut_launch_long))
            .setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher))
            .setIntent(launchIntent)
            .build()

        ShortcutManagerCompat.requestPinShortcut(this, shortcut, null)
        Toast.makeText(this, getString(R.string.pin_requested), Toast.LENGTH_SHORT).show()
    }
}
