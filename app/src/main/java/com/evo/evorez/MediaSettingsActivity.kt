package com.evo.evorez

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.evo.evorez.databinding.ActivityMediaSettingsBinding
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign

class MediaSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMediaSettingsBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        prefs = PrefsManager(this)
        prefs.applyTheme()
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
        binding.switchBackgroundAudio.isChecked = prefs.backgroundAudioEnabled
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
        binding.cardMediaPlayback.background = SettingsDesign.makeSectionContainer(this, theme)
        SettingsDesign.applyHierarchy(binding.mediaContent, theme)
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.switchBackgroundAudio.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) prefs.backgroundAudioEnabled = isChecked
        }
    }
}
