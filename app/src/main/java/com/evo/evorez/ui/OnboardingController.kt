package com.evo.evorez.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.evo.evorez.DefaultBrowserHelper
import com.evo.evorez.PrefsManager
import com.evo.evorez.R
import com.evo.evorez.databinding.ActivityOnboardingBinding
import com.evo.evorez.databinding.PageOnboardingColorBinding
import com.evo.evorez.databinding.PageOnboardingDefaultBrowserBinding
import com.evo.evorez.databinding.PageOnboardingNameBinding
import com.evo.evorez.databinding.PageOnboardingWelcomeBinding

class OnboardingController(
    private val activity: AppCompatActivity,
    private val prefs: PrefsManager,
    initialPage: Int = 0,
    initialDraftName: String? = null,
    private val onRequestDefaultBrowser: () -> Unit,
    private val onComplete: () -> Unit
) {

    enum class OnboardingPalette(
        val accentTheme: PrefsManager.AccentTheme,
        val gradientColors: IntArray,
        val isDarkBackground: Boolean,
        val primaryText: Int,
        val secondaryText: Int,
        val ctaBg: Int,
        val ctaFg: Int,
        val cardBg: Int,
        val cardSelectedBg: Int,
        val cardBorder: Int,
        val cardSelectedBorder: Int,
        val dotInactive: Int,
        val dotActive: Int,
        val inputBg: Int
    ) {
        PURPLE(
            accentTheme = PrefsManager.AccentTheme.BLACK_PURPLE,
            gradientColors = intArrayOf(
                Color.parseColor("#2D124D"),
                Color.parseColor("#1B0B30"),
                Color.parseColor("#0D0618")
            ),
            isDarkBackground = true,
            primaryText = Color.WHITE,
            secondaryText = Color.parseColor("#D9C9F2"),
            ctaBg = Color.parseColor("#9B45E4"),
            ctaFg = Color.WHITE,
            cardBg = Color.argb(34, 255, 255, 255),
            cardSelectedBg = Color.argb(68, 155, 69, 228),
            cardBorder = Color.argb(46, 255, 255, 255),
            cardSelectedBorder = Color.parseColor("#D9C9F2"),
            dotInactive = Color.argb(85, 217, 201, 242),
            dotActive = Color.WHITE,
            inputBg = Color.argb(38, 255, 255, 255)
        ),
        OCEAN_BLUE(
            accentTheme = PrefsManager.AccentTheme.BLACK_BLUE,
            gradientColors = intArrayOf(
                Color.parseColor("#08294A"),
                Color.parseColor("#061930"),
                Color.parseColor("#040D1A")
            ),
            isDarkBackground = true,
            primaryText = Color.WHITE,
            secondaryText = Color.parseColor("#C5DDF7"),
            ctaBg = Color.parseColor("#0066CC"),
            ctaFg = Color.WHITE,
            cardBg = Color.argb(34, 255, 255, 255),
            cardSelectedBg = Color.argb(68, 0, 102, 204),
            cardBorder = Color.argb(46, 255, 255, 255),
            cardSelectedBorder = Color.parseColor("#C5DDF7"),
            dotInactive = Color.argb(85, 197, 221, 247),
            dotActive = Color.WHITE,
            inputBg = Color.argb(38, 255, 255, 255)
        ),
        WHITE(
            accentTheme = PrefsManager.AccentTheme.BLACK_WHITE,
            gradientColors = intArrayOf(
                Color.parseColor("#FFFFFF"),
                Color.parseColor("#F2F4F8"),
                Color.parseColor("#E6E9F0")
            ),
            isDarkBackground = false,
            primaryText = Color.parseColor("#111114"),
            secondaryText = Color.parseColor("#48484E"),
            ctaBg = Color.parseColor("#1C1C1E"),
            ctaFg = Color.WHITE,
            cardBg = Color.argb(214, 255, 255, 255),
            cardSelectedBg = Color.WHITE,
            cardBorder = Color.argb(32, 0, 0, 0),
            cardSelectedBorder = Color.parseColor("#1C1C1E"),
            dotInactive = Color.argb(64, 17, 17, 20),
            dotActive = Color.parseColor("#1C1C1E"),
            inputBg = Color.WHITE
        );

        companion object {
            fun fromAccentTheme(theme: PrefsManager.AccentTheme): OnboardingPalette = when (theme) {
                PrefsManager.AccentTheme.BLACK_PURPLE -> PURPLE
                PrefsManager.AccentTheme.BLACK_WHITE -> WHITE
                else -> OCEAN_BLUE
            }
        }
    }

    val binding: ActivityOnboardingBinding = ActivityOnboardingBinding.inflate(activity.layoutInflater)
    private var selectedPalette: OnboardingPalette = OnboardingPalette.fromAccentTheme(prefs.accentTheme)
    private var draftName: String = initialDraftName ?: prefs.homeProfileName
    private var showDefaultFallbackHint = false

    private var welcomeBinding: PageOnboardingWelcomeBinding? = null
    private var colorBinding: PageOnboardingColorBinding? = null
    private var nameBinding: PageOnboardingNameBinding? = null
    private var defaultBrowserBinding: PageOnboardingDefaultBrowserBinding? = null

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            val current = binding.onboardingPager.currentItem
            if (current > 0) {
                binding.onboardingPager.setCurrentItem(current - 1, true)
            } else {
                activity.finish()
            }
        }
    }

    init {
        activity.setContentView(binding.root)
        applyInsets()
        setupPager(initialPage.coerceIn(0, PAGE_COUNT - 1))
        binding.btnOnboardingSkip.setOnClickListener {
            hideKeyboard()
            finishOnboarding()
        }
        activity.onBackPressedDispatcher.addCallback(activity, backCallback)
        applyPalette()
    }

    fun currentPage(): Int = binding.onboardingPager.currentItem

    fun currentDraftName(): String = nameBinding?.etOnboardingName?.text?.toString() ?: draftName

    fun refreshDefaultBrowserState(revealFallbackIfNotDefault: Boolean = false) {
        if (revealFallbackIfNotDefault && !DefaultBrowserHelper.isDefaultBrowser(activity)) {
            showDefaultFallbackHint = true
        }
        defaultBrowserBinding?.let { bindDefaultBrowserPage(it) }
    }

    fun finishOnboarding() {
        prefs.onboardingDone = true
        prefs.defaultBrowserPromptShown = true
        onComplete()
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.onboardingRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.onboardingRoot.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right,
                bottom = bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(binding.onboardingRoot)
    }

    private var lastSelectedPage: Int = initialPage.coerceIn(0, PAGE_COUNT - 1)

    private fun setupPager(initialPage: Int) {
        binding.onboardingPager.adapter = OnboardingPagerAdapter()
        binding.onboardingPager.offscreenPageLimit = 1
        binding.onboardingPager.setCurrentItem(initialPage, false)
        lastSelectedPage = initialPage
        updatePageDots(initialPage)

        binding.onboardingPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                if (lastSelectedPage == PAGE_NAME && position > PAGE_NAME) {
                    prefs.homeProfileName = draftName.trim()
                }
                lastSelectedPage = position
                updatePageDots(position)
                if (position != PAGE_NAME) {
                    hideKeyboard()
                }
                if (position == PAGE_DEFAULT_BROWSER) {
                    defaultBrowserBinding?.let { bindDefaultBrowserPage(it) }
                }
                binding.onboardingDotsRow.announceForAccessibility(
                    "Step ${position + 1} of $PAGE_COUNT"
                )
            }
        })
    }

    private fun updatePageDots(activeIndex: Int) {
        val density = activity.resources.displayMetrics.density
        val dots = listOf(binding.dotStep0, binding.dotStep1, binding.dotStep2, binding.dotStep3)
        dots.forEachIndexed { idx, dot ->
            val isActive = idx == activeIndex
            val lp = dot.layoutParams
            lp.width = ((if (isActive) 20f else 6f) * density).toInt()
            lp.height = (6f * density).toInt()
            dot.layoutParams = lp
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 3f * density
                setColor(if (isActive) selectedPalette.dotActive else selectedPalette.dotInactive)
            }
        }
        binding.onboardingDotsRow.contentDescription = "Step ${activeIndex + 1} of $PAGE_COUNT"
    }

    private fun applyPalette() {
        val p = selectedPalette
        binding.onboardingRoot.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            p.gradientColors
        )
        WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !p.isDarkBackground
            isAppearanceLightNavigationBars = !p.isDarkBackground
        }

        EvoGlassHelper.applyBrandLogoSurface(
            binding.ivOnboardingTopBrand,
            isDark = p.isDarkBackground
        )
        binding.btnOnboardingSkip.setTextColor(p.secondaryText)
        binding.btnOnboardingSkip.rippleColor = ColorStateList.valueOf(
            Color.argb(40, Color.red(p.primaryText), Color.green(p.primaryText), Color.blue(p.primaryText))
        )

        updatePageDots(binding.onboardingPager.currentItem)
        welcomeBinding?.let { bindWelcomePage(it) }
        colorBinding?.let { bindColorPage(it) }
        nameBinding?.let { bindNamePage(it) }
        defaultBrowserBinding?.let { bindDefaultBrowserPage(it) }

        FontManager.applyToViewTree(binding.onboardingRoot, activity, "Onboarding")
        welcomeBinding?.let {
            it.tvWelcomeTitle.text = ProjectEvoGreeting.resolveWelcomeTitle(it.tvWelcomeTitle.paint)
        }
    }

    private fun styleRoundedMark(imageView: ImageView, cornerDp: Float) {
        val density = activity.resources.displayMetrics.density
        imageView.clipToOutline = true
        imageView.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, cornerDp * density)
            }
        }
    }

    private fun bindWelcomePage(vb: PageOnboardingWelcomeBinding) {
        val p = selectedPalette
        styleRoundedMark(vb.ivWelcomeMark, 18f)
        vb.tvWelcomeTitle.setTextColor(p.primaryText)
        vb.tvWelcomeSubtitle.setTextColor(p.secondaryText)
        vb.btnWelcomeNext.backgroundTintList = ColorStateList.valueOf(p.ctaBg)
        vb.btnWelcomeNext.setTextColor(p.ctaFg)
        vb.tvWelcomeTitle.text = ProjectEvoGreeting.resolveWelcomeTitle(vb.tvWelcomeTitle.paint)
    }

    private fun bindColorPage(vb: PageOnboardingColorBinding) {
        val p = selectedPalette
        val density = activity.resources.displayMetrics.density
        vb.tvColorTitle.setTextColor(p.primaryText)
        vb.tvColorSubtitle.setTextColor(p.secondaryText)
        vb.btnColorNext.backgroundTintList = ColorStateList.valueOf(p.ctaBg)
        vb.btnColorNext.setTextColor(p.ctaFg)

        fun styleSwatch(view: View, colors: IntArray, strokeColor: Int) {
            view.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                colors
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke((1.5f * density).toInt().coerceAtLeast(1), strokeColor)
            }
        }
        styleSwatch(
            vb.swatchPurple,
            intArrayOf(Color.parseColor("#2D124D"), Color.parseColor("#9B45E4")),
            Color.argb(120, 217, 201, 242)
        )
        styleSwatch(
            vb.swatchOceanBlue,
            intArrayOf(Color.parseColor("#08294A"), Color.parseColor("#0066CC")),
            Color.argb(120, 197, 221, 247)
        )
        styleSwatch(
            vb.swatchWhite,
            intArrayOf(Color.WHITE, Color.parseColor("#E6E9F0")),
            Color.argb(70, 17, 17, 20)
        )

        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) EvoThemeTokens.glassSurface(activity, prefs, p.isDarkBackground) else null
        fun styleChoiceCard(
            card: View,
            titleView: android.widget.TextView,
            descView: android.widget.TextView,
            badgeView: android.widget.TextView,
            palette: OnboardingPalette,
            label: String
        ) {
            val isSelected = selectedPalette == palette
            card.isSelected = isSelected
            card.contentDescription = if (isSelected) "$label, selected" else label
            card.background = if (glassPalette != null) {
                EvoThemeTokens.makeGlassDrawable(glassPalette, density, 18f).apply {
                    if (isSelected) {
                        setStroke((2f * density).toInt().coerceAtLeast(1), p.cardSelectedBorder)
                    }
                }
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 18f * density
                    setColor(if (isSelected) p.cardSelectedBg else p.cardBg)
                    setStroke(
                        ((if (isSelected) 2f else 1f) * density).toInt().coerceAtLeast(1),
                        if (isSelected) p.cardSelectedBorder else p.cardBorder
                    )
                }
            }
            titleView.setTextColor(glassPalette?.primaryTextColor ?: p.primaryText)
            descView.setTextColor(glassPalette?.secondaryTextColor ?: p.secondaryText)
            badgeView.visibility = if (isSelected) View.VISIBLE else View.GONE
            if (isSelected) {
                badgeView.setTextColor(p.ctaFg)
                badgeView.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 12f * density
                    setColor(p.ctaBg)
                }
            }
        }

        styleChoiceCard(
            vb.cardColorPurple,
            vb.tvColorPurpleName,
            vb.tvColorPurpleDesc,
            vb.badgePurpleSelected,
            OnboardingPalette.PURPLE,
            activity.getString(R.string.onboarding_color_purple)
        )
        styleChoiceCard(
            vb.cardColorOceanBlue,
            vb.tvColorOceanBlueName,
            vb.tvColorOceanBlueDesc,
            vb.badgeOceanBlueSelected,
            OnboardingPalette.OCEAN_BLUE,
            activity.getString(R.string.onboarding_color_ocean_blue)
        )
        styleChoiceCard(
            vb.cardColorWhite,
            vb.tvColorWhiteName,
            vb.tvColorWhiteDesc,
            vb.badgeWhiteSelected,
            OnboardingPalette.WHITE,
            activity.getString(R.string.onboarding_color_white)
        )
    }

    private fun bindNamePage(vb: PageOnboardingNameBinding) {
        val p = selectedPalette
        val density = activity.resources.displayMetrics.density
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) EvoThemeTokens.glassSurface(activity, prefs, p.isDarkBackground) else null
        vb.tvNameTitle.setTextColor(p.primaryText)
        vb.tvNameSubtitle.setTextColor(p.secondaryText)
        vb.etOnboardingName.setTextColor(glassPalette?.primaryTextColor ?: p.primaryText)
        vb.etOnboardingName.setHintTextColor(
            glassPalette?.secondaryTextColor
                ?: Color.argb(150, Color.red(p.secondaryText), Color.green(p.secondaryText), Color.blue(p.secondaryText))
        )
        vb.etOnboardingName.background = if (glassPalette != null) {
            EvoThemeTokens.makeGlassDrawable(glassPalette, density, 16f)
        } else {
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16f * density
                setColor(p.inputBg)
                setStroke((1f * density).toInt().coerceAtLeast(1), p.cardBorder)
            }
        }
        vb.btnNameNext.backgroundTintList = ColorStateList.valueOf(p.ctaBg)
        vb.btnNameNext.setTextColor(p.ctaFg)
        vb.btnNameSkipStep.setTextColor(p.secondaryText)
    }

    private fun bindDefaultBrowserPage(vb: PageOnboardingDefaultBrowserBinding) {
        val p = selectedPalette
        val density = activity.resources.displayMetrics.density
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) EvoThemeTokens.glassSurface(activity, prefs, p.isDarkBackground) else null
        val isDefault = DefaultBrowserHelper.isDefaultBrowser(activity)

        styleRoundedMark(vb.ivDefaultBrowserMark, 10f)
        vb.tvDefaultBrowserTitle.setTextColor(p.primaryText)
        vb.tvDefaultBrowserSubtitle.setTextColor(p.secondaryText)
        vb.tvDefaultBrowserCardNote.setTextColor(glassPalette?.primaryTextColor ?: p.primaryText)
        vb.cardDefaultBrowserNote.background = if (glassPalette != null) {
            EvoThemeTokens.makeGlassDrawable(glassPalette, density, 18f)
        } else {
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f * density
                setColor(p.cardBg)
                setStroke((1f * density).toInt().coerceAtLeast(1), p.cardBorder)
            }
        }

        vb.btnDefaultBrowserPrimary.backgroundTintList = ColorStateList.valueOf(p.ctaBg)
        vb.btnDefaultBrowserPrimary.setTextColor(p.ctaFg)
        vb.btnDefaultBrowserNotNow.setTextColor(p.secondaryText)

        if (isDefault) {
            vb.tvDefaultBrowserTitle.setText(R.string.onboarding_default_done_title)
            vb.btnDefaultBrowserPrimary.setText(R.string.onboarding_default_done_cta)
            vb.btnDefaultBrowserNotNow.visibility = View.GONE
            vb.tvDefaultBrowserFallbackHint.visibility = View.GONE
            vb.btnOpenDefaultSettings.visibility = View.GONE
        } else {
            vb.tvDefaultBrowserTitle.setText(R.string.onboarding_default_title)
            vb.btnDefaultBrowserPrimary.setText(R.string.onboarding_default_cta)
            vb.btnDefaultBrowserNotNow.visibility = View.VISIBLE
            val showFallback = showDefaultFallbackHint
            vb.tvDefaultBrowserFallbackHint.visibility = if (showFallback) View.VISIBLE else View.GONE
            vb.btnOpenDefaultSettings.visibility = if (showFallback) View.VISIBLE else View.GONE
            vb.tvDefaultBrowserFallbackHint.setTextColor(p.secondaryText)
            vb.btnOpenDefaultSettings.setTextColor(p.primaryText)
            vb.btnOpenDefaultSettings.strokeColor = ColorStateList.valueOf(p.cardBorder)
        }
    }

    private fun selectPalette(palette: OnboardingPalette) {
        selectedPalette = palette
        prefs.accentTheme = palette.accentTheme
        applyPalette()
    }

    private fun commitNameAndAdvance() {
        val trimmed = nameBinding?.etOnboardingName?.text?.toString()?.trim() ?: draftName.trim()
        draftName = trimmed
        prefs.homeProfileName = trimmed
        hideKeyboard()
        binding.onboardingPager.setCurrentItem(PAGE_DEFAULT_BROWSER, true)
    }

    private fun hideKeyboard() {
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        val token = activity.currentFocus?.windowToken ?: binding.root.windowToken ?: return
        imm.hideSoftInputFromWindow(token, 0)
    }

    private inner class OnboardingPagerAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        override fun getItemCount(): Int = PAGE_COUNT

        override fun getItemViewType(position: Int): Int = position

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                PAGE_WELCOME -> {
                    val vb = PageOnboardingWelcomeBinding.inflate(inflater, parent, false)
                    welcomeBinding = vb
                    vb.btnWelcomeNext.setOnClickListener {
                        binding.onboardingPager.setCurrentItem(PAGE_COLOR, true)
                    }
                    SimpleHolder(vb.root)
                }
                PAGE_COLOR -> {
                    val vb = PageOnboardingColorBinding.inflate(inflater, parent, false)
                    colorBinding = vb
                    vb.cardColorPurple.setOnClickListener {
                        selectPalette(OnboardingPalette.PURPLE)
                        it.announceForAccessibility("Purple selected")
                    }
                    vb.cardColorOceanBlue.setOnClickListener {
                        selectPalette(OnboardingPalette.OCEAN_BLUE)
                        it.announceForAccessibility("Ocean Blue selected")
                    }
                    vb.cardColorWhite.setOnClickListener {
                        selectPalette(OnboardingPalette.WHITE)
                        it.announceForAccessibility("White selected")
                    }
                    vb.btnColorNext.setOnClickListener {
                        binding.onboardingPager.setCurrentItem(PAGE_NAME, true)
                    }
                    SimpleHolder(vb.root)
                }
                PAGE_NAME -> {
                    val vb = PageOnboardingNameBinding.inflate(inflater, parent, false)
                    nameBinding = vb
                    if (draftName.isNotEmpty()) {
                        vb.etOnboardingName.setText(draftName)
                        vb.etOnboardingName.setSelection(draftName.length)
                    }
                    vb.etOnboardingName.addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                            draftName = s?.toString().orEmpty()
                        }
                        override fun afterTextChanged(s: Editable?) = Unit
                    })
                    vb.etOnboardingName.setOnEditorActionListener { _, actionId, _ ->
                        if (actionId == EditorInfo.IME_ACTION_DONE) {
                            commitNameAndAdvance()
                            true
                        } else {
                            false
                        }
                    }
                    vb.btnNameNext.setOnClickListener {
                        commitNameAndAdvance()
                    }
                    vb.btnNameSkipStep.setOnClickListener {
                        draftName = ""
                        vb.etOnboardingName.setText("")
                        prefs.homeProfileName = ""
                        hideKeyboard()
                        binding.onboardingPager.setCurrentItem(PAGE_DEFAULT_BROWSER, true)
                    }
                    SimpleHolder(vb.root)
                }
                else -> {
                    val vb = PageOnboardingDefaultBrowserBinding.inflate(inflater, parent, false)
                    defaultBrowserBinding = vb
                    vb.btnDefaultBrowserPrimary.setOnClickListener {
                        if (DefaultBrowserHelper.isDefaultBrowser(activity)) {
                            finishOnboarding()
                        } else {
                            prefs.defaultBrowserPromptShown = true
                            onRequestDefaultBrowser()
                        }
                    }
                    vb.btnOpenDefaultSettings.setOnClickListener {
                        DefaultBrowserHelper.openDefaultAppsSettings(activity)
                    }
                    vb.btnDefaultBrowserNotNow.setOnClickListener {
                        finishOnboarding()
                    }
                    SimpleHolder(vb.root)
                }
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (position) {
                PAGE_WELCOME -> welcomeBinding?.let { bindWelcomePage(it) }
                PAGE_COLOR -> colorBinding?.let { bindColorPage(it) }
                PAGE_NAME -> nameBinding?.let { bindNamePage(it) }
                PAGE_DEFAULT_BROWSER -> defaultBrowserBinding?.let { bindDefaultBrowserPage(it) }
            }
            FontManager.applyToViewTree(holder.itemView, activity, "OnboardingPage$position")
            if (position == PAGE_WELCOME) {
                welcomeBinding?.let {
                    it.tvWelcomeTitle.text = ProjectEvoGreeting.resolveWelcomeTitle(it.tvWelcomeTitle.paint)
                }
            }
        }
    }

    private class SimpleHolder(view: View) : RecyclerView.ViewHolder(view)

    companion object {
        const val PAGE_COUNT = 4
        private const val PAGE_WELCOME = 0
        private const val PAGE_COLOR = 1
        private const val PAGE_NAME = 2
        private const val PAGE_DEFAULT_BROWSER = 3
    }
}
