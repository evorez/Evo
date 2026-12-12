package com.evo.evorez

import android.content.res.ColorStateList
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.evo.evorez.databinding.ActivitySearchSettingsBinding
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign
import kotlin.math.roundToInt

class SearchSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySearchSettingsBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        prefs = PrefsManager(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivitySearchSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        SettingsDesign.applyEdgeToEdgeInsets(
            root = binding.searchSettingsRoot,
            topAppBar = binding.searchTopBar,
            scrollTarget = binding.searchScroll
        )
        bindState()
        applyVisualTheme()
        setupListeners()
    }

    override fun onResume() {
        super.onResume()
        bindState()
        applyVisualTheme()
        FontManager.applyToViewTree(window.decorView, this, "SearchSettingsActivity")
    }

    private fun bindState() {
        isBindingState = true
        binding.switchShowSearchBar.isChecked = prefs.showStartPageSearchBar
        binding.switchYoutubeChip.isChecked = prefs.showYoutubeSearchChip
        isBindingState = false
    }

    private fun applyVisualTheme() {
        val theme = SettingsDesign.resolveTheme(this, prefs)
        SettingsDesign.applyChrome(
            activity = this,
            root = binding.searchSettingsRoot,
            topAppBar = binding.searchTopBar,
            titleView = binding.tvTitle,
            backButton = binding.btnBack,
            theme = theme
        )
        binding.cardSearchEngines.background = SettingsDesign.makeSectionContainer(this, theme)
        binding.cardStartPageSearch.background = SettingsDesign.makeSectionContainer(this, theme)
        renderEngineRows(theme)
        SettingsDesign.applyHierarchy(binding.searchContent, theme)
    }

    private fun renderEngineRows(theme: SettingsDesign.Theme) {
        val container = binding.cardSearchEngines
        container.removeAllViews()
        val density = resources.displayMetrics.density
        val engines = PrefsManager.SearchEngine.entries
        val active = prefs.searchEngine
        val radioTint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(theme.accent, theme.mutedText)
        )
        val outValue = TypedValue()
        theme.let {
            this.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
        }

        engines.forEachIndexed { index, engine ->
            val selected = engine == active
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = (54 * density).roundToInt()
                setPadding(
                    (16 * density).roundToInt(),
                    (10 * density).roundToInt(),
                    (14 * density).roundToInt(),
                    (10 * density).roundToInt()
                )
                setBackgroundResource(outValue.resourceId)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (prefs.searchEngine != engine) {
                        prefs.searchEngine = engine
                        renderEngineRows(theme)
                    }
                }
            }

            val label = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = engine.label
                textSize = 15f
                setTextColor(theme.primaryText)
                FontManager.applyTextStyle(this, this@SearchSettingsActivity, weight = if (selected) 600 else 500)
            }
            val radio = RadioButton(this).apply {
                isChecked = selected
                isClickable = false
                isFocusable = false
                buttonTintList = radioTint
            }

            row.addView(label)
            row.addView(radio)
            container.addView(row)

            if (index < engines.lastIndex) {
                val divider = View(this).apply {
                    tag = "divider"
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (0.6f * density).roundToInt().coerceAtLeast(1)
                    ).apply {
                        marginStart = (16 * density).roundToInt()
                        marginEnd = (16 * density).roundToInt()
                    }
                    setBackgroundColor(theme.dividerColor)
                }
                container.addView(divider)
            }
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.switchShowSearchBar.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.showStartPageSearchBar = isChecked
                prefs.markHomepageCustomized()
            }
        }

        binding.switchYoutubeChip.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingState) {
                prefs.showYoutubeSearchChip = isChecked
                prefs.markHomepageCustomized()
            }
        }
    }
}
