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
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.rowCheckUpdates.setOnClickListener {
            EvoUpdateChecker.checkAndPrompt(this, apkInstallHelper)
        }

        // M22: secret Admin Panel — long-press the version row.
        binding.tvAboutVersion.setOnLongClickListener {
            startActivity(Intent(this, AdminPanelActivity::class.java))
            true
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
