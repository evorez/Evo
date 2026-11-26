package com.evo.evorez

import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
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
        if (key == PrefsManager.KEY_BROWSER_BAR_LAYOUT) {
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

        val btnBg = when (accent) {
            PrefsManager.AccentTheme.BLACK_RED -> Color.parseColor("#FF3B30")
            PrefsManager.AccentTheme.BLACK_GREEN -> Color.parseColor("#34C759")
            PrefsManager.AccentTheme.BLACK_PURPLE -> Color.parseColor("#AF52DE")
            PrefsManager.AccentTheme.BLACK_BLUE -> Color.parseColor("#0A84FF")
            PrefsManager.AccentTheme.BLACK_WHITE -> if (isNight) Color.WHITE else Color.parseColor("#1C1C1E")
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
            binding.toggleBarLayout,
            binding.toggleGlassBarMode,
            binding.toggleBarStyle,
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

        when (prefs.barStyle) {
            PrefsManager.BarStyle.FLOATING -> binding.toggleBarStyle.check(R.id.btnBarStyleFloating)
            PrefsManager.BarStyle.DOCK -> binding.toggleBarStyle.check(R.id.btnBarStyleDock)
        }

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
        }

        binding.toggleBarStyle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.barStyle = when (checkedId) {
                R.id.btnBarStyleDock -> PrefsManager.BarStyle.DOCK
                else -> PrefsManager.BarStyle.FLOATING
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
