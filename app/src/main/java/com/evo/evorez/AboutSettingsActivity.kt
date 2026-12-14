package com.evo.evorez

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.evo.evorez.databinding.ActivityAboutSettingsBinding
import com.evo.evorez.downloads.ApkInstallHelper
import com.evo.evorez.downloads.EvoUpdateChecker
import com.evo.evorez.ui.EvoGlassHelper
import com.evo.evorez.ui.EvoToast
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign
import kotlin.math.roundToInt

class AboutSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAboutSettingsBinding
    private lateinit var prefs: PrefsManager
    private lateinit var apkInstallHelper: ApkInstallHelper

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
        binding = ActivityAboutSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        apkInstallHelper = ApkInstallHelper(
            activity = this,
            prefs = prefs,
            unknownSourcesLauncher = updateUnknownSourcesLauncher,
            installerLauncher = updateInstallerLauncher
        )

        SettingsDesign.applyEdgeToEdgeInsets(
            root = binding.aboutRoot,
            topAppBar = binding.aboutTopBar,
            scrollTarget = binding.aboutScroll
        )
        bindState()
        applyVisualTheme()
        setupListeners()
    }

    override fun onResume() {
        super.onResume()
        bindState()
        applyVisualTheme()
        FontManager.applyToViewTree(window.decorView, this, "AboutSettingsActivity")
    }

    private fun bindState() {
        val cleanVersion = EvoUpdateChecker.cleanVersionName(this)
        binding.tvAboutVersion.text = "Version $cleanVersion"
        binding.tvUpdateVersionState.text =
            "Installed ${EvoUpdateChecker.currentVersionLabel(this)} · GitHub Releases"

        val count = LocalDebugLog.count(this)
        val lastCrash = CrashLogger.getLastCrashSummary(this)
        binding.tvDebugLogStatus.text = if (count == 0) {
            "Local error log · No caught exceptions"
        } else {
            "Local error log · $count caught exception${if (count == 1) "" else "s"} (last 50)"
        }
        binding.tvLastCrashStatus.text = if (lastCrash == null) {
            getString(R.string.crash_none)
        } else {
            getString(R.string.crash_last, lastCrash.formattedUtcTime, lastCrash.exceptionSimpleName)
        }
        binding.btnClearDebugLog.isEnabled = count > 0 || lastCrash != null
    }

    private fun applyVisualTheme() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        val density = resources.displayMetrics.density
        SettingsDesign.applyChrome(
            activity = this,
            root = binding.aboutRoot,
            topAppBar = binding.aboutTopBar,
            titleView = binding.tvTitle,
            backButton = binding.btnBack,
            theme = theme
        )
        binding.cardAboutBrand.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardDiagnostics.background = SettingsDesign.makeSectionContainer(this, theme)
        SettingsDesign.applyHierarchy(binding.aboutContent, theme)

        EvoGlassHelper.applyBrandLogoSurface(binding.ivAboutBrand, isDark = theme.isNight)
        listOf(binding.btnAboutTelegram, binding.btnAboutGithub).forEach { btn ->
            btn.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(theme.selectorTrackColor)
                setStroke((0.8f * density).roundToInt().coerceAtLeast(1), theme.strokeColor)
            }
            btn.imageTintList = ColorStateList.valueOf(theme.primaryText)
        }
        SettingsDesign.styleButtonOutlined(binding.btnCopyDebugLog, theme, primaryAccent = true)
        SettingsDesign.styleButtonOutlined(binding.btnCopyLastCrash, theme, primaryAccent = false)
        SettingsDesign.styleButtonOutlined(binding.btnClearDebugLog, theme, primaryAccent = false)
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.rowCheckUpdates.setOnClickListener {
            EvoUpdateChecker.checkAndPrompt(this, apkInstallHelper)
        }

        binding.btnCopyDebugLog.setOnClickListener {
            val report = LocalDebugLog.formatReport(this)
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Evo Debug Log", report))
            EvoToast.show(this,this.getString(R.string.debug_log_copied_localdebuglog_count_this_entries, LocalDebugLog.count(this)), Toast.LENGTH_SHORT)
        }

        binding.btnCopyLastCrash.setOnClickListener {
            val report = CrashLogger.readLastCrashReport(this)
            if (report.isNullOrBlank()) {
                EvoToast.show(this,R.string.no_crash_recorded, Toast.LENGTH_SHORT)
                return@setOnClickListener
            }
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Evo Crash Report", report))
            EvoToast.show(this,R.string.last_crash_copied, Toast.LENGTH_SHORT)
        }

        binding.btnClearDebugLog.setOnClickListener {
            LocalDebugLog.clear(this)
            CrashLogger.clear(this)
            bindState()
            EvoToast.show(this,R.string.local_debug_log_cleared, Toast.LENGTH_SHORT)
        }

        binding.btnAboutTelegram.setOnClickListener {
            openExternalOrBrowserUrl("https://t.me/Evorez")
        }

        binding.btnAboutGithub.setOnClickListener {
            openExternalOrBrowserUrl("https://github.com/evorez/SECRET")
        }
    }

    private fun openExternalOrBrowserUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            try {
                startActivity(
                    Intent(this, BrowserActivity::class.java).apply {
                        action = Intent.ACTION_VIEW
                        data = Uri.parse(url)
                        putExtra(com.evo.evorez.customtabs.CustomTabIntentHelper.EXTRA_FORCE_MAIN_BROWSER, true)
                    }
                )
            } catch (_: Exception) {
                EvoToast.show(this,this.getString(R.string.could_not_open_url, url), Toast.LENGTH_SHORT)
            }
        }
    }
}
