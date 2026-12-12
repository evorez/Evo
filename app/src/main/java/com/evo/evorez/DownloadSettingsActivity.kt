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
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign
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
        SettingsDesign.applyEdgeToEdgeInsets(
            root = binding.downloadSettingsRoot,
            topAppBar = binding.downloadTopBar,
            scrollTarget = binding.downloadSettingsScroll
        )
    }

    private fun applyVisualTheme() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        SettingsDesign.applyChrome(
            activity = this,
            root = binding.downloadSettingsRoot,
            topAppBar = binding.downloadTopBar,
            titleView = binding.tvTitle,
            backButton = binding.btnBack,
            theme = theme
        )
        listOf(binding.cardSpeed, binding.cardQueue, binding.cardFiles, binding.cardDebugPerf).forEach { card ->
            card.background = SettingsDesign.makeSectionContainer(this, theme)
        }
        SettingsDesign.applyHierarchy(binding.downloadSettingsContentColumn, theme)
        FontManager.applyToViewTree(window.decorView, this, "DownloadSettingsActivity")
    }

    private fun bindState() {
        isBindingState = true
        when (prefs.downloadMode) {
            PrefsManager.DownloadMode.FAST -> binding.toggleDownloadMode.check(R.id.btnModeFast)
            PrefsManager.DownloadMode.NORMAL -> binding.toggleDownloadMode.check(R.id.btnModeStandard)
        }
        val fastConns = prefs.downloadFastMaxConnections.coerceIn(1, 30)
        binding.seekMaxConnections.progress = fastConns - 1
        binding.tvMaxConnectionsValue.text = "$fastConns"
        binding.containerFastConnections.visibility =
            if (prefs.downloadMode == PrefsManager.DownloadMode.FAST) View.VISIBLE else View.GONE

        binding.switchAdaptiveFallback.isChecked = prefs.downloadAdaptiveFallback
        binding.switchBatteryCap.isChecked = prefs.downloadBatterySaverCap

        val maxConc = prefs.downloadMaxConcurrent.coerceIn(1, 6)
        binding.seekMaxConcurrent.progress = maxConc - 1
        binding.tvMaxConcurrentValue.text = "$maxConc"

        val retryStopIdx = PrefsManager.RETRY_STOPS.indexOf(prefs.downloadMaxRetries)
            .takeIf { it >= 0 } ?: 3
        binding.seekMaxRetries.progress = retryStopIdx
        binding.tvMaxRetriesValue.text = formatRetriesLabel(PrefsManager.RETRY_STOPS[retryStopIdx])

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
                R.id.btnModeStandard -> PrefsManager.DownloadMode.NORMAL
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
                    FastDownloadEngine.notifySettingsChanged(this@DownloadSettingsActivity)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        binding.seekMaxRetries.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val idx = progress.coerceIn(0, PrefsManager.RETRY_STOPS.lastIndex)
                val stopVal = PrefsManager.RETRY_STOPS[idx]
                binding.tvMaxRetriesValue.text = formatRetriesLabel(stopVal)
                if (fromUser && !isBindingState) {
                    prefs.downloadMaxRetries = stopVal
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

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

    private fun formatRetriesLabel(value: Int): String {
        return if (value == PrefsManager.RETRY_INFINITE) "Unlimited" else "$value"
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
