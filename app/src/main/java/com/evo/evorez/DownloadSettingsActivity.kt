package com.evo.evorez

import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import com.evo.evorez.databinding.ActivityDownloadSettingsBinding
import com.evo.evorez.downloads.DownloadPerfLogger
import com.evo.evorez.ui.EvoGlassHelper
import com.evo.evorez.ui.FontManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class DownloadSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDownloadSettingsBinding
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
                    FontManager.applyToViewTree(window.decorView, this, "DownloadSettingsActivity")
                    activeDialog?.takeIf { it.isShowing }?.let { dlg ->
                        FontManager.applyToDialog(dlg, this, "DownloadSettingsActivity.Dialog")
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

        binding = ActivityDownloadSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyInsets()
        bindState()
        applyVisualTheme()
        setupListeners()
        prefs.registerListener(fontPrefListener)
    }

    override fun onResume() {
        super.onResume()
        FontManager.applyToViewTree(window.decorView, this, "DownloadSettingsActivity")
        activeDialog?.takeIf { it.isShowing }?.let { dlg ->
            FontManager.applyToDialog(dlg, this, "DownloadSettingsActivity.Dialog")
        }
    }

    override fun onDestroy() {
        prefs.unregisterListener(fontPrefListener)
        activeDialog?.dismiss()
        activeDialog = null
        super.onDestroy()
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.downloadSettingsRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.downloadSettingsRoot.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right
            )
            binding.downloadSettingsScroll.updatePadding(bottom = bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.downloadSettingsRoot)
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
        return when (prefs.accentTheme) {
            PrefsManager.AccentTheme.BLACK_BLUE -> Color.parseColor(if (isNight) "#0A84FF" else "#007AFF")
            PrefsManager.AccentTheme.BLACK_RED -> Color.parseColor(if (isNight) "#FF453A" else "#FF3B30")
            PrefsManager.AccentTheme.BLACK_GREEN -> Color.parseColor(if (isNight) "#30D158" else "#34C759")
            PrefsManager.AccentTheme.BLACK_PURPLE -> Color.parseColor(if (isNight) "#BF5AF2" else "#AF52DE")
            PrefsManager.AccentTheme.BLACK_WHITE -> Color.parseColor(if (isNight) "#FFFFFF" else "#1C1C1E")
        }
    }

    private fun applyVisualTheme() {
        val isNight = isNightUi()
        val accent = activeAccentColor(isNight)
        val bgColor = if (isNight) Color.BLACK else Color.parseColor("#F2F2F7")
        val primaryText = if (isNight) Color.WHITE else Color.BLACK
        val secondaryText = if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val dividerColor = if (isNight) Color.argb(46, 255, 255, 255) else Color.argb(26, 0, 0, 0)

        binding.downloadSettingsRoot.setBackgroundColor(bgColor)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNight
            isAppearanceLightNavigationBars = !isNight
        }

        listOf(binding.cardSpeed, binding.cardQueue, binding.cardFiles, binding.cardDebugPerf).forEach { card ->
            card.background = EvoGlassHelper.makeGlassSurface(this, isNight, 22f)
        }

        EvoGlassHelper.applyTextAndIconTheme(
            root = binding.downloadSettingsContentColumn,
            primaryText = primaryText,
            secondaryText = secondaryText,
            dividerColor = dividerColor
        )
        binding.btnBack.imageTintList = ColorStateList.valueOf(primaryText)

        styleToggleGroup(binding.toggleDownloadMode, isNight, accent, primaryText)
        styleToggleGroup(binding.toggleMaxRetries, isNight, accent, primaryText)
        styleToggleGroup(binding.toggleDuplicateAction, isNight, accent, primaryText)

        val thumbTint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(accent, if (isNight) Color.parseColor("#E5E5EA") else Color.WHITE)
        )
        val trackTint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(
                Color.argb(120, Color.red(accent), Color.green(accent), Color.blue(accent)),
                if (isNight) Color.argb(72, 255, 255, 255) else Color.argb(48, 0, 0, 0)
            )
        )
        listOf(binding.switchAdaptiveFallback, binding.switchBatteryCap).forEach { sw ->
            sw.thumbTintList = thumbTint
            sw.trackTintList = trackTint
        }

        val accentState = ColorStateList.valueOf(accent)
        listOf(binding.seekMaxConnections, binding.seekMaxConcurrent, binding.seekMinConcurrent).forEach { seek ->
            seek.progressTintList = accentState
            seek.thumbTintList = accentState
        }

        FontManager.applyToViewTree(window.decorView, this, "DownloadSettingsActivity")
    }

    private fun styleToggleGroup(
        group: MaterialButtonToggleGroup,
        isNight: Boolean,
        accent: Int,
        primaryText: Int
    ) {
        val checkedBg = Color.argb(48, Color.red(accent), Color.green(accent), Color.blue(accent))
        val uncheckedStroke = if (isNight) Color.argb(56, 255, 255, 255) else Color.argb(38, 0, 0, 0)
        for (i in 0 until group.childCount) {
            val btn = group.getChildAt(i) as? MaterialButton ?: continue
            val checked = btn.isChecked
            btn.backgroundTintList = ColorStateList.valueOf(if (checked) checkedBg else Color.TRANSPARENT)
            btn.strokeColor = ColorStateList.valueOf(if (checked) accent else uncheckedStroke)
            btn.setTextColor(if (checked) accent else primaryText)
        }
    }

    private fun applyTextHierarchy(root: ViewGroup, primary: Int, secondary: Int, divider: Int) {
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            when {
                child is MaterialButtonToggleGroup -> Unit
                child.tag == "divider" -> child.setBackgroundColor(divider)
                child is android.widget.TextView -> {
                    child.setTextColor(if (child.tag == "secondary") secondary else primary)
                }
                child is ViewGroup -> applyTextHierarchy(child, primary, secondary, divider)
            }
        }
    }

    private fun bindState() {
        isBindingState = true
        when (prefs.downloadMode) {
            PrefsManager.DownloadMode.FAST -> binding.toggleDownloadMode.check(R.id.btnModeFast)
            PrefsManager.DownloadMode.STANDARD -> binding.toggleDownloadMode.check(R.id.btnModeStandard)
        }
        val fastConns = prefs.downloadFastMaxConnections.coerceIn(1, 30)
        binding.seekMaxConnections.progress = fastConns - 1
        binding.tvMaxConnectionsValue.text = "$fastConns"
        binding.containerFastConnections.visibility =
            if (prefs.downloadMode == PrefsManager.DownloadMode.FAST) View.VISIBLE else View.GONE

        binding.switchAdaptiveFallback.isChecked = prefs.downloadAdaptiveFallback
        binding.switchBatteryCap.isChecked = prefs.downloadBatterySaverCap

        val maxConc = prefs.downloadMaxConcurrent.coerceIn(1, 6)
        val minConc = prefs.downloadMinConcurrent.coerceIn(1, maxConc)
        binding.seekMaxConcurrent.progress = maxConc - 1
        binding.tvMaxConcurrentValue.text = "$maxConc"
        binding.seekMinConcurrent.progress = minConc - 1
        binding.tvMinConcurrentValue.text = "$minConc"

        when (prefs.downloadMaxRetries) {
            5 -> binding.toggleMaxRetries.check(R.id.btnRetry5)
            100 -> binding.toggleMaxRetries.check(R.id.btnRetry100)
            PrefsManager.RETRY_INFINITE -> binding.toggleMaxRetries.check(R.id.btnRetryInf)
            else -> binding.toggleMaxRetries.check(R.id.btnRetry10)
        }

        when (prefs.downloadDuplicateAction) {
            PrefsManager.DuplicateDownloadAction.ASK -> binding.toggleDuplicateAction.check(R.id.btnDupAsk)
            PrefsManager.DuplicateDownloadAction.AUTO_RENAME -> binding.toggleDuplicateAction.check(R.id.btnDupRename)
            PrefsManager.DuplicateDownloadAction.SKIP -> binding.toggleDuplicateAction.check(R.id.btnDupSkip)
        }

        binding.cardDebugPerf.visibility =
            if (DownloadPerfLogger.isEnabled(this)) View.VISIBLE else View.GONE
        isBindingState = false
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.toggleDownloadMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isBindingState) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.btnModeStandard -> PrefsManager.DownloadMode.STANDARD
                else -> PrefsManager.DownloadMode.FAST
            }
            prefs.downloadMode = mode
            binding.containerFastConnections.visibility =
                if (mode == PrefsManager.DownloadMode.FAST) View.VISIBLE else View.GONE
            applyVisualTheme()
        }

        binding.seekMaxConnections.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val valConns = (progress + 1).coerceIn(1, 30)
                binding.tvMaxConnectionsValue.text = "$valConns"
                if (fromUser && !isBindingState) {
                    prefs.downloadFastMaxConnections = valConns
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        binding.switchAdaptiveFallback.setOnCheckedChangeListener { _, checked ->
            if (!isBindingState) prefs.downloadAdaptiveFallback = checked
        }

        binding.switchBatteryCap.setOnCheckedChangeListener { _, checked ->
            if (!isBindingState) prefs.downloadBatterySaverCap = checked
        }

        binding.seekMaxConcurrent.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val maxVal = (progress + 1).coerceIn(1, 6)
                binding.tvMaxConcurrentValue.text = "$maxVal"
                if (fromUser && !isBindingState) {
                    prefs.downloadMaxConcurrent = maxVal
                    if (prefs.downloadMinConcurrent > maxVal) {
                        prefs.downloadMinConcurrent = maxVal
                        isBindingState = true
                        binding.seekMinConcurrent.progress = maxVal - 1
                        binding.tvMinConcurrentValue.text = "$maxVal"
                        isBindingState = false
                    }
                    FastDownloadEngine.notifySettingsChanged(this@DownloadSettingsActivity)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        binding.seekMinConcurrent.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val maxAllowed = prefs.downloadMaxConcurrent.coerceIn(1, 6)
                val requestedMin = (progress + 1).coerceIn(1, 6)
                val clampedMin = requestedMin.coerceAtMost(maxAllowed)
                if (requestedMin != clampedMin && seekBar != null) {
                    seekBar.progress = clampedMin - 1
                }
                binding.tvMinConcurrentValue.text = "$clampedMin"
                if (fromUser && !isBindingState) {
                    prefs.downloadMinConcurrent = clampedMin
                    FastDownloadEngine.notifySettingsChanged(this@DownloadSettingsActivity)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        binding.toggleMaxRetries.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isBindingState) return@addOnButtonCheckedListener
            prefs.downloadMaxRetries = when (checkedId) {
                R.id.btnRetry5 -> 5
                R.id.btnRetry100 -> 100
                R.id.btnRetryInf -> PrefsManager.RETRY_INFINITE
                else -> 10
            }
            applyVisualTheme()
        }

        binding.toggleDuplicateAction.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isBindingState) return@addOnButtonCheckedListener
            prefs.downloadDuplicateAction = when (checkedId) {
                R.id.btnDupRename -> PrefsManager.DuplicateDownloadAction.AUTO_RENAME
                R.id.btnDupSkip -> PrefsManager.DuplicateDownloadAction.SKIP
                else -> PrefsManager.DuplicateDownloadAction.ASK
            }
            applyVisualTheme()
        }

        binding.rowViewPerfLog.setOnClickListener {
            showPerfLogDialog()
        }
    }

    private fun showPerfLogDialog() {
        activeDialog?.dismiss()
        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle("Download Engine Telemetry")
            .setMessage(DownloadPerfLogger.dumpFormatted())
            .setNeutralButton("Clear") { _, _ ->
                DownloadPerfLogger.clear()
            }
            .setPositiveButton("Close", null)
            .create()
        activeDialog = dlg
        dlg.show()
        FontManager.applyToDialog(dlg, this, "DownloadSettingsActivity.PerfLog")
    }
}
