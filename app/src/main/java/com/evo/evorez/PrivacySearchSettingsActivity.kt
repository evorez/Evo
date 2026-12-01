package com.evo.evorez
import android.widget.Toast
import com.evo.evorez.ui.EvoToast

import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import com.evo.evorez.databinding.ActivityPrivacySearchSettingsBinding
import com.evo.evorez.net.SecureDnsEngine
import com.evo.evorez.profiles.ProfileManager
import com.evo.evorez.ui.EvoGlassHelper
import com.evo.evorez.ui.EvoThemeTokens
import com.evo.evorez.ui.FontManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class PrivacySearchSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPrivacySearchSettingsBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false
    private var activeDialog: AlertDialog? = null

    private val fontPrefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (isFinishing || isDestroyed) return@OnSharedPreferenceChangeListener
        if (key == PrefsManager.KEY_APP_FONT ||
            key == PrefsManager.KEY_CUSTOM_FONT_PATH ||
            key == PrefsManager.KEY_CUSTOM_FONT_NAME
        ) {
            FontManager.invalidateCache()
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    FontManager.applyToViewTree(window.decorView, this, "PrivacySearchSettingsActivity")
                    activeDialog?.takeIf { it.isShowing }?.let { dlg ->
                        FontManager.applyToDialog(dlg, this, "PrivacySearchSettingsActivity.Dialog")
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        prefs = PrefsManager(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        binding = ActivityPrivacySearchSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyInsets()
        bindState()
        applyVisualTheme()
        setupListeners()
        prefs.registerListener(fontPrefListener)
    }

    override fun onResume() {
        super.onResume()
        FontManager.applyToViewTree(window.decorView, this, "PrivacySearchSettingsActivity")
        activeDialog?.takeIf { it.isShowing }?.let { dlg ->
            FontManager.applyToDialog(dlg, this, "PrivacySearchSettingsActivity.Dialog")
        }
    }

    override fun onDestroy() {
        prefs.unregisterListener(fontPrefListener)
        activeDialog?.dismiss()
        activeDialog = null
        super.onDestroy()
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.privacySearchRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.privacySearchRoot.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right
            )
            binding.privacySearchScroll.updatePadding(bottom = bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.privacySearchRoot)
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

    private fun activeAccentColor(isNight: Boolean): Int {
        return EvoThemeTokens.accentColor(prefs.accentTheme, isNight)
    }

    private fun applyVisualTheme() {
        val isNight = isNightUi()
        val accent = activeAccentColor(isNight)
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) EvoThemeTokens.glassSurface(this, prefs, isNight) else null
        val density = resources.displayMetrics.density
        val bgColor = if (isNight) Color.BLACK else Color.parseColor("#F2F2F7")
        val primaryText = glassPalette?.primaryTextColor ?: if (isNight) Color.WHITE else Color.BLACK
        val secondaryText = glassPalette?.secondaryTextColor ?: if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val dividerColor = if (isNight) Color.argb(46, 255, 255, 255) else Color.argb(26, 0, 0, 0)

        binding.privacySearchRoot.setBackgroundColor(bgColor)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNight
            isAppearanceLightNavigationBars = !isNight
        }

        val makeCardBg: () -> android.graphics.drawable.Drawable = {
            if (glassPalette != null) {
                EvoThemeTokens.makeGlassDrawable(glassPalette, density, 22f)
            } else {
                EvoGlassHelper.makeGlassSurface(this, isNight, 22f)
            }
        }
        binding.cardSearch.background = makeCardBg()
        binding.cardSecureDns.background = makeCardBg()
        binding.cardPrivacy.background = makeCardBg()
        binding.cardHttpsLinks.background = makeCardBg()
        binding.cardPasswordsProfiles.background = makeCardBg()

        EvoGlassHelper.applyTextAndIconTheme(
            root = binding.privacySearchContentColumn,
            primaryText = primaryText,
            secondaryText = secondaryText,
            dividerColor = dividerColor
        )
        binding.btnApplyCustomDoh.setTextColor(accent)
        binding.btnApplyCustomDoh.strokeColor = ColorStateList.valueOf(dividerColor)

        styleToggleGroup(binding.toggleCookiePolicy, isNight, accent)
        styleCheckboxes(isNight, accent, primaryText)
    }

    private fun styleToggleGroup(group: MaterialButtonToggleGroup, isNight: Boolean, accent: Int) {
        val strokeColor = if (isNight) Color.argb(56, 255, 255, 255) else Color.argb(42, 0, 0, 0)
        val checkedBg = Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent))
        val checkedFg = if (accent == Color.WHITE && !isNight) Color.BLACK else if (isNight) Color.WHITE else accent
        val uncheckedFg = if (isNight) Color.parseColor("#D1D1D6") else Color.parseColor("#3A3A3C")

        val bgStates = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(checkedBg, Color.TRANSPARENT)
        )
        val fgStates = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(checkedFg, uncheckedFg)
        )

        for (i in 0 until group.childCount) {
            val btn = group.getChildAt(i) as? MaterialButton ?: continue
            btn.backgroundTintList = bgStates
            btn.setTextColor(fgStates)
            btn.strokeColor = ColorStateList.valueOf(strokeColor)
        }
    }

    private fun styleCheckboxes(isNight: Boolean, accent: Int, primaryText: Int) {
        val checkedColor = if (accent == Color.WHITE && !isNight) Color.BLACK else accent
        val uncheckedColor = if (isNight) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val tintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(checkedColor, uncheckedColor)
        )
        val boxes = listOf(
            binding.cbExitHistory,
            binding.cbExitCache,
            binding.cbExitCookies,
            binding.cbExitSiteStorage,
            binding.cbExitPermissions,
            binding.cbExitAutofill,
            binding.cbExitHttpAuth,
            binding.cbExitDownloads
        )
        boxes.forEach { cb ->
            cb.setTextColor(primaryText)
            cb.buttonTintList = tintList
        }
        listOf(binding.rbAppRedirectManual, binding.rbAppRedirectAuto).forEach { rb ->
            rb.setTextColor(primaryText)
            rb.buttonTintList = tintList
        }
    }

    private fun bindState() {
        isBindingState = true
        binding.tvSearchEngineState.text = prefs.searchEngine.label

        when (prefs.cookiePolicy) {
            PrefsManager.CookiePolicy.ALLOW_ALL -> binding.toggleCookiePolicy.check(R.id.btnCookieAllow)
            PrefsManager.CookiePolicy.BLOCK_THIRD_PARTY -> binding.toggleCookiePolicy.check(R.id.btnCookieBlock3p)
            PrefsManager.CookiePolicy.CLEAR_ON_EXIT -> binding.toggleCookiePolicy.check(R.id.btnCookieAutoClear)
        }

        binding.cbExitHistory.isChecked = prefs.clearOnExitHistory
        binding.cbExitCache.isChecked = prefs.clearOnExitCache
        binding.cbExitCookies.isChecked = prefs.clearOnExitCookies
        binding.cbExitSiteStorage.isChecked = prefs.clearOnExitSiteStorage
        binding.cbExitPermissions.isChecked = prefs.clearOnExitPermissions
        binding.cbExitAutofill.isChecked = prefs.clearOnExitAutofill
        binding.cbExitHttpAuth.isChecked = prefs.clearOnExitHttpAuth
        binding.cbExitDownloads.isChecked = prefs.clearOnExitDownloadList
        binding.switchHttpsUpgrade.isChecked = prefs.httpsUpgradeEnabled
        binding.switchHttpsOnly.isChecked = prefs.httpsOnlyMode
        binding.rgAppRedirectMode.check(
            if (prefs.appRedirectMode == PrefsManager.AppRedirectMode.AUTO) {
                R.id.rbAppRedirectAuto
            } else {
                R.id.rbAppRedirectManual
            }
        )
        bindSecureDnsUi()
        isBindingState = false
    }

    private fun bindSecureDnsUi() {
        val provider = prefs.secureDnsProvider
        val customUrl = prefs.secureDnsCustomUrl
        binding.tvSecureDnsState.text = when (provider) {
            PrefsManager.SecureDnsProvider.CUSTOM ->
                if (prefs.isValidCustomDohUrl(customUrl)) "Custom · $customUrl"
                else "Custom DoH (enter https://…/dns-query)"
            else -> "${provider.label} · ${provider.subtitle}"
        }
        binding.layoutCustomDohInput.visibility =
            if (provider == PrefsManager.SecureDnsProvider.CUSTOM) android.view.View.VISIBLE else android.view.View.GONE
        if (binding.etCustomDohUrl.text.toString() != customUrl) {
            binding.etCustomDohUrl.setText(customUrl)
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.rowSecureDnsProvider.setOnClickListener {
            val providers = PrefsManager.SecureDnsProvider.entries
            val labels = providers.map { "${it.label}\n${it.subtitle}" }.toTypedArray()
            val checked = providers.indexOf(prefs.secureDnsProvider).coerceAtLeast(0)
            val builder = MaterialAlertDialogBuilder(this)
                .setTitle("Secure DNS (DoH)")
                .setSingleChoiceItems(labels, checked) { dialog, which ->
                    val chosen = providers[which]
                    prefs.secureDnsProvider = chosen
                    bindSecureDnsUi()
                    if (chosen != PrefsManager.SecureDnsProvider.CUSTOM || prefs.isValidCustomDohUrl(prefs.secureDnsCustomUrl)) {
                        SecureDnsEngine.apply(this)
                    }
                    dialog.dismiss()
                    if (chosen == PrefsManager.SecureDnsProvider.CUSTOM) {
                        binding.etCustomDohUrl.requestFocus()
                    }
                }
                .setNegativeButton("Cancel", null)
                .setOnDismissListener {
                    if (activeDialog === it) activeDialog = null
                }
            activeDialog = FontManager.showStyled(builder, this, "PrivacySearchSettingsActivity.SecureDns")
        }

        binding.btnApplyCustomDoh.setOnClickListener {
            val raw = binding.etCustomDohUrl.text?.toString()?.trim().orEmpty()
            if (!prefs.isValidCustomDohUrl(raw)) {
                EvoToast.show(
                    this,
                    "Enter a valid https://.../dns-query URL",
                    Toast.LENGTH_SHORT
                )
                return@setOnClickListener
            }
            prefs.secureDnsCustomUrl = raw
            prefs.secureDnsProvider = PrefsManager.SecureDnsProvider.CUSTOM
            SecureDnsEngine.apply(this)
            bindSecureDnsUi()
            EvoToast.show(this, "Custom DoH active", Toast.LENGTH_SHORT)
        }

        binding.rowSearchEngine.setOnClickListener {
            val engines = PrefsManager.SearchEngine.entries
            val labels = engines.map { it.label }.toTypedArray()
            val checked = engines.indexOf(prefs.searchEngine).coerceAtLeast(0)
            val builder = MaterialAlertDialogBuilder(this)
                .setTitle("Default Search Engine")
                .setSingleChoiceItems(labels, checked) { dialog, which ->
                    val chosen = engines[which]
                    prefs.searchEngine = chosen
                    binding.tvSearchEngineState.text = chosen.label
                    dialog.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .setOnDismissListener {
                    if (activeDialog === it) activeDialog = null
                }
            activeDialog = FontManager.showStyled(builder, this, "PrivacySearchSettingsActivity.SearchEngine")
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

        binding.switchHttpsUpgrade.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.httpsUpgradeEnabled = isChecked
        }

        binding.switchHttpsOnly.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.httpsOnlyMode = isChecked
        }

        binding.rgAppRedirectMode.setOnCheckedChangeListener { _, checkedId ->
            if (isBindingState) return@setOnCheckedChangeListener
            prefs.appRedirectMode = if (checkedId == R.id.rbAppRedirectAuto) {
                PrefsManager.AppRedirectMode.AUTO
            } else {
                PrefsManager.AppRedirectMode.MANUAL
            }
        }

        binding.rowSavedPasswords.setOnClickListener {
            startActivity(android.content.Intent(this, SavedPasswordsActivity::class.java))
        }

        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        binding.dividerProfileSelfTest.visibility = if (isDebuggable) View.VISIBLE else View.GONE
        binding.rowProfileIsolationSelfTest.visibility = if (isDebuggable) View.VISIBLE else View.GONE
        binding.rowProfileIsolationSelfTest.setOnClickListener {
            val result = ProfileManager.runIsolationSelfTest(this)
            val builder = MaterialAlertDialogBuilder(this)
                .setTitle("Profile isolation self-test: ${if (result.passed) "PASS" else "FAIL"}")
                .setMessage(result.summary)
                .setPositiveButton(android.R.string.ok, null)
            activeDialog = FontManager.showStyled(builder, this, "PrivacySearchSettingsActivity.ProfileSelfTest")
        }
    }
}
