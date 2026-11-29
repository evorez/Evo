package com.evo.evorez

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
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
import com.evo.evorez.ui.EvoThemeTokens
import com.evo.evorez.ui.FontManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Collections

class StartPageSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStartPageSettingsBinding
    private lateinit var prefs: PrefsManager
    private var isBindingState = false
    private val sectionItems = mutableListOf<PrefsManager.HomeSectionId>()
    private lateinit var sectionAdapter: RecyclerView.Adapter<RecyclerView.ViewHolder>
    private lateinit var sectionTouchHelper: ItemTouchHelper
    private var cachedPreviewWallpaperKey: String? = null
    private var cachedPreviewWallpaperBitmap: Bitmap? = null
    private var cachedPreviewWallpaperLuminanceKey: String? = null
    private var cachedPreviewWallpaperLuminance: Float? = null
    private var lastPreviewHomeDark: Boolean? = null
    private var previewWallpaperGen: Int = 0

    private fun previewWallpaperCacheKey(): String {
        return "${prefs.homepageBgUri}|${prefs.homepageBgVersion}"
    }

    private fun computePreviewHomeIsDark(
        isNight: Boolean = isNightUi(),
        accentColor: Int = accentColorInt()
    ): Boolean {
        val bgMode = prefs.homeBackgroundMode
        val key = previewWallpaperCacheKey()
        val lum = if (bgMode == PrefsManager.HomeBackgroundMode.WALLPAPER &&
            cachedPreviewWallpaperLuminanceKey == key
        ) {
            cachedPreviewWallpaperLuminance
        } else {
            null
        }
        return com.evo.evorez.ui.StartPageContrastHelper.computeHomeIsDark(
            themeIsDark = isNight,
            isIncognito = false,
            bgMode = bgMode,
            accentColor = accentColor,
            bgPath = prefs.homepageBgUri,
            dimPercent = prefs.wallpaperDimPercent,
            cachedLuminance = lum,
            previousResult = lastPreviewHomeDark,
            ambientPresetId = prefs.homeAmbientPreset
        ).also { result ->
            lastPreviewHomeDark = result
        }
    }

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
                        bindInitialState()
                        Toast.makeText(this@StartPageSettingsActivity, result.message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        } else {
            bindInitialState()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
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

    override fun onResume() {
        super.onResume()
        applyVisualTheme()
        renderStartPagePreview()
        renderAmbientPresetSwatches()
        FontManager.applyToViewTree(window.decorView, this)
    }

    private fun renderAmbientPresetSwatches() {
        val container = binding.containerAmbientPresetGroups
        container.removeAllViews()
        val density = resources.displayMetrics.density
        val isNight = isNightUi()
        val accent = accentColorInt()
        val selectedId = prefs.homeAmbientPreset
        val secondaryColor = if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#55555E")
        val primaryColor = if (isNight) Color.WHITE else Color.BLACK
        val neutralStroke = if (isNight) Color.argb(46, 255, 255, 255) else Color.argb(36, 0, 0, 0)

        for ((group, items) in com.evo.evorez.ui.AmbientPresetRegistry.groupsWithPresets()) {
            val groupLabel = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (8 * density).toInt()
                    bottomMargin = (6 * density).toInt()
                }
                text = group.title
                textSize = 11.5f
                setTextColor(secondaryColor)
                FontManager.applyTextStyle(this, this@StartPageSettingsActivity, weight = 600)
            }
            container.addView(groupLabel)

            val row = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (4 * density).toInt()
                }
                orientation = LinearLayout.HORIZONTAL
            }

            items.forEachIndexed { idx, preset ->
                val isSelected = preset.id == selectedId
                val itemCol = LinearLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx > 0) marginStart = (8 * density).toInt()
                    }
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        prefs.homeAmbientPreset = preset.id
                        prefs.homeBackgroundMode = PrefsManager.HomeBackgroundMode.AMBIENT
                        renderAmbientPresetSwatches()
                        renderStartPagePreview()
                    }
                }

                val frame = FrameLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (52 * density).toInt()
                    )
                    clipToOutline = true
                    outlineProvider = object : android.view.ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: android.graphics.Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, 14f * density)
                        }
                    }
                }
                val swatchView = com.evo.evorez.ui.AmbientWallpaperView(this).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setAmbientStyle(preset.id, isNight, accent)
                }
                val ringOverlay = View(this).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 14f * density
                        setColor(Color.TRANSPARENT)
                        setStroke(
                            ((if (isSelected) 2.5f else 1f) * density).toInt().coerceAtLeast(1),
                            if (isSelected) accent else neutralStroke
                        )
                    }
                }
                frame.addView(swatchView)
                frame.addView(ringOverlay)

                val label = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (4 * density).toInt() }
                    text = preset.label
                    textSize = 11f
                    maxLines = 1
                    setTextColor(if (isSelected) accent else primaryColor)
                    FontManager.applyTextStyle(
                        this,
                        this@StartPageSettingsActivity,
                        weight = if (isSelected) 700 else 500
                    )
                }
                itemCol.addView(frame)
                itemCol.addView(label)
                row.addView(itemCol)
            }
            container.addView(row)
        }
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
        return EvoThemeTokens.accentColor(prefs.accentTheme, isNightUi())
    }

    private fun applyVisualTheme() {
        val isNight = isNightUi()
        val bg = if (isNight) Color.BLACK else Color.parseColor("#F2F2F7")
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) EvoThemeTokens.glassSurface(this, prefs, isNight) else null
        val density = resources.displayMetrics.density
        val primaryText = glassPalette?.primaryTextColor ?: if (isNight) Color.WHITE else Color.BLACK
        val secondaryText = glassPalette?.secondaryTextColor ?: if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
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
            card.background = if (glassPalette != null) {
                EvoThemeTokens.makeGlassDrawable(glassPalette, density, 22f)
            } else {
                EvoGlassHelper.makeGlassSurface(this, isNight, 22f)
            }
        }

        EvoGlassHelper.applyTextAndIconTheme(
            root = binding.startPageSettingsContentColumn,
            primaryText = primaryText,
            secondaryText = secondaryText,
            dividerColor = dividerColor,
            skipIds = setOf(R.id.startPageLivePreview)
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
        renderStartPagePreview()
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
                    FontManager.applyTextStyle(this, parent.context, weight = 400)
                }
                val tvLabel = TextView(parent.context).apply {
                    id = android.R.id.text1
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    textSize = 14f
                    FontManager.applyTextStyle(this, parent.context, weight = 400)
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
                val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) EvoThemeTokens.glassSurface(this@StartPageSettingsActivity, prefs, isNight) else null
                val primary = glassPalette?.primaryTextColor ?: if (isNight) Color.WHITE else Color.BLACK
                val secondary = glassPalette?.secondaryTextColor ?: if (isNight) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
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
                    renderStartPagePreview()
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
                    renderStartPagePreview()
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
        binding.switchShowSearchBar.isChecked = prefs.showStartPageSearchBar
        binding.switchShowDnsChip.isChecked = prefs.showStartPageDnsChip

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
        binding.layoutBgAmbientOptions.visibility =
            if (prefs.homeBackgroundMode == PrefsManager.HomeBackgroundMode.AMBIENT) View.VISIBLE else View.GONE
        binding.layoutBgWallpaperOptions.visibility =
            if (prefs.homeBackgroundMode == PrefsManager.HomeBackgroundMode.WALLPAPER) View.VISIBLE else View.GONE
        renderAmbientPresetSwatches()
        binding.seekBgDim.progress = prefs.wallpaperDimPercent
        binding.tvBgDimLabel.text = "Background Dim: ${prefs.wallpaperDimPercent}%"
        binding.seekBgBlur.progress = prefs.wallpaperBlurRadius
        binding.tvBgBlurLabel.text = "Background Blur: ${prefs.wallpaperBlurRadius}"
        binding.btnRemoveBgWallpaper.visibility =
            if (prefs.homepageBgUri.isNotBlank()) View.VISIBLE else View.GONE

        updateAvatarPreview()
        renderStartPagePreview()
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
            val builder = MaterialAlertDialogBuilder(this)
                .setTitle("Reset Start Page?")
                .setMessage("Restores Compact preset, header, sections, search position, background, and removes profile & wallpaper.")
                .setPositiveButton("Reset") { _, _ ->
                    prefs.resetStartPage(this)
                    bindInitialState()
                    Toast.makeText(this, "Start Page reset to Compact defaults", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(android.R.string.cancel, null)
            FontManager.showStyled(builder, this, "StartPageSettingsActivity.Reset")
        }

        binding.toggleHeaderMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.homeHeaderMode = when (checkedId) {
                R.id.btnHeaderProfile -> PrefsManager.HomeHeaderMode.PROFILE
                R.id.btnHeaderNone -> PrefsManager.HomeHeaderMode.NONE
                else -> PrefsManager.HomeHeaderMode.LOGO
            }
            markCustomPresetUi()
            renderStartPagePreview()
        }

        binding.switchShowHomeTitle.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            prefs.homeTitleVisible = isChecked
            markCustomPresetUi()
            renderStartPagePreview()
        }

        binding.etCustomHomeTitle.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isBindingState) return
                prefs.homeCustomTitle = s?.toString().orEmpty()
                markCustomPresetUi()
                renderStartPagePreview()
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
                renderStartPagePreview()
            }
        })

        binding.etProfileTagline.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isBindingState) return
                prefs.homeProfileTagline = s?.toString().orEmpty()
                markCustomPresetUi()
                renderStartPagePreview()
            }
        })

        binding.switchProfileGreeting.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            prefs.homeProfileGreetingEnabled = isChecked
            markCustomPresetUi()
            renderStartPagePreview()
        }

        binding.toggleProfilePosition.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.homeProfilePosition = if (checkedId == R.id.btnProfileCenter) {
                PrefsManager.ProfilePosition.CENTER
            } else {
                PrefsManager.ProfilePosition.LEFT
            }
            markCustomPresetUi()
            renderStartPagePreview()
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
            renderStartPagePreview()
        }

        binding.toggleFavColumns.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.homeFavoritesColumns = if (checkedId == R.id.btnFavCols5) 5 else 4
            markCustomPresetUi()
            renderStartPagePreview()
        }

        binding.switchFavLabels.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            prefs.homeFavoritesLabels = isChecked
            markCustomPresetUi()
            renderStartPagePreview()
        }

        binding.switchShowSearchBar.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            prefs.showStartPageSearchBar = isChecked
            renderStartPagePreview()
        }

        binding.switchShowDnsChip.setOnCheckedChangeListener { _, isChecked ->
            if (isBindingState) return@setOnCheckedChangeListener
            prefs.showStartPageDnsChip = isChecked
            renderStartPagePreview()
        }

        binding.toggleFrequentCount.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            prefs.homeFrequentCount = when (checkedId) {
                R.id.btnFreq0 -> 0
                R.id.btnFreq8 -> 8
                else -> 4
            }
            markCustomPresetUi()
            renderStartPagePreview()
        }

        binding.toggleBackgroundMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isBindingState || !isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.btnBgAmbient -> PrefsManager.HomeBackgroundMode.AMBIENT
                R.id.btnBgWallpaper -> PrefsManager.HomeBackgroundMode.WALLPAPER
                else -> PrefsManager.HomeBackgroundMode.SOLID
            }
            if (mode == PrefsManager.HomeBackgroundMode.WALLPAPER && prefs.homepageBgUri.isBlank()) {
                pickWallpaperLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
                return@addOnButtonCheckedListener
            }
            prefs.homeBackgroundMode = mode
            binding.layoutBgAmbientOptions.visibility =
                if (mode == PrefsManager.HomeBackgroundMode.AMBIENT) View.VISIBLE else View.GONE
            binding.layoutBgWallpaperOptions.visibility =
                if (mode == PrefsManager.HomeBackgroundMode.WALLPAPER) View.VISIBLE else View.GONE
            if (mode == PrefsManager.HomeBackgroundMode.AMBIENT) {
                renderAmbientPresetSwatches()
            }
            renderStartPagePreview()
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
                if (!isBindingState && fromUser) {
                    prefs.wallpaperDimPercent = dim
                    renderStartPagePreview()
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.seekBgBlur.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val blur = progress.coerceIn(0, 24)
                binding.tvBgBlurLabel.text = "Background Blur: $blur"
                if (!isBindingState && fromUser) {
                    prefs.wallpaperBlurRadius = blur
                    renderStartPagePreview()
                }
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

    private fun renderStartPagePreview() {
        val density = resources.displayMetrics.density
        val isNight = isNightUi()
        val accent = accentColorInt()
        val bgMode = prefs.homeBackgroundMode
        val previewDark = computePreviewHomeIsDark(isNight = isNight, accentColor = accent)
        val previewGlassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) {
            EvoThemeTokens.glassSurface(this, prefs, previewDark)
        } else {
            null
        }
        val primary = previewGlassPalette?.primaryTextColor ?: if (previewDark) Color.WHITE else Color.parseColor("#111114")
        val secondary = previewGlassPalette?.secondaryTextColor ?: if (previewDark) Color.parseColor("#E5E5EA") else Color.parseColor("#55555E")

        val baseBg = if (isNight) Color.BLACK else Color.parseColor("#F2F2F7")
        val borderColor = if (isNight) Color.argb(46, 255, 255, 255) else Color.argb(28, 0, 0, 0)
        binding.startPageLivePreview.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 22f * density
            setColor(baseBg)
            setStroke((1f * density).toInt().coerceAtLeast(1), borderColor)
        }
        EvoGlassHelper.applySoftShadow(binding.startPageLivePreview, 3f)

        // 1. Background (Solid / Ambient / Wallpaper)
        if (bgMode == PrefsManager.HomeBackgroundMode.AMBIENT) {
            binding.previewAmbientBg.setAmbientStyle(
                presetId = prefs.homeAmbientPreset,
                isDark = isNight,
                accentColor = accent
            )
            binding.previewAmbientBg.visibility = View.VISIBLE
        } else {
            binding.previewAmbientBg.visibility = View.GONE
        }

        val bgPath = prefs.homepageBgUri
        if (bgMode == PrefsManager.HomeBackgroundMode.WALLPAPER && bgPath.isNotBlank()) {
            val dimPercent = prefs.wallpaperDimPercent
            val blurRadius = prefs.wallpaperBlurRadius
            val key = previewWallpaperCacheKey()
            val applyPreviewWallpaper: (Bitmap?) -> Unit = { bmp ->
                if (bmp != null) {
                    binding.previewWallpaperBg.setImageBitmap(bmp)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        if (!prefs.liteModeEnabled && blurRadius > 0) {
                            val px = (blurRadius * density * 0.65f).coerceAtLeast(1f)
                            binding.previewWallpaperBg.setRenderEffect(
                                RenderEffect.createBlurEffect(px, px, Shader.TileMode.CLAMP)
                            )
                        } else {
                            binding.previewWallpaperBg.setRenderEffect(null)
                        }
                    }
                    binding.previewWallpaperBg.visibility = View.VISIBLE
                    if (dimPercent > 0) {
                        binding.previewBgScrim.setBackgroundColor(
                            Color.argb((dimPercent * 255 / 100).coerceIn(0, 225), 0, 0, 0)
                        )
                        binding.previewBgScrim.visibility = View.VISIBLE
                    } else {
                        binding.previewBgScrim.visibility = View.GONE
                    }
                } else {
                    binding.previewWallpaperBg.visibility = View.GONE
                    binding.previewBgScrim.visibility = View.GONE
                }
            }

            val cached = cachedPreviewWallpaperBitmap
            if (cachedPreviewWallpaperKey == key && cached != null && !cached.isRecycled) {
                applyPreviewWallpaper(cached)
            } else {
                val gen = ++previewWallpaperGen
                val priorPreviewDark = lastPreviewHomeDark
                lifecycleScope.launch(Dispatchers.IO) {
                    val bmp = prefs.loadWallpaperBitmap(this@StartPageSettingsActivity, 900)
                    val sampledLum = bmp?.let {
                        com.evo.evorez.ui.StartPageContrastHelper.sampleBitmapLuminance(it)
                    }
                    withContext(Dispatchers.Main) {
                        if (gen != previewWallpaperGen || isDestroyed) return@withContext
                        if (bmp != null) {
                            cachedPreviewWallpaperKey = key
                            cachedPreviewWallpaperBitmap = bmp
                            cachedPreviewWallpaperLuminanceKey = key
                            cachedPreviewWallpaperLuminance = sampledLum
                        } else {
                            cachedPreviewWallpaperKey = null
                            cachedPreviewWallpaperBitmap = null
                            cachedPreviewWallpaperLuminanceKey = null
                            cachedPreviewWallpaperLuminance = null
                        }
                        if (prefs.homeBackgroundMode == PrefsManager.HomeBackgroundMode.WALLPAPER &&
                            prefs.homepageBgUri == bgPath
                        ) {
                            applyPreviewWallpaper(bmp)
                            val updatedPreviewDark = computePreviewHomeIsDark()
                            if (priorPreviewDark != null && updatedPreviewDark != priorPreviewDark) {
                                renderStartPagePreview()
                            }
                        }
                    }
                }
            }
        } else {
            previewWallpaperGen++
            binding.previewWallpaperBg.setImageDrawable(null)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                binding.previewWallpaperBg.setRenderEffect(null)
            }
            binding.previewWallpaperBg.visibility = View.GONE
            binding.previewBgScrim.visibility = View.GONE
        }

        // 2. Header (Logo / Profile / None + Title + Greeting + Tagline)
        val headerMode = prefs.homeHeaderMode
        val isCenteredProfile = headerMode == PrefsManager.HomeHeaderMode.PROFILE &&
            prefs.homeProfilePosition == PrefsManager.ProfilePosition.CENTER
        binding.previewHeaderLogo.visibility =
            if (headerMode == PrefsManager.HomeHeaderMode.LOGO) View.VISIBLE else View.GONE
        EvoGlassHelper.applyBrandLogoSurface(
            binding.previewHeaderLogo,
            isDark = previewDark,
            cornerDp = 5f,
            padHdp = 3f,
            padVdp = 2f
        )

        if (headerMode == PrefsManager.HomeHeaderMode.PROFILE) {
            val avatarPath = prefs.homeProfileAvatarPath
            val avatarBmp = if (avatarPath.isNotBlank() && File(avatarPath).exists()) {
                try {
                    BitmapFactory.decodeFile(avatarPath)
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
            val previewAvatarDim = (19.2f * density).toInt().coerceAtLeast(19)
            val circular = makeCircularPreviewAvatar(
                avatarBmp,
                prefs.homeProfileName.ifBlank { "E" },
                accent,
                previewAvatarDim
            )
            (binding.previewHeaderAvatar.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                if (lp.width != previewAvatarDim || lp.height != previewAvatarDim) {
                    lp.width = previewAvatarDim
                    lp.height = previewAvatarDim
                    binding.previewHeaderAvatar.layoutParams = lp
                }
            }
            binding.previewHeaderAvatar.setImageBitmap(circular)
            binding.previewHeaderAvatar.visibility = View.VISIBLE
        } else {
            binding.previewHeaderAvatar.visibility = View.GONE
        }

        val customTitle = prefs.homeCustomTitle.trim()
        val greeting = if (prefs.homeProfileGreetingEnabled) {
            val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            when {
                hr < 12 -> "Good morning"
                hr < 17 -> "Good afternoon"
                else -> "Good evening"
            }
        } else {
            ""
        }
        val profileName = prefs.homeProfileName.trim()
        val tagline = prefs.homeProfileTagline.trim()
        val titleText = when {
            headerMode == PrefsManager.HomeHeaderMode.PROFILE -> when {
                greeting.isNotBlank() && profileName.isNotBlank() -> "$greeting, $profileName"
                profileName.isNotBlank() -> profileName
                greeting.isNotBlank() -> greeting
                customTitle.isNotBlank() -> customTitle
                else -> "Start Page"
            }
            customTitle.isNotBlank() -> customTitle
            else -> "Start Page"
        }
        val showTitle = prefs.homeTitleVisible ||
            (headerMode == PrefsManager.HomeHeaderMode.PROFILE && (profileName.isNotBlank() || greeting.isNotBlank()))
        binding.previewHeaderTitle.visibility = if (showTitle) View.VISIBLE else View.GONE
        binding.previewHeaderTitle.text = titleText
        binding.previewHeaderTitle.setTextColor(primary)

        if (headerMode == PrefsManager.HomeHeaderMode.PROFILE && tagline.isNotBlank()) {
            binding.previewHeaderSubtitle.visibility = View.VISIBLE
            binding.previewHeaderSubtitle.text = tagline
            binding.previewHeaderSubtitle.setTextColor(secondary)
        } else {
            binding.previewHeaderSubtitle.visibility = View.GONE
        }

        binding.previewHeaderTextCol.gravity = if (isCenteredProfile) Gravity.CENTER_HORIZONTAL else Gravity.START
        binding.previewHeaderTitle.gravity = if (isCenteredProfile) Gravity.CENTER_HORIZONTAL else Gravity.START
        binding.previewHeaderSubtitle.gravity = if (isCenteredProfile) Gravity.CENTER_HORIZONTAL else Gravity.START
        binding.previewHeaderRow.gravity = if (isCenteredProfile) Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL else Gravity.CENTER_VERTICAL

        binding.previewLiveBadge.setTextColor(accent)
        binding.previewLiveBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 99f * density
            setColor(Color.argb(32, Color.red(accent), Color.green(accent), Color.blue(accent)))
        }
        val showHeaderRow = headerMode != PrefsManager.HomeHeaderMode.NONE || showTitle
        binding.previewHeaderRow.visibility = if (showHeaderRow) View.VISIBLE else View.GONE

        // 3. Search pill & chips
        binding.previewSearchPill.background = if (previewGlassPalette != null) {
            EvoThemeTokens.makeGlassDrawable(previewGlassPalette, density, 14f)
        } else {
            EvoGlassHelper.makeStartPageGlassSurface(
                context = this, isDark = previewDark, cornerDp = 14f, accentColor = accent
            )
        }
        binding.previewSearchIcon.imageTintList = ColorStateList.valueOf(secondary)
        binding.previewSearchHint.setTextColor(secondary)

        val ytVisible = prefs.showYoutubeSearchChip &&
            prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.YOUTUBE_CHIP)
        val dnsVisible = prefs.showStartPageDnsChip
        binding.previewYoutubeChip.visibility = if (ytVisible) View.VISIBLE else View.GONE
        binding.previewDnsChip.visibility = if (dnsVisible) View.VISIBLE else View.GONE
        binding.previewYoutubeChip.setTextColor(secondary)
        binding.previewYoutubeChip.background = if (previewGlassPalette != null) {
            EvoThemeTokens.makeGlassDrawable(previewGlassPalette, density, 10f)
        } else {
            EvoGlassHelper.makeGlassSurface(
                context = this, isDark = previewDark, cornerDp = 10f, accentColor = secondary, borderAlpha = 34
            )
        }
        val dnsActive = prefs.activeSecureDnsEndpoint() != null
        binding.previewDnsChip.text = "DNS: ${prefs.activeSecureDnsShortName()}"
        binding.previewDnsChip.setTextColor(if (dnsActive) accent else secondary)
        binding.previewDnsChip.background = if (previewGlassPalette != null) {
            EvoThemeTokens.makeGlassDrawable(previewGlassPalette, density, 10f).apply {
                if (dnsActive) {
                    setStroke((1.2f * density).toInt().coerceAtLeast(1), accent)
                }
            }
        } else {
            EvoGlassHelper.makeGlassSurface(
                context = this,
                isDark = previewDark,
                cornerDp = 10f,
                accentColor = if (dnsActive) accent else secondary,
                borderAlpha = if (dnsActive) 150 else 34
            )
        }
        (binding.previewDnsChip.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.marginStart = if (ytVisible) (6 * density).toInt() else 0
            binding.previewDnsChip.layoutParams = lp
        }
        binding.previewChipsRow.visibility = if (ytVisible || dnsVisible) View.VISIBLE else View.GONE

        // 4. Favorites mini grid (4 or 5 columns + labels)
        val favContainer = binding.previewFavoritesSection
        favContainer.removeAllViews()
        val favEnabled = prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.FAVORITES)
        favContainer.visibility = if (favEnabled) View.VISIBLE else View.GONE
        if (favEnabled) {
            val cols = prefs.homeFavoritesColumns.coerceIn(4, 5)
            val showLabels = prefs.homeFavoritesLabels
            val sampleTitles = listOf("Search", "Wiki", "News", "Code", "Mail")
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            for (c in 0 until cols) {
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (c > 0) marginStart = (5 * density).toInt()
                    }
                }
                val iconBox = TextView(this).apply {
                    val sz = (24 * density).toInt()
                    layoutParams = LinearLayout.LayoutParams(sz, sz)
                    gravity = Gravity.CENTER
                    text = sampleTitles[c].take(1)
                    textSize = 9.5f
                    FontManager.applyTextStyle(this, this@StartPageSettingsActivity, weight = 700)
                    setTextColor(accent)
                    background = if (previewGlassPalette != null) {
                        EvoThemeTokens.makeGlassDrawable(previewGlassPalette, density, 8f)
                    } else {
                        EvoGlassHelper.makeGlassSurface(
                            context = this@StartPageSettingsActivity,
                            isDark = previewDark,
                            cornerDp = 8f,
                            accentColor = accent
                        )
                    }
                }
                tile.addView(iconBox)
                if (showLabels) {
                    tile.addView(TextView(this).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = (2 * density).toInt() }
                        text = sampleTitles[c]
                        textSize = 7.5f
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setTextColor(secondary)
                    })
                }
                row.addView(tile)
            }
            favContainer.addView(row)
        }

        // 5. Privacy Report + Quick Buttons + Frequently Visited
        val privacyEnabled = prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.PRIVACY_REPORT)
        binding.previewPrivacySection.visibility = if (privacyEnabled) View.VISIBLE else View.GONE
        binding.previewPrivacySection.background = if (previewGlassPalette != null) {
            EvoThemeTokens.makeGlassDrawable(previewGlassPalette, density, 10f)
        } else {
            EvoGlassHelper.makeGlassSurface(
                context = this, isDark = previewDark, cornerDp = 10f, accentColor = EvoGlassHelper.EMERALD_SECURITY
            )
        }
        binding.previewPrivacyIcon.imageTintList = ColorStateList.valueOf(EvoGlassHelper.EMERALD_SECURITY)
        binding.previewPrivacyText.setTextColor(primary)

        val quickEnabled = prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.QUICK_BUTTONS)
        binding.previewQuickSection.visibility = if (quickEnabled) View.VISIBLE else View.GONE
        listOf(binding.previewQuickBookmarks, binding.previewQuickHistory, binding.previewQuickDownloads).forEach { btn ->
            btn.setTextColor(accent)
            btn.background = if (previewGlassPalette != null) {
                EvoThemeTokens.makeGlassDrawable(previewGlassPalette, density, 10f)
            } else {
                EvoGlassHelper.makeGlassSurface(
                    context = this, isDark = previewDark, cornerDp = 10f, accentColor = accent
                )
            }
        }

        val freqContainer = binding.previewFrequentSection
        freqContainer.removeAllViews()
        val freqCount = prefs.homeFrequentCount
        val freqEnabled = prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.FREQUENTLY_VISITED) && freqCount > 0
        freqContainer.visibility = if (freqEnabled) View.VISIBLE else View.GONE
        if (freqEnabled) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val showChipCount = if (freqCount >= 8) 4 else 3
            for (i in 0 until showChipCount) {
                row.addView(TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (i > 0) marginStart = (4 * density).toInt()
                    }
                    gravity = Gravity.CENTER
                    setPadding(0, (3 * density).toInt(), 0, (3 * density).toInt())
                    text = if (freqCount >= 8 && i == showChipCount - 1) "+5 sites" else "Site ${i + 1}"
                    textSize = 7.5f
                    maxLines = 1
                    setTextColor(secondary)
                    background = if (previewGlassPalette != null) {
                        EvoThemeTokens.makeGlassDrawable(previewGlassPalette, density, 8f)
                    } else {
                        EvoGlassHelper.makeGlassSurface(
                            context = this@StartPageSettingsActivity,
                            isDark = previewDark,
                            cornerDp = 8f,
                            accentColor = secondary,
                            borderAlpha = 30
                        )
                    }
                })
            }
            freqContainer.addView(row)
        }

        // 6. Ordering & Search position (TOP / CENTER / BOTTOM)
        val searchEnabled = prefs.showStartPageSearchBar &&
            prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.SEARCH)
        binding.previewSearchPill.visibility = if (searchEnabled) View.VISIBLE else View.GONE

        val sectionMap = mapOf(
            PrefsManager.HomeSectionId.SEARCH to binding.previewSearchPill,
            PrefsManager.HomeSectionId.YOUTUBE_CHIP to binding.previewChipsRow,
            PrefsManager.HomeSectionId.FAVORITES to binding.previewFavoritesSection,
            PrefsManager.HomeSectionId.PRIVACY_REPORT to binding.previewPrivacySection,
            PrefsManager.HomeSectionId.QUICK_BUTTONS to binding.previewQuickSection,
            PrefsManager.HomeSectionId.FREQUENTLY_VISITED to binding.previewFrequentSection
        )
        val order = prefs.homeSectionOrder
        val nonSearchViews = order
            .filter { it != PrefsManager.HomeSectionId.SEARCH && it != PrefsManager.HomeSectionId.YOUTUBE_CHIP }
            .mapNotNull { sectionMap[it] }

        val desired = mutableListOf<View>(binding.previewHeaderRow)
        if (!searchEnabled) {
            binding.previewTopSpacer.visibility = View.GONE
            binding.previewMiddleSpacer.visibility = View.GONE
            binding.previewBottomSpacer.visibility = View.GONE
            var addedChips = false
            order.forEach { id ->
                if (id == PrefsManager.HomeSectionId.SEARCH) return@forEach
                sectionMap[id]?.let { v ->
                    desired.add(v)
                    if (v === binding.previewChipsRow) addedChips = true
                }
            }
            if (!addedChips) desired.add(1, binding.previewChipsRow)
        } else when (prefs.homeSearchPosition) {
            PrefsManager.HomeSearchPosition.TOP -> {
                binding.previewTopSpacer.visibility = View.GONE
                binding.previewMiddleSpacer.visibility = View.GONE
                binding.previewBottomSpacer.visibility = View.GONE
                var addedChips = false
                order.forEach { id ->
                    sectionMap[id]?.let { v ->
                        desired.add(v)
                        if (v === binding.previewChipsRow) addedChips = true
                    }
                }
                if (!addedChips) {
                    val idx = desired.indexOf(binding.previewSearchPill)
                    if (idx >= 0) desired.add(idx + 1, binding.previewChipsRow) else desired.add(binding.previewChipsRow)
                }
            }
            PrefsManager.HomeSearchPosition.CENTER -> {
                binding.previewTopSpacer.visibility = View.VISIBLE
                binding.previewMiddleSpacer.visibility = View.VISIBLE
                binding.previewBottomSpacer.visibility = View.GONE
                desired.add(binding.previewTopSpacer)
                desired.add(binding.previewSearchPill)
                desired.add(binding.previewChipsRow)
                desired.add(binding.previewMiddleSpacer)
                desired.addAll(nonSearchViews)
            }
            PrefsManager.HomeSearchPosition.BOTTOM -> {
                binding.previewTopSpacer.visibility = View.VISIBLE
                binding.previewMiddleSpacer.visibility = View.GONE
                binding.previewBottomSpacer.visibility = View.GONE
                desired.addAll(nonSearchViews)
                desired.add(binding.previewTopSpacer)
                desired.add(binding.previewSearchPill)
                desired.add(binding.previewChipsRow)
            }
        }
        desired.add(binding.previewBottomSpacer)
        val uniqueDesired = desired.distinct()
        val current = (0 until binding.previewContentColumn.childCount).map {
            binding.previewContentColumn.getChildAt(it)
        }
        if (current != uniqueDesired) {
            binding.previewContentColumn.removeAllViews()
            uniqueDesired.forEach { binding.previewContentColumn.addView(it) }
        }
        FontManager.applyToViewTree(binding.startPageLivePreview, this)
    }

    private fun makeCircularPreviewAvatar(source: Bitmap?, name: String, accent: Int, sizePx: Int): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = sizePx / 2f
        if (source != null && !source.isRecycled) {
            canvas.drawCircle(r, r, r, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            val srcSize = minOf(source.width, source.height)
            val srcLeft = (source.width - srcSize) / 2
            val srcTop = (source.height - srcSize) / 2
            canvas.drawBitmap(
                source,
                Rect(srcLeft, srcTop, srcLeft + srcSize, srcTop + srcSize),
                Rect(0, 0, sizePx, sizePx),
                paint
            )
            paint.xfermode = null
        } else {
            paint.color = accent
            canvas.drawCircle(r, r, r, paint)
            val letter = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "E"
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (ColorUtils.calculateLuminance(accent) > 0.6) Color.BLACK else Color.WHITE
                textSize = sizePx * 0.44f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }
            canvas.drawText(letter, r, r - (tp.descent() + tp.ascent()) / 2f, tp)
        }
        return out
    }

    override fun onDestroy() {
        previewWallpaperGen++
        binding.previewWallpaperBg.setImageDrawable(null)
        cachedPreviewWallpaperKey = null
        cachedPreviewWallpaperBitmap?.let { if (!it.isRecycled) it.recycle() }
        cachedPreviewWallpaperBitmap = null
        cachedPreviewWallpaperLuminanceKey = null
        cachedPreviewWallpaperLuminance = null
        lastPreviewHomeDark = null
        super.onDestroy()
    }
}
