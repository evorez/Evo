package com.evo.evorez

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.evo.evorez.databinding.ActivityStartPageSettingsBinding
import com.evo.evorez.ui.EvoGlassHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.launch
import java.io.File
import java.util.Collections

class StartPageSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStartPageSettingsBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false
    private val sectionItems = mutableListOf<PrefsManager.HomeSectionId>()
    private lateinit var sectionAdapter: RecyclerView.Adapter<RecyclerView.ViewHolder>
    private lateinit var sectionTouchHelper: ItemTouchHelper

    private val pickAvatarLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            lifecycleScope.launch {
                val result = prefs.saveProfileAvatarFromUri(this@StartPageSettingsActivity, uri)
                if (isDestroyed) return@launch
                when (result) {
                    is ImageImporter.ImportResult.Success -> {
                        prefs.homeHeaderMode = PrefsManager.HomeHeaderMode.PROFILE
                        prefs.markHomepageCustomized()
                        bindInitialState()
                        Toast.makeText(this@StartPageSettingsActivity, "Avatar saved", Toast.LENGTH_SHORT).show()
                    }
                    is ImageImporter.ImportResult.Failure -> {
                        Toast.makeText(this@StartPageSettingsActivity, result.message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private val pickWallpaperLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            lifecycleScope.launch {
                val result = prefs.saveWallpaperFromUri(this@StartPageSettingsActivity, uri)
                if (isDestroyed) return@launch
                when (result) {
                    is ImageImporter.ImportResult.Success -> {
                        prefs.homeBackgroundMode = PrefsManager.HomeBackgroundMode.WALLPAPER
                        bindInitialState()
                        Toast.makeText(this@StartPageSettingsActivity, "Start Page wallpaper saved", Toast.LENGTH_SHORT).show()
                    }
                    is ImageImporter.ImportResult.Failure -> {
                        if (prefs.homepageBgUri.isBlank() &&
                            prefs.homeBackgroundMode == PrefsManager.HomeBackgroundMode.WALLPAPER
                        ) {
                            prefs.homeBackgroundMode = PrefsManager.HomeBackgroundMode.SOLID
                        }
                        bindInitialState()
                        Toast.makeText(this@StartPageSettingsActivity, result.message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        } else if (prefs.homepageBgUri.isBlank() &&
            prefs.homeBackgroundMode == PrefsManager.HomeBackgroundMode.WALLPAPER
        ) {
            prefs.homeBackgroundMode = PrefsManager.HomeBackgroundMode.SOLID
            bindInitialState()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = PrefsManager(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityStartPageSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applySystemBarInsets()
        setupSectionsRecycler()
        bindInitialState()
        applyVisualTheme()
        setupListeners()
    }

    private fun applySystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.startPageSettingsRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.startPageSettingsRoot.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right
            )
            binding.startPageSettingsScroll.updatePadding(bottom = bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.startPageSettingsRoot)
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

    private fun accentColorInt(): Int {
        val dark = isNightUi()
        return when (prefs.accentTheme) {
            PrefsManager.AccentTheme.BLACK_BLUE -> Color.parseColor(if (dark) "#0A84FF" else "#007AFF")
            PrefsManager.AccentTheme.BLACK_RED -> Color.parseColor(if (dark) "#FF453A" else "#FF3B30")
            PrefsManager.AccentTheme.BLACK_GREEN -> Color.parseColor(if (dark) "#30D158" else "#34C759")
            PrefsManager.AccentTheme.BLACK_PURPLE -> Color.parseColor(if (dark) "#BF5AF2" else "#AF52DE")
            PrefsManager.AccentTheme.BLACK_WHITE -> if (dark) Color.WHITE else Color.parseColor("#1C1C1E")
        }
    }

    private fun applyVisualTheme() {
        val isNight = isNightUi()
        val bg = if (isNight) Color.BLACK else Color.parseColor("#F2F2F7")
        val primaryText = if (isNight) Color.WHITE else Color.BLACK
        val secondaryText = if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val dividerColor = if (isNight) Color.argb(46, 255, 255, 255) else Color.argb(26, 0, 0, 0)
        val btnBg = accentColorInt()

        window.decorView.setBackgroundColor(bg)
        binding.startPageSettingsRoot.setBackgroundColor(bg)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNight
            isAppearanceLightNavigationBars = !isNight
        }

        listOf(
            binding.cardHomePresets,
            binding.cardHomeHeaderProfile,
            binding.cardHomeLayoutOptions,
            binding.cardHomeSections,
            binding.cardHomeBackground
        ).forEach { card ->
            card.background = EvoGlassHelper.makeGlassSurface(this, isNight, 22f)
        }

        EvoGlassHelper.applyTextAndIconTheme(
            root = binding.startPageSettingsContentColumn,
            primaryText = primaryText,
            secondaryText = secondaryText,
            dividerColor = dividerColor
        )

        val toggleBg = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Color.argb(42, Color.red(btnBg), Color.green(btnBg), Color.blue(btnBg)), Color.TRANSPARENT)
        )
        val toggleFg = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(btnBg, primaryText)
        )
        val toggleStroke = ColorStateList.valueOf(dividerColor)
        listOf<MaterialButtonToggleGroup>(
            binding.toggleHomePreset,
            binding.toggleHeaderMode,
            binding.toggleProfilePosition,
            binding.toggleSearchPosition,
            binding.toggleFavColumns,
            binding.toggleFrequentCount,
            binding.toggleBackgroundMode
        ).forEach { group ->
            for (i in 0 until group.childCount) {
                val btn = group.getChildAt(i) as? MaterialButton ?: continue
                btn.backgroundTintList = toggleBg
                btn.setTextColor(toggleFg)
                btn.strokeColor = toggleStroke
            }
        }
        sectionAdapter.notifyDataSetChanged()
        updateAvatarPreview()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupSectionsRecycler() {
        val density = resources.displayMetrics.density
        sectionAdapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount(): Int = sectionItems.size

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val row = LinearLayout(parent.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding((4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt())
                    layoutParams = RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                val tvDrag = TextView(parent.context).apply {
                    id = android.R.id.icon1
                    text = "≡"
                    textSize = 19f
                    setPadding((4 * density).toInt(), (4 * density).toInt(), (12 * density).toInt(), (4 * density).toInt())
                }
                val tvLabel = TextView(parent.context).apply {
                    id = android.R.id.text1
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    textSize = 14f
                }
                val sw = MaterialSwitch(parent.context).apply {
                    id = android.R.id.checkbox
                }
                row.addView(tvDrag)
                row.addView(tvLabel)
                row.addView(sw)
                return object : RecyclerView.ViewHolder(row) {}
            }

            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val item = sectionItems[position]
                val isNight = isNightUi()
                val primary = if (isNight) Color.WHITE else Color.BLACK
                val secondary = if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
                val row = holder.itemView as LinearLayout
                val tvDrag = row.findViewById<TextView>(android.R.id.icon1)
                val tvLabel = row.findViewById<TextView>(android.R.id.text1)
                val sw = row.findViewById<MaterialSwitch>(android.R.id.checkbox)

                tvDrag.setTextColor(secondary)
                tvLabel.setTextColor(primary)
                tvLabel.text = item.label

                sw.setOnCheckedChangeListener(null)
                sw.isChecked = prefs.isHomeSectionEnabled(item)
                sw.setOnCheckedChangeListener { _, isChecked ->
                    prefs.setHomeSectionEnabled(item, isChecked)
                    markCustomPresetUi()
                }

                tvDrag.setOnTouchListener { _, ev ->
                    if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                        sectionTouchHelper.startDrag(holder)
                    }
                    false
                }
                row.setOnLongClickListener {
                    sectionTouchHelper.startDrag(holder)
                    true
                }
            }
        }

        sectionTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from in sectionItems.indices && to in sectionItems.indices) {
                    Collections.swap(sectionItems, from, to)
                    sectionAdapter.notifyItemMoved(from, to)
                    prefs.homeSectionOrder = sectionItems.toList()
                    markCustomPresetUi()
                    return true
                }
                return false
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
        })

        binding.rvHomeSections.layoutManager = LinearLayoutManager(this)
        binding.rvHomeSections.adapter = sectionAdapter
        sectionTouchHelper.attachToRecyclerView(binding.rvHomeSections)
    }

    private fun updateAvatarPreview() {
        val path = prefs.homeProfileAvatarPath
        val bmp = if (path.isNotBlank() && File(path).exists()) {
            try {
                BitmapFactory.decodeFile(path)
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        if (bmp != null) {
            binding.ivProfilePreview.setImageBitmap(bmp)
        } else {
            val density = resources.displayMetrics.density
            val sz = (48 * density).toInt().coerceAtLeast(48)
            val accent = accentColorInt()
            val placeholder = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
            val c = Canvas(placeholder)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
            val r = sz / 2f
            c.drawCircle(r, r, r, p)
            val letter = prefs.homeProfileName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "E"
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (ColorUtils.calculateLuminance(accent) > 0.6) Color.BLACK else Color.WHITE
                textSize = sz * 0.44f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }
            c.drawText(letter, r, r - (tp.descent() + tp.ascent()) / 2f, tp)
            binding.ivProfilePreview.setImageBitmap(placeholder)
        }
    }

    private fun updatePresetUiOnly() {
        isBindingState = true
        when (prefs.homepageLayout) {
            PrefsManager.HomepageLayout.COMPACT -> {
                binding.toggleHomePreset.check(R.id.btnPresetCompact)
                binding.tvPresetBadge.text = "Compact"
            }
            PrefsManager.HomepageLayout.MINIMAL -> {
                binding.toggleHomePreset.check(R.id.btnPresetMinimal)
                binding.tvPresetBadge.text = "Minimal"
            }
            PrefsManager.HomepageLayout.CUSTOM -> {
                binding.toggleHomePreset.check(R.id.btnPresetCustom)
                binding.tvPresetBadge.text = "Custom"
            }
        }
        isBindingState = false
    }

    private fun markCustomPresetUi() {
        prefs.markHomepageCustomized()
        updatePresetUiOnly()
    }

    private fun bindInitialState() {
        isBindingState = true

        updatePresetUiOnly()
        isBindingState = true

        when (prefs.homeHeaderMode) {
            PrefsManager.HomeHeaderMode.LOGO -> binding.toggleHeaderMode.check(R.id.btnHeaderLogo)
            PrefsManager.HomeHeaderMode.PROFILE -> binding.toggleHeaderMode.check(R.id.btnHeaderProfile)
            PrefsManager.HomeHeaderMode.NONE -> binding.toggleHeaderMode.check(R.id.btnHeaderNone)
        }
        binding.switchShowHomeTitle.isChecked = prefs.homeTitleVisible
        if (binding.etCustomHomeTitle.text.toString() != prefs.homeCustomTitle) {
            binding.etCustomHomeTitle.setText(prefs.homeCustomTitle)
        }
        if (binding.etProfileName.text.toString() != prefs.homeProfileName) {
            binding.etProfileName.setText(prefs.homeProfileName)
        }
        if (binding.etProfileTagline.text.toString() != prefs.homeProfileTagline) {
            binding.etProfileTagline.setText(prefs.homeProfileTagline)
        }
        binding.switchProfileGreeting.isChecked = prefs.homeProfileGreetingEnabled
        when (prefs.homeProfilePosition) {
            PrefsManager.ProfilePosition.LEFT -> binding.toggleProfilePosition.check(R.id.btnProfileLeft)
            PrefsManager.ProfilePosition.CENTER -> binding.toggleProfilePosition.check(R.id.btnProfileCenter)
        }

        when (prefs.homeSearchPosition) {
            PrefsManager.HomeSearchPosition.TOP -> binding.toggleSearchPosition.check(R.id.btnSearchTop)
            PrefsManager.HomeSearchPosition.CENTER -> binding.toggleSearchPosition.check(R.id.btnSearchCenter)
            PrefsManager.HomeSearchPosition.BOTTOM -> binding.toggleSearchPosition.check(R.id.btnSearchBottom)
        }

        binding.toggleFavColumns.check(if (prefs.homeFavoritesColumns == 5) R.id.btnFavCols5 else R.id.btnFavCols4)
        binding.switchFavLabels.isChecked = prefs.homeFavoritesLabels

        when (prefs.homeFrequentCount) {
            0 -> binding.toggleFrequentCount.check(R.id.btnFreq0)
            8 -> binding.toggleFrequentCount.check(R.id.btnFreq8)
            else -> binding.toggleFrequentCount.check(R.id.btnFreq4)
        }

        sectionItems.clear()
        sectionItems.addAll(prefs.homeSectionOrder)
        sectionAdapter.notifyDataSetChanged()

        when (prefs.homeBackgroundMode) {
            PrefsManager.HomeBackgroundMode.SOLID -> binding.toggleBackgroundMode.check(R.id.btnBgSolid)
            PrefsManager.HomeBackgroundMode.AMBIENT -> binding.toggleBackgroundMode.check(R.id.btnBgAmbient)
            PrefsManager.HomeBackgroundMode.WALLPAPER -> binding.toggleBackgroundMode.check(R.id.btnBgWallpaper)
        }
        binding.layoutBgWallpaperOptions.visibility =
            if (prefs.homeBackgroundMode == PrefsManager.HomeBackgroundMode.WALLPAPER) View.VISIBLE else View.GONE
        binding.seekBgDim.progress = prefs.wallpaperDimPercent
        binding.tvBgDimLabel.text = "Background Dim: ${prefs.wallpaperDimPercent}%"
        binding.seekBgBlur.progress = prefs.wallpaperBlurRadius
        binding.tvBgBlurLabel.text = "Background Blur: ${prefs.wallpaperBlurRadius}"
        binding.btnRemoveBgWallpaper.visibility =
            if (prefs.homepageBgUri.isNotBlank()) View.VISIBLE else View.GONE

        updateAvatarPreview()
        isBindingState = false
    }

    private fun setupListeners() {
        binding.btnStartPageBack.setOnClickListener { finish() }

        binding.toggleHomePreset.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            val preset = when (checkedId) {
                R.id.btnPresetMinimal -> PrefsManager.HomepageLayout.MINIMAL
                R.id.btnPresetCustom -> PrefsManager.HomepageLayout.CUSTOM
                else -> PrefsManager.HomepageLayout.COMPACT
            }
            prefs.applyHomepagePreset(preset)
            bindInitialState()
        }

        binding.btnResetStartPage.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Reset Start Page?")
                .setMessage("Restores Compact preset, header, sections, search position, background, and removes profile & wallpaper.")
                .setPositiveButton("Reset") { _, _ ->
                    prefs.resetStartPage(this)
                    bindInitialState()
                    Toast.makeText(this, "Start Page reset to Compact defaults", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        binding.toggleHeaderMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.homeHeaderMode = when (checkedId) {
                R.id.btnHeaderProfile -> PrefsManager.HomeHeaderMode.PROFILE
                R.id.btnHeaderNone -> PrefsManager.HomeHeaderMode.NONE
                else -> PrefsManager.HomeHeaderMode.LOGO
            }
            markCustomPresetUi()
        }

        binding.switchShowHomeTitle.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            prefs.homeTitleVisible = isChecked
            markCustomPresetUi()
        }

        binding.etCustomHomeTitle.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isBindingState) return
                prefs.homeCustomTitle = s?.toString().orEmpty()
                markCustomPresetUi()
            }
        })

        binding.btnPickAvatar.setOnClickListener {
            pickAvatarLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }

        binding.etProfileName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isBindingState) return
                prefs.homeProfileName = s?.toString().orEmpty()
                updateAvatarPreview()
                markCustomPresetUi()
            }
        })

        binding.etProfileTagline.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isBindingState) return
                prefs.homeProfileTagline = s?.toString().orEmpty()
                markCustomPresetUi()
            }
        })

        binding.switchProfileGreeting.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            prefs.homeProfileGreetingEnabled = isChecked
            markCustomPresetUi()
        }

        binding.toggleProfilePosition.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.homeProfilePosition = if (checkedId == R.id.btnProfileCenter) {
                PrefsManager.ProfilePosition.CENTER
            } else {
                PrefsManager.ProfilePosition.LEFT
            }
            markCustomPresetUi()
        }

        binding.btnRemoveProfile.setOnClickListener {
            prefs.clearProfile(this)
            if (prefs.homeHeaderMode == PrefsManager.HomeHeaderMode.PROFILE) {
                prefs.homeHeaderMode = PrefsManager.HomeHeaderMode.LOGO
            }
            bindInitialState()
            Toast.makeText(this, "Profile removed", Toast.LENGTH_SHORT).show()
        }

        binding.toggleSearchPosition.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.homeSearchPosition = when (checkedId) {
                R.id.btnSearchCenter -> PrefsManager.HomeSearchPosition.CENTER
                R.id.btnSearchBottom -> PrefsManager.HomeSearchPosition.BOTTOM
                else -> PrefsManager.HomeSearchPosition.TOP
            }
            markCustomPresetUi()
        }

        binding.toggleFavColumns.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.homeFavoritesColumns = if (checkedId == R.id.btnFavCols5) 5 else 4
            markCustomPresetUi()
        }

        binding.switchFavLabels.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            prefs.homeFavoritesLabels = isChecked
            markCustomPresetUi()
        }

        binding.toggleFrequentCount.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.homeFrequentCount = when (checkedId) {
                R.id.btnFreq0 -> 0
                R.id.btnFreq8 -> 8
                else -> 4
            }
            markCustomPresetUi()
        }

        binding.toggleBackgroundMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.btnBgAmbient -> PrefsManager.HomeBackgroundMode.AMBIENT
                R.id.btnBgWallpaper -> PrefsManager.HomeBackgroundMode.WALLPAPER
                else -> PrefsManager.HomeBackgroundMode.SOLID
            }
            prefs.homeBackgroundMode = mode
            binding.layoutBgWallpaperOptions.visibility =
                if (mode == PrefsManager.HomeBackgroundMode.WALLPAPER) View.VISIBLE else View.GONE
            if (mode == PrefsManager.HomeBackgroundMode.WALLPAPER && prefs.homepageBgUri.isBlank()) {
                pickWallpaperLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
        }

        binding.btnPickWallpaper.setOnClickListener {
            pickWallpaperLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }

        binding.seekBgDim.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val dim = progress.coerceIn(0, 85)
                binding.tvBgDimLabel.text = "Background Dim: $dim%"
                if (!isBindingState && fromUser) prefs.wallpaperDimPercent = dim
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.seekBgBlur.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val blur = progress.coerceIn(0, 24)
                binding.tvBgBlurLabel.text = "Background Blur: $blur"
                if (!isBindingState && fromUser) prefs.wallpaperBlurRadius = blur
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.btnRemoveBgWallpaper.setOnClickListener {
            prefs.clearWallpaper(this)
            prefs.homeBackgroundMode = PrefsManager.HomeBackgroundMode.SOLID
            bindInitialState()
            Toast.makeText(this, "Wallpaper removed", Toast.LENGTH_SHORT).show()
        }
    }
}
