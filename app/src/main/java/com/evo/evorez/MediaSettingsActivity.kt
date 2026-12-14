package com.evo.evorez

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.evo.evorez.databinding.ActivityMediaSettingsBinding
import com.evo.evorez.media.MediaDiagnostics
import com.evo.evorez.media.MediaSettingsRepository
import com.evo.evorez.ui.EvoToast
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MediaSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMediaSettingsBinding
    private lateinit var prefs: PrefsManager
    private lateinit var mediaSettings: MediaSettingsRepository
    private var isBindingState = false

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        prefs = PrefsManager(this)
        prefs.applyTheme()
        mediaSettings = MediaSettingsRepository.fromContext(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMediaSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        SettingsDesign.applyEdgeToEdgeInsets(
            root = binding.mediaRoot,
            topAppBar = binding.mediaTopBar,
            scrollTarget = binding.mediaScroll
        )
        bindState()
        applyVisualTheme()
        setupListeners()
    }

    override fun onResume() {
        super.onResume()
        bindState()
        applyVisualTheme()
        FontManager.applyToViewTree(window.decorView, this, "MediaSettingsActivity")
    }

    private fun bindState() {
        isBindingState = true
        val caps = MediaDiagnostics.inspectCapabilities(this)
        val bgEnabled = mediaSettings.backgroundPlaybackEnabled

        // 1. Background playback
        binding.switchBackgroundAudio.isChecked = bgEnabled

        binding.switchScreenLockPlayback.isEnabled = bgEnabled
        binding.switchScreenLockPlayback.isChecked = mediaSettings.continueOnScreenLock
        binding.tvScreenLockDesc.text = if (bgEnabled) {
            "Allow background media sessions to keep playing when the device screen locks."
        } else {
            "Enable background media playback above to allow screen-off playback."
        }

        binding.switchMediaNotifications.isEnabled = bgEnabled
        binding.switchMediaNotifications.isChecked = mediaSettings.mediaNotificationsEnabled
        binding.tvMediaNotifsDesc.text = if (bgEnabled) {
            "Show lockscreen and notification shade transport controls while playing in background."
        } else {
            "Enable background media playback above to display media notifications."
        }

        binding.tvSeekIntervalValue.text = "${mediaSettings.seekIntervalSeconds} seconds"

        binding.switchPauseHeadphones.isChecked = mediaSettings.pauseOnHeadphonesDisconnect
        binding.switchResumeInterruption.isChecked = mediaSettings.resumeAfterAudioInterruption

        // 2. Website permissions
        val bgOverrides = mediaSettings.getAllSiteBackgroundOverrides()
        binding.tvWebsiteMediaSummary.text =
            "Default: Background playback ${if (bgEnabled) "Allowed" else "Blocked"}. " +
                "You can also toggle rules per site from Page Info."
        binding.tvSiteBgRulesSummary.text = if (bgOverrides.isEmpty()) {
            "No custom site rules"
        } else {
            "${bgOverrides.size} site override(s) configured"
        }
        binding.btnResetSiteMediaPrefs.isEnabled = bgOverrides.isNotEmpty()

        // 3. Advanced
        binding.switchDiagnostics.isChecked = mediaSettings.diagnosticsEnabled
        MediaDiagnostics.enabled = mediaSettings.diagnosticsEnabled

        binding.tvDeviceCapabilities.text = "Android ${caps.androidRelease} (API ${caps.androidSdk})"

        isBindingState = false
    }

    private fun applyVisualTheme() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        SettingsDesign.applyChrome(
            activity = this,
            root = binding.mediaRoot,
            topAppBar = binding.mediaTopBar,
            titleView = binding.tvTitle,
            backButton = binding.btnBack,
            theme = theme
        )
        val sectionBg = { SettingsDesign.makeSectionContainer(this, theme) }
        binding.cardMediaPlayback.background = sectionBg()
        binding.cardWebsiteMedia.background = sectionBg()
        binding.cardMediaAdvanced.background = sectionBg()
        SettingsDesign.applyHierarchy(binding.mediaContent, theme)
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.switchBackgroundAudio.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            mediaSettings.backgroundPlaybackEnabled = isChecked
            bindState()
        }

        binding.switchScreenLockPlayback.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            mediaSettings.continueOnScreenLock = isChecked
            bindState()
        }

        binding.switchMediaNotifications.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            mediaSettings.mediaNotificationsEnabled = isChecked
            bindState()
        }

        binding.rowSeekInterval.setOnClickListener {
            showSeekIntervalDialog()
        }

        binding.switchPauseHeadphones.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            mediaSettings.pauseOnHeadphonesDisconnect = isChecked
        }

        binding.switchResumeInterruption.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            mediaSettings.resumeAfterAudioInterruption = isChecked
        }

        binding.rowSiteBgRules.setOnClickListener {
            showSiteRulesDialog()
        }

        binding.btnResetSiteMediaPrefs.setOnClickListener {
            val dlg = MaterialAlertDialogBuilder(this)
                .setTitle("Reset website media preferences?")
                .setMessage("Remove all per-site background playback overrides?")
                .setPositiveButton("Reset") { _, _ ->
                    mediaSettings.resetWebsiteMediaPreferences()
                    bindState()
                    EvoToast.show(this,R.string.website_media_preferences_reset, Toast.LENGTH_SHORT)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.ResetSitePrefs")
        }

        binding.switchDiagnostics.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            mediaSettings.diagnosticsEnabled = isChecked
            MediaDiagnostics.enabled = isChecked
            if (!isChecked) {
                MediaDiagnostics.clear()
            }
        }

        binding.btnViewDiagnostics.setOnClickListener {
            showDiagnosticsDialog()
        }

        binding.btnResetAllMediaSettings.setOnClickListener {
            val dlg = MaterialAlertDialogBuilder(this)
                .setTitle("Reset media settings?")
                .setMessage("Restore all background playback, diagnostics, and site rules to recommended defaults?")
                .setPositiveButton("Reset") { _, _ ->
                    mediaSettings.resetAllMediaSettings()
                    MediaDiagnostics.enabled = mediaSettings.diagnosticsEnabled
                    MediaDiagnostics.clear()
                    bindState()
                    EvoToast.show(this,R.string.media_settings_restored_to_defaults, Toast.LENGTH_SHORT)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.ResetAll")
        }
    }

    private fun showSeekIntervalDialog() {
        val intervals = MediaSettingsRepository.ALLOWED_SEEK_INTERVALS
        val labels = intervals.map { "$it seconds" }.toTypedArray()
        val currentIdx = intervals.indexOf(mediaSettings.seekIntervalSeconds).coerceAtLeast(1)
        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle("Seek interval")
            .setSingleChoiceItems(labels, currentIdx) { d, which ->
                mediaSettings.seekIntervalSeconds = intervals[which]
                bindState()
                d.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.SeekInterval")
    }

    private fun showSiteRulesDialog() {
        val overrides = mediaSettings.getAllSiteBackgroundOverrides()
        val items = overrides.entries.map { (host, policy) ->
            val label = if (policy == MediaSettingsRepository.SiteMediaPolicy.ALLOW) "Allow" else "Block"
            "$host — $label"
        }.toTypedArray()

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("Per-site background playback rules")
            .setPositiveButton("Add site") { _, _ ->
                showAddSiteRuleDialog()
            }
            .setNegativeButton(android.R.string.cancel, null)

        if (items.isEmpty()) {
            builder.setMessage("No custom site overrides yet. Tap \"Add site\" or change site media settings from Page Info.")
        } else {
            val hosts = overrides.keys.toList()
            builder.setItems(items) { _, index ->
                val selectedHost = hosts[index]
                showSingleSitePolicyDialog(selectedHost)
            }
        }
        val dlg = builder.show()
        FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.SiteRules")
    }

    private fun showAddSiteRuleDialog() {
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        val input = EditText(this).apply {
            hint = "youtube.com"
            isSingleLine = true
        }
        container.addView(input)

        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle("Add site background rule")
            .setView(container)
            .setPositiveButton("Allow") { _, _ ->
                val norm = MediaSettingsRepository.normalizeHost(input.text?.toString())
                if (norm != null) {
                    mediaSettings.setSiteBackgroundPolicy(norm, MediaSettingsRepository.SiteMediaPolicy.ALLOW)
                    bindState()
                }
            }
            .setNeutralButton("Block") { _, _ ->
                val norm = MediaSettingsRepository.normalizeHost(input.text?.toString())
                if (norm != null) {
                    mediaSettings.setSiteBackgroundPolicy(norm, MediaSettingsRepository.SiteMediaPolicy.BLOCK)
                    bindState()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.AddSiteRule")
    }

    private fun showSingleSitePolicyDialog(host: String) {
        val policies = arrayOf(
            MediaSettingsRepository.SiteMediaPolicy.ALLOW,
            MediaSettingsRepository.SiteMediaPolicy.BLOCK,
            MediaSettingsRepository.SiteMediaPolicy.INHERIT
        )
        val labels = arrayOf("Allow", "Block", "Use default (remove override)")
        val current = mediaSettings.getSiteBackgroundPolicy(host)
        val currentIdx = policies.indexOf(current).coerceAtLeast(0)
        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle(host)
            .setSingleChoiceItems(labels, currentIdx) { d, which ->
                mediaSettings.setSiteBackgroundPolicy(host, policies[which])
                bindState()
                d.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.SingleSitePolicy")
    }

    private fun showDiagnosticsDialog() {
        val report = MediaDiagnostics.formatReport(this)
        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle("Media diagnostics")
            .setMessage(report)
            .setPositiveButton("Copy") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("EVO Media Diagnostics", report))
                EvoToast.show(this,R.string.diagnostics_copied, Toast.LENGTH_SHORT)
            }
            .setNeutralButton("Clear") { _, _ ->
                MediaDiagnostics.clear()
                EvoToast.show(this,R.string.diagnostics_cleared, Toast.LENGTH_SHORT)
            }
            .setNegativeButton(android.R.string.ok, null)
            .show()
        FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.Diagnostics")
    }
}
