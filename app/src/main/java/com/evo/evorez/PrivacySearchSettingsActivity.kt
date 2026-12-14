package com.evo.evorez

import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.evo.evorez.databinding.ActivityPrivacySearchSettingsBinding
import com.evo.evorez.net.SecureDnsEngine
import com.evo.evorez.profiles.ProfileManager
import com.evo.evorez.ui.EvoToast
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign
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

        SettingsDesign.applyEdgeToEdgeInsets(
            root = binding.privacySearchRoot,
            topAppBar = binding.privacySearchTopBar,
            scrollTarget = binding.privacySearchScroll
        )
        bindState()
        applyVisualTheme()
        setupListeners()
        prefs.registerListener(fontPrefListener)
    }

    override fun onResume() {
        super.onResume()
        applyVisualTheme()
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

    private fun applyVisualTheme() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        SettingsDesign.applyChrome(
            activity = this,
            root = binding.privacySearchRoot,
            topAppBar = binding.privacySearchTopBar,
            titleView = binding.tvTitle,
            backButton = binding.btnBack,
            theme = theme
        )
        listOf(
            binding.cardSecureDns,
            binding.cardPrivacy,
            binding.cardHttpsLinks,
            binding.cardPasswordsProfiles
        ).forEach { card ->
            card.background = SettingsDesign.makeSectionContainer(this, theme)
        }
        SettingsDesign.applyHierarchy(binding.privacySearchContentColumn, theme)
        SettingsDesign.styleButtonOutlined(binding.btnApplyCustomDoh, theme, primaryAccent = true)
        styleCheckboxes(theme)
    }

    private fun styleCheckboxes(theme: SettingsDesign.Theme) {
        val tintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(theme.accent, theme.mutedText)
        )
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
            cb.setTextColor(theme.primaryText)
            cb.buttonTintList = tintList
        }
        listOf(binding.rbAppRedirectManual, binding.rbAppRedirectAuto).forEach { rb ->
            rb.setTextColor(theme.primaryText)
            rb.buttonTintList = tintList
        }
    }

    private fun bindState() {
        isBindingState = true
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
            if (provider == PrefsManager.SecureDnsProvider.CUSTOM) View.VISIBLE else View.GONE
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
                EvoToast.show(this,R.string.enter_a_valid_https_dns_query_url, Toast.LENGTH_SHORT)
                return@setOnClickListener
            }
            prefs.secureDnsCustomUrl = raw
            prefs.secureDnsProvider = PrefsManager.SecureDnsProvider.CUSTOM
            SecureDnsEngine.apply(this)
            bindSecureDnsUi()
            EvoToast.show(this,R.string.custom_doh_active, Toast.LENGTH_SHORT)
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
            applyVisualTheme()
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
            startActivity(Intent(this, SavedPasswordsActivity::class.java))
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
