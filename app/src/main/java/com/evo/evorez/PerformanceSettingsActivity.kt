package com.evo.evorez

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.evo.evorez.databinding.ActivityPerformanceSettingsBinding
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign

class PerformanceSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPerformanceSettingsBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        prefs = PrefsManager(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityPerformanceSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        SettingsDesign.applyEdgeToEdgeInsets(
            root = binding.performanceRoot,
            topAppBar = binding.performanceTopBar,
            scrollTarget = binding.performanceScroll
        )
        bindState()
        applyVisualTheme()
        setupListeners()
    }

    override fun onResume() {
        super.onResume()
        bindState()
        applyVisualTheme()
        FontManager.applyToViewTree(window.decorView, this, "PerformanceSettingsActivity")
    }

    private fun bindState() {
        isBindingState = true
        binding.switchLiteMode.isChecked = prefs.liteModeEnabled
        binding.switchDataSaver.isChecked = prefs.dataSaverEnabled
        isBindingState = false
    }

    private fun applyVisualTheme() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        SettingsDesign.applyChrome(
            activity = this,
            root = binding.performanceRoot,
            topAppBar = binding.performanceTopBar,
            titleView = binding.tvTitle,
            backButton = binding.btnBack,
            theme = theme
        )
        binding.cardPerformance.background = SettingsDesign.makeSectionContainer(this, theme)
        SettingsDesign.applyHierarchy(binding.performanceContent, theme)
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.switchLiteMode.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.liteModeEnabled = isChecked
        }

        binding.switchDataSaver.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.dataSaverEnabled = isChecked
        }
    }
}
