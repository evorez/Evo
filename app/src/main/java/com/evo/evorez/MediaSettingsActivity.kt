package com.evo.evorez

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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
        val pipSupported = caps.hasPipFeature
        val pipAllowed = pipSupported && mediaSettings.pipEnabled
        val bgEnabled = mediaSettings.backgroundPlaybackEnabled

        // 1. Picture-in-Picture
        binding.switchPipEnabled.isEnabled = pipSupported
        binding.switchPipEnabled.isChecked = pipAllowed
        binding.tvPipEnabledDesc.text = if (pipSupported) {
            "Float active videos in a native Android Picture-in-Picture window."
        } else {
            getString(R.string.pip_unavailable_device)
        }

        val autoSelectable = pipAllowed &&
            mediaSettings.pipActivationMode != MediaSettingsRepository.PipActivationMode.MANUAL_ONLY
        binding.switchAutoPip.isEnabled = autoSelectable
        binding.switchAutoPip.isChecked = mediaSettings.automaticPipEnabled
        binding.tvAutoPipDesc.text = when {
            !pipSupported -> getString(R.string.pip_unavailable_device)
            !mediaSettings.pipEnabled -> "Turn on Picture-in-Picture above to use automatic PiP."
            mediaSettings.pipActivationMode == MediaSettingsRepository.PipActivationMode.MANUAL_ONLY ->
                "Disabled while activation mode is set to Manual activation only."
            else -> "Automatically enter Picture-in-Picture when navigating away or switching apps."
        }

        binding.switchManualPipButton.isEnabled = pipAllowed
        binding.switchManualPipButton.isChecked = mediaSettings.manualPipButtonEnabled

        binding.rowPipActivationMode.isEnabled = pipAllowed
        binding.rowPipActivationMode.alpha = if (pipAllowed) 1f else 0.5f
        binding.tvPipActivationValue.text = when (mediaSettings.pipActivationMode) {
            MediaSettingsRepository.PipActivationMode.FULLSCREEN_ONLY -> "Fullscreen videos only (recommended)"
            MediaSettingsRepository.PipActivationMode.ANY_ELIGIBLE_VIDEO -> "Any eligible playing video"
            MediaSettingsRepository.PipActivationMode.MANUAL_ONLY -> "Manual activation only"
        }

        binding.rowPipSeekInterval.isEnabled = pipAllowed
        binding.rowPipSeekInterval.alpha = if (pipAllowed) 1f else 0.5f
        binding.tvPipSeekIntervalValue.text = "${mediaSettings.seekIntervalSeconds} seconds"

        binding.rowPipDismissBehavior.isEnabled = pipAllowed
        binding.rowPipDismissBehavior.alpha = if (pipAllowed) 1f else 0.5f
        binding.tvPipDismissBehaviorValue.text = when (mediaSettings.pipDismissBehavior) {
            MediaSettingsRepository.PipDismissBehavior.STOP_PLAYBACK -> "Stop playback"
            MediaSettingsRepository.PipDismissBehavior.CONTINUE_BACKGROUND_AUDIO ->
                if (bgEnabled) {
                    "Continue background audio"
                } else {
                    "Continue background audio (requires Background playback ON)"
                }
        }

        // 2. Background playback
        binding.switchBackgroundAudio.isChecked = bgEnabled

        binding.switchScreenLockPlayback.isEnabled = bgEnabled
        binding.switchScreenLockPlayback.isChecked = mediaSettings.continueOnScreenLock
        binding.tvScreenLockDesc.text = if (bgEnabled) {
            "Allow background media and PiP sessions to keep playing when the device screen locks."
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

        binding.switchPauseHeadphones.isChecked = mediaSettings.pauseOnHeadphonesDisconnect
        binding.switchResumeInterruption.isChecked = mediaSettings.resumeAfterAudioInterruption

        // 3. Website permissions
        val pipOverrides = mediaSettings.getAllSitePipOverrides()
        val bgOverrides = mediaSettings.getAllSiteBackgroundOverrides()
        binding.tvWebsiteMediaSummary.text =
            "Defaults: PiP ${if (mediaSettings.pipEnabled) "Allowed" else "Blocked"} · " +
                "Background playback ${if (bgEnabled) "Allowed" else "Blocked"}. " +
                "You can also toggle rules per site from Page Info."
        binding.tvSitePipRulesSummary.text = if (pipOverrides.isEmpty()) {
            "No custom site rules"
        } else {
            "${pipOverrides.size} site override(s) configured"
        }
        binding.tvSiteBgRulesSummary.text = if (bgOverrides.isEmpty()) {
            "No custom site rules"
        } else {
            "${bgOverrides.size} site override(s) configured"
        }
        binding.btnResetSiteMediaPrefs.isEnabled = pipOverrides.isNotEmpty() || bgOverrides.isNotEmpty()

        // 4. Advanced
        binding.switchDiagnostics.isChecked = mediaSettings.diagnosticsEnabled
        MediaDiagnostics.enabled = mediaSettings.diagnosticsEnabled

        binding.tvAndroidPipPermissionStatus.text = when {
            !caps.hasPipFeature -> "Not supported by Android on this device"
            caps.isAppOpsPipAllowed -> "Allowed in Android system settings (tap to open)"
            else -> "Denied in Android system settings — tap to allow"
        }
        binding.tvDeviceCapabilities.text = buildString {
            append("Android ${caps.androidRelease} (API ${caps.androidSdk})")
            append(" · PiP feature: ").append(if (caps.hasPipFeature) "Yes" else "No")
            append("\nAuto-Enter API (12+): ").append(if (caps.supportsAutoEnter) "Supported" else "Fallback onUserLeaveHint")
            append(" · Seamless Resize: ").append(if (caps.supportsSeamlessResize) "Yes" else "No")
        }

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
        binding.cardPipSettings.background = sectionBg()
        binding.cardMediaPlayback.background = sectionBg()
        binding.cardWebsiteMedia.background = sectionBg()
        binding.cardMediaAdvanced.background = sectionBg()
        SettingsDesign.applyHierarchy(binding.mediaContent, theme)
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.switchPipEnabled.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            mediaSettings.pipEnabled = isChecked
            bindState()
        }

        binding.switchAutoPip.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            mediaSettings.automaticPipEnabled = isChecked
            bindState()
        }

        binding.switchManualPipButton.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            mediaSettings.manualPipButtonEnabled = isChecked
            bindState()
        }

        binding.rowPipActivationMode.setOnClickListener {
            showActivationModeDialog()
        }

        binding.rowPipSeekInterval.setOnClickListener {
            showSeekIntervalDialog()
        }

        binding.rowPipDismissBehavior.setOnClickListener {
            showDismissBehaviorDialog()
        }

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

        binding.switchPauseHeadphones.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            mediaSettings.pauseOnHeadphonesDisconnect = isChecked
        }

        binding.switchResumeInterruption.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            mediaSettings.resumeAfterAudioInterruption = isChecked
        }

        binding.rowSitePipRules.setOnClickListener {
            showSiteRulesDialog(isPip = true)
        }

        binding.rowSiteBgRules.setOnClickListener {
            showSiteRulesDialog(isPip = false)
        }

        binding.btnResetSiteMediaPrefs.setOnClickListener {
            val dlg = MaterialAlertDialogBuilder(this)
                .setTitle("Reset website media preferences?")
                .setMessage("Remove all per-site Picture-in-Picture and background playback overrides?")
                .setPositiveButton("Reset") { _, _ ->
                    mediaSettings.resetWebsiteMediaPreferences()
                    bindState()
                    EvoToast.show(this, "Website media preferences reset", Toast.LENGTH_SHORT)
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

        binding.rowAndroidPipPermission.setOnClickListener {
            openAndroidPipSettings()
        }

        binding.btnResetAllMediaSettings.setOnClickListener {
            val dlg = MaterialAlertDialogBuilder(this)
                .setTitle("Reset media settings?")
                .setMessage("Restore all Picture-in-Picture, background playback, diagnostics, and site rules to recommended defaults?")
                .setPositiveButton("Reset") { _, _ ->
                    mediaSettings.resetAllMediaSettings()
                    MediaDiagnostics.enabled = mediaSettings.diagnosticsEnabled
                    MediaDiagnostics.clear()
                    bindState()
                    EvoToast.show(this, "Media settings restored to defaults", Toast.LENGTH_SHORT)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.ResetAll")
        }
    }

    private fun showActivationModeDialog() {
        val modes = arrayOf(
            MediaSettingsRepository.PipActivationMode.FULLSCREEN_ONLY,
            MediaSettingsRepository.PipActivationMode.ANY_ELIGIBLE_VIDEO,
            MediaSettingsRepository.PipActivationMode.MANUAL_ONLY
        )
        val labels = arrayOf(
            "Fullscreen videos only",
            "Any eligible playing video",
            "Manual activation only"
        )
        val currentIdx = modes.indexOf(mediaSettings.pipActivationMode).coerceAtLeast(0)
        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle("PiP activation mode")
            .setSingleChoiceItems(labels, currentIdx) { d, which ->
                mediaSettings.pipActivationMode = modes[which]
                bindState()
                d.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.ActivationMode")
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

    private fun showDismissBehaviorDialog() {
        val options = arrayOf(
            MediaSettingsRepository.PipDismissBehavior.STOP_PLAYBACK,
            MediaSettingsRepository.PipDismissBehavior.CONTINUE_BACKGROUND_AUDIO
        )
        val labels = arrayOf(
            "Stop playback",
            "Continue background audio"
        )
        val currentIdx = options.indexOf(mediaSettings.pipDismissBehavior).coerceAtLeast(0)
        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle("PiP dismissal behavior")
            .setSingleChoiceItems(labels, currentIdx) { d, which ->
                mediaSettings.pipDismissBehavior = options[which]
                bindState()
                d.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.DismissBehavior")
    }

    private fun showSiteRulesDialog(isPip: Boolean) {
        val overrides = if (isPip) {
            mediaSettings.getAllSitePipOverrides()
        } else {
            mediaSettings.getAllSiteBackgroundOverrides()
        }
        val title = if (isPip) {
            "Per-site Picture-in-Picture rules"
        } else {
            "Per-site background playback rules"
        }
        val items = overrides.entries.map { (host, policy) ->
            val label = if (policy == MediaSettingsRepository.SiteMediaPolicy.ALLOW) "Allow" else "Block"
            "$host — $label"
        }.toTypedArray()

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setPositiveButton("Add site") { _, _ ->
                showAddSiteRuleDialog(isPip)
            }
            .setNegativeButton(android.R.string.cancel, null)

        if (items.isEmpty()) {
            builder.setMessage("No custom site overrides yet. Tap \"Add site\" or change site media settings from Page Info.")
        } else {
            val hosts = overrides.keys.toList()
            builder.setItems(items) { _, index ->
                val selectedHost = hosts[index]
                showSingleSitePolicyDialog(selectedHost, isPip)
            }
        }
        val dlg = builder.show()
        FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.SiteRules")
    }

    private fun showAddSiteRuleDialog(isPip: Boolean) {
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
            .setTitle(if (isPip) "Add site PiP rule" else "Add site background rule")
            .setView(container)
            .setPositiveButton("Allow") { _, _ ->
                val norm = MediaSettingsRepository.normalizeHost(input.text?.toString())
                if (norm != null) {
                    if (isPip) {
                        mediaSettings.setSitePipPolicy(norm, MediaSettingsRepository.SiteMediaPolicy.ALLOW)
                    } else {
                        mediaSettings.setSiteBackgroundPolicy(norm, MediaSettingsRepository.SiteMediaPolicy.ALLOW)
                    }
                    bindState()
                }
            }
            .setNeutralButton("Block") { _, _ ->
                val norm = MediaSettingsRepository.normalizeHost(input.text?.toString())
                if (norm != null) {
                    if (isPip) {
                        mediaSettings.setSitePipPolicy(norm, MediaSettingsRepository.SiteMediaPolicy.BLOCK)
                    } else {
                        mediaSettings.setSiteBackgroundPolicy(norm, MediaSettingsRepository.SiteMediaPolicy.BLOCK)
                    }
                    bindState()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.AddSiteRule")
    }

    private fun showSingleSitePolicyDialog(host: String, isPip: Boolean) {
        val policies = arrayOf(
            MediaSettingsRepository.SiteMediaPolicy.ALLOW,
            MediaSettingsRepository.SiteMediaPolicy.BLOCK,
            MediaSettingsRepository.SiteMediaPolicy.INHERIT
        )
        val labels = arrayOf("Allow", "Block", "Use default (remove override)")
        val current = if (isPip) mediaSettings.getSitePipPolicy(host) else mediaSettings.getSiteBackgroundPolicy(host)
        val currentIdx = policies.indexOf(current).coerceAtLeast(0)
        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle(host)
            .setSingleChoiceItems(labels, currentIdx) { d, which ->
                if (isPip) {
                    mediaSettings.setSitePipPolicy(host, policies[which])
                } else {
                    mediaSettings.setSiteBackgroundPolicy(host, policies[which])
                }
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
            .setTitle("Media & PiP diagnostics")
            .setMessage(report)
            .setPositiveButton("Copy") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("EVO Media Diagnostics", report))
                EvoToast.show(this, "Diagnostics copied", Toast.LENGTH_SHORT)
            }
            .setNeutralButton("Clear") { _, _ ->
                MediaDiagnostics.clear()
                EvoToast.show(this, "Diagnostics cleared", Toast.LENGTH_SHORT)
            }
            .setNegativeButton(android.R.string.ok, null)
            .show()
        FontManager.applyToDialog(dlg, this, "MediaSettingsActivity.Diagnostics")
    }

    private fun openAndroidPipSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                "android.settings.PICTURE_IN_PICTURE_SETTINGS",
                Uri.parse("package:$packageName")
            )
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName")
            )
        }
        try {
            startActivity(intent)
        } catch (_: Throwable) {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (_: Throwable) {
                EvoToast.show(this, "Unable to open system PiP settings", Toast.LENGTH_SHORT)
            }
        }
    }
}
