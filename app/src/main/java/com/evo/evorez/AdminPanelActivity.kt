package com.evo.evorez

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.evo.evorez.databinding.ActivityAdminPanelBinding
import com.evo.evorez.downloads.ApkInstallHelper
import com.evo.evorez.downloads.EvoUpdateChecker
import com.evo.evorez.net.SecureDnsEngine
import com.evo.evorez.ui.EvoToast
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * M22: secret Admin Panel — opened by long-pressing the version row in About.
 * Stats & health + feature toggles + release manager in one place.
 */
class AdminPanelActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminPanelBinding
    private lateinit var prefs: PrefsManager
    private lateinit var apkInstallHelper: ApkInstallHelper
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

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        prefs = PrefsManager(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityAdminPanelBinding.inflate(layoutInflater)
        setContentView(binding.root)

        apkInstallHelper = ApkInstallHelper(
            activity = this,
            prefs = prefs,
            unknownSourcesLauncher = updateUnknownSourcesLauncher,
            installerLauncher = updateInstallerLauncher
        )

        SettingsDesign.applyEdgeToEdgeInsets(
            root = binding.adminRoot,
            topAppBar = binding.adminTopBar,
            scrollTarget = binding.adminScroll
        )
        bindState()
        applyVisualTheme()
        setupListeners()
        fetchLatestReleaseInfo()
    }

    override fun onResume() {
        super.onResume()
        bindState()
        applyVisualTheme()
        FontManager.applyToViewTree(window.decorView, this, "AdminPanelActivity")
    }

    private fun bindState() {
        isBindingState = true
        binding.tvAdminVersion.text =
            "Version ${EvoUpdateChecker.cleanVersionName(this)} · ${EvoUpdateChecker.currentVersionLabel(this)}"
        binding.tvAdminDevice.text =
            "${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        binding.tvAdminCache.text = "Cache: ${formatSize(cacheSizeBytes())}"
        binding.tvAdminAdblock.text =
            "Adblock: ${if (prefs.adBlockEnabled) "On" else "Off"} · cosmetic ${if (prefs.adBlockCosmeticEnabled) "on" else "off"}"
        binding.tvAdminDns.text = "DNS: ${prefs.activeSecureDnsShortName()}"
        val (dohCount, dohNs) = SecureDnsEngine.getDebugDohStats()
        binding.tvAdminDoh.text =
            if (dohCount > 0) "DoH lookups: $dohCount · avg ${dohNs / dohCount / 1_000_000}ms"
            else "DoH lookups: 0"
        binding.tvAdminCurrent.text = "Installed: ${EvoUpdateChecker.currentVersionLabel(this)}"

        binding.switchAdminAdblock.isChecked = prefs.adBlockEnabled
        binding.switchAdminCosmetic.isChecked = prefs.adBlockCosmeticEnabled
        binding.switchAdminTrackers.isChecked = prefs.adBlockTrackerStripEnabled
        binding.switchAdminPopups.isChecked = prefs.adBlockPopupEnabled
        binding.switchAdmin3pCookies.isChecked = prefs.adBlockBlockThirdPartyCookies
        binding.switchAdminDnsChip.isChecked = prefs.showStartPageDnsChip
        isBindingState = false
    }

    private fun applyVisualTheme() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        SettingsDesign.applyChrome(
            activity = this,
            root = binding.adminRoot,
            topAppBar = binding.adminTopBar,
            titleView = binding.tvTitle,
            backButton = binding.btnBack,
            theme = theme
        )
        binding.cardAdminStats.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardAdminToggles.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardAdminReleases.background = SettingsDesign.makeSectionContainer(this, theme)
        SettingsDesign.applyHierarchy(binding.adminContent, theme)
        listOf(
            binding.btnAdminClearCache,
            binding.btnAdminCheckUpdate,
            binding.btnAdminOpenReleases,
            binding.btnAdminOpenDashboard
        ).forEach { it.setTextColor(theme.primaryText) }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.switchAdminAdblock.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.adBlockEnabled = isChecked
        }
        binding.switchAdminCosmetic.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.adBlockCosmeticEnabled = isChecked
        }
        binding.switchAdminTrackers.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.adBlockTrackerStripEnabled = isChecked
        }
        binding.switchAdminPopups.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.adBlockPopupEnabled = isChecked
        }
        binding.switchAdmin3pCookies.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.adBlockBlockThirdPartyCookies = isChecked
        }
        binding.switchAdminDnsChip.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.showStartPageDnsChip = isChecked
        }

        binding.btnAdminClearCache.setOnClickListener {
            try {
                cacheDir.deleteRecursively()
            } catch (_: Exception) {
            }
            bindState()
            EvoToast.show(this, getString(R.string.admin_cache_cleared), Toast.LENGTH_SHORT)
        }

        binding.btnAdminCheckUpdate.setOnClickListener {
            EvoUpdateChecker.checkAndPrompt(this, apkInstallHelper)
        }

        binding.btnAdminOpenReleases.setOnClickListener {
            openUrl("https://github.com/evorez/SECRET/releases")
        }

        binding.btnAdminOpenDashboard.setOnClickListener {
            openUrl(DASHBOARD_URL)
        }
    }

    private fun fetchLatestReleaseInfo() {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { EvoUpdateChecker.fetchLatestRelease() }
            if (isFinishing || isDestroyed) return@launch
            result.onSuccess { rel ->
                val installed = EvoUpdateChecker.cleanVersionName(this@AdminPanelActivity)
                binding.tvAdminLatest.text =
                    if (rel.cleanVersion == installed) "Latest: ${rel.cleanVersion} · up to date"
                    else "Latest: ${rel.cleanVersion} · update available"
            }.onFailure {
                binding.tvAdminLatest.text = "Latest: unavailable (network)"
            }
        }
    }

    private fun cacheSizeBytes(): Long = try {
        cacheDir.walkTopDown().sumOf { if (it.isFile) it.length() else 0L }
    } catch (_: Exception) {
        0L
    }

    private fun formatSize(bytes: Long): String =
        if (bytes >= 1024 * 1024) String.format("%.1f MB", bytes / 1048576.0)
        else "${bytes / 1024} KB"

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            EvoToast.show(this, getString(R.string.could_not_open_url, url), Toast.LENGTH_SHORT)
        }
    }

    companion object {
        /** M22: Vercel-hosted web dashboard (releases + CI monitor). */
        private const val DASHBOARD_URL = "https://evo-admin-evorez.vercel.app"
    }
}
