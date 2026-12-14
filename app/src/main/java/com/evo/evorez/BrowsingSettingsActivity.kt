package com.evo.evorez

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.evo.evorez.databinding.ActivityBrowsingSettingsBinding
import com.evo.evorez.ui.EvoToast
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class BrowsingSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBrowsingSettingsBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false
    private var activeZoomPreviewDialog: AlertDialog? = null
    private var roleRequestLaunchedAtMs: Long = 0L
    private var rolePromptThrottled = false

    private val defaultBrowserRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val elapsedMs = SystemClock.elapsedRealtime() - roleRequestLaunchedAtMs
        val isDefault = DefaultBrowserHelper.isDefaultBrowser(this)
        updateDefaultBrowserRowVisibility()
        if (!isDefault && elapsedMs < 300L) {
            rolePromptThrottled = true
            DefaultBrowserHelper.openDefaultAppsSettings(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        prefs = PrefsManager(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityBrowsingSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        SettingsDesign.applyEdgeToEdgeInsets(
            root = binding.browsingRoot,
            topAppBar = binding.browsingTopBar,
            scrollTarget = binding.browsingScroll
        )
        bindState()
        applyVisualTheme()
        setupListeners()
    }

    override fun onResume() {
        super.onResume()
        bindState()
        applyVisualTheme()
        FontManager.applyToViewTree(window.decorView, this, "BrowsingSettingsActivity")
        activeZoomPreviewDialog?.takeIf { it.isShowing }?.let { dlg ->
            FontManager.applyToDialog(dlg, this, "BrowsingSettingsActivity.PageZoomPreview")
        }
    }

    override fun onDestroy() {
        activeZoomPreviewDialog?.dismiss()
        activeZoomPreviewDialog = null
        super.onDestroy()
    }

    private fun bindState() {
        isBindingState = true
        binding.tvPageZoomState.text = "${prefs.fontSizePercent}% · Preview & adjust"
        binding.switchSwipeNav.isChecked = prefs.swipeNavigationEnabled
        binding.switchLinkOpenInSourceGroup.isChecked = prefs.linkOpenInSourceGroup
        binding.switchCustomTabWebView.isChecked = prefs.openExternalLinksInCustomTab
        binding.switchImmersive.isChecked = prefs.immersiveMode
        binding.switchKeepScreenOn.isChecked = prefs.keepScreenOn
        updateDownloadsSummary()
        updateDefaultBrowserRowVisibility()
        isBindingState = false
    }

    private fun updateDownloadsSummary() {
        val modeLabel = if (prefs.downloadMode == PrefsManager.DownloadMode.FAST) {
            "Fast (${prefs.downloadFastMaxConnections}x)"
        } else {
            "Standard (1x)"
        }
        val retryLabel = if (prefs.downloadMaxRetries == PrefsManager.RETRY_INFINITE) {
            "Unlimited retries"
        } else {
            "${prefs.downloadMaxRetries} retries"
        }
        binding.tvDownloadsSummary.text = "$modeLabel · ${prefs.downloadMaxConcurrent} simultaneous · $retryLabel"
    }

    private fun updateDefaultBrowserRowVisibility() {
        val vis = if (!DefaultBrowserHelper.isDefaultBrowser(this)) View.VISIBLE else View.GONE
        binding.rowSetDefaultBrowser.visibility = vis
        binding.dividerSetDefaultBrowser.visibility = vis
    }

    private fun applyVisualTheme() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        SettingsDesign.applyChrome(
            activity = this,
            root = binding.browsingRoot,
            topAppBar = binding.browsingTopBar,
            titleView = binding.tvTitle,
            backButton = binding.btnBack,
            theme = theme
        )
        binding.cardBrowsingMain.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardBrowsingFiles.background = SettingsDesign.makeSectionContainer(this, theme)
        SettingsDesign.applyHierarchy(binding.browsingContent, theme)
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.rowPageZoom.setOnClickListener { showPageZoomPreviewDialog() }

        binding.switchSwipeNav.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.swipeNavigationEnabled = isChecked
        }

        binding.switchLinkOpenInSourceGroup.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.linkOpenInSourceGroup = isChecked
        }

        binding.switchCustomTabWebView.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.openExternalLinksInCustomTab = isChecked
        }

        binding.switchImmersive.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.immersiveMode = isChecked
        }

        binding.switchKeepScreenOn.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.keepScreenOn = isChecked
        }

        binding.rowDownloadSettings.setOnClickListener {
            startActivity(Intent(this, DownloadSettingsActivity::class.java))
        }

        binding.rowSetDefaultBrowser.setOnClickListener {
            requestDefaultBrowserFromUi()
        }

        binding.rowFingerprintScroll.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (_: Exception) {
                EvoToast.show(this, getString(R.string.could_not_open_settings), Toast.LENGTH_SHORT)
            }
        }
    }

    private fun requestDefaultBrowserFromUi() {
        if (DefaultBrowserHelper.isDefaultBrowser(this)) {
            updateDefaultBrowserRowVisibility()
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

    private fun showPageZoomPreviewDialog() {
        val originalPct = prefs.fontSizePercent
        var draftPct = originalPct
        val theme = SettingsDesign.resolveTheme(this, prefs)
        val density = resources.displayMetrics.density

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val hPad = (20 * density).toInt()
            val vPad = (12 * density).toInt()
            setPadding(hPad, vPad, hPad, (4 * density).toInt())
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * density).toInt() }
        }
        val tvPct = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            textSize = 17f
            FontManager.applyTextStyle(this, this@BrowsingSettingsActivity, weight = 600)
            setTextColor(theme.primaryText)
        }
        val btnReset = MaterialButton(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            text = "Reset"
            isAllCaps = false
            textSize = 12.5f
            FontManager.applyTextStyle(this, this@BrowsingSettingsActivity, weight = 500)
            SettingsDesign.styleButtonOutlined(this, theme, primaryAccent = false)
        }
        headerRow.addView(tvPct)
        headerRow.addView(btnReset)
        container.addView(headerRow)

        val previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = SettingsDesign.makeSectionContainer(this@BrowsingSettingsActivity, theme, 14f)
            val pad = (14 * density).toInt()
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (14 * density).toInt() }
        }

        val tvPreviewMeta = TextView(this).apply {
            text = "example.org · Reading preview"
            setTextColor(theme.accent)
            FontManager.applyTextStyle(this, this@BrowsingSettingsActivity, weight = 600)
        }
        val tvPreviewTitle = TextView(this).apply {
            text = "How web pages scale with Evo"
            setTextColor(theme.primaryText)
            FontManager.applyTextStyle(this, this@BrowsingSettingsActivity, weight = 600)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (4 * density).toInt() }
        }
        val tvPreviewBody = TextView(this).apply {
            text = "Adjusting Page Zoom scales article and body text across websites while keeping controls legible."
            setTextColor(theme.secondaryText)
            setLineSpacing(0f, 1.25f)
            FontManager.applyTextStyle(this, this@BrowsingSettingsActivity, weight = 400)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * density).toInt() }
        }
        previewCard.addView(tvPreviewMeta)
        previewCard.addView(tvPreviewTitle)
        previewCard.addView(tvPreviewBody)
        container.addView(previewCard)

        val seekBar = SeekBar(this).apply {
            max = 70
            progress = (originalPct - 80).coerceIn(0, 70)
            SettingsDesign.styleSeekBar(this, theme)
        }
        container.addView(seekBar)

        val rangeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (2 * density).toInt() }
        }
        rangeRow.addView(TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            text = "80%"
            textSize = 11.5f
            setTextColor(theme.secondaryText)
        })
        rangeRow.addView(TextView(this).apply {
            text = "150%"
            textSize = 11.5f
            setTextColor(theme.secondaryText)
        })
        container.addView(rangeRow)

        fun renderDraft(pct: Int) {
            draftPct = pct.coerceIn(80, 150)
            val scale = draftPct / 100f
            tvPct.text = "Zoom: $draftPct%"
            tvPreviewMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * scale)
            tvPreviewTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f * scale)
            tvPreviewBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * scale)
            btnReset.isEnabled = draftPct != 100
        }

        renderDraft(originalPct)

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                renderDraft(80 + progress)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        btnReset.setOnClickListener {
            seekBar.progress = 20
            renderDraft(100)
        }

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("Page zoom")
            .setView(container)
            .setPositiveButton("Apply") { _, _ ->
                prefs.fontSizePercent = draftPct
                binding.tvPageZoomState.text = "${prefs.fontSizePercent}% · Preview & adjust"
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                prefs.fontSizePercent = originalPct
            }
            .setOnDismissListener {
                if (activeZoomPreviewDialog === it) activeZoomPreviewDialog = null
            }
        activeZoomPreviewDialog = FontManager.showStyled(builder, this, "BrowsingSettingsActivity.PageZoomPreview")
    }
}
