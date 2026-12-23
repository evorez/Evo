package com.evo.evorez

import android.os.Bundle
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.evo.evorez.databinding.ActivityFloatingBarSettingsBinding
import kotlin.math.roundToInt

/**
 * Settings > Appearance > Floating Address Bar.
 * Every control writes a PrefsManager fb* key and refreshes the live preview, which runs the
 * same LiquidGlassView backdrop sampling as the real bar.
 */
class FloatingBarSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFloatingBarSettingsBinding
    private lateinit var prefs: PrefsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFloatingBarSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = PrefsManager(this)

        binding.btnBack.setOnClickListener { finish() }
        wireControls()
        loadFromPrefs()
    }

    override fun onResume() {
        super.onResume()
        loadFromPrefs()
    }

    private fun refreshPreview() {
        binding.pvCapsule.configureFromPrefs()
        binding.pvTabs.configureFromPrefs()
        binding.pvMenu.configureFromPrefs()
    }

    private fun bindSeek(
        seek: SeekBar,
        label: TextView,
        format: String,
        toProgress: () -> Int,
        fromProgress: (Int) -> Unit
    ) {
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                fromProgress(progress)
                label.text = String.format(format, progress)
                refreshPreview()
            }

            override fun onStartTrackingTouch(sb: SeekBar) {}

            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        val initial = toProgress()
        seek.progress = initial
        label.text = String.format(format, initial)
    }

    private fun wireControls() {
        bindSeek(binding.seekTransparency, binding.valTransparency, "%d%%",
            toProgress = { prefs.fbGlassTransparency },
            fromProgress = { prefs.fbGlassTransparency = it })

        bindSeek(binding.seekBlur, binding.valBlur, "%d dp",
            toProgress = { prefs.fbBlurRadiusDp.roundToInt() },
            fromProgress = { prefs.fbBlurRadiusDp = it.toFloat() })

        bindSeek(binding.seekShadow, binding.valShadow, "%d%%",
            toProgress = { prefs.fbShadowIntensity },
            fromProgress = { prefs.fbShadowIntensity = it })

        bindSeek(binding.seekBorder, binding.valBorder, "%d%%",
            toProgress = { prefs.fbBorderHighlight },
            fromProgress = { prefs.fbBorderHighlight = it })

        bindSeek(binding.seekPillHeight, binding.valPillHeight, "%d dp",
            toProgress = { prefs.fbPillHeightDp - 40 },
            fromProgress = { prefs.fbPillHeightDp = it + 40 })

        bindSeek(binding.seekPillWidth, binding.valPillWidth, "%d%%",
            toProgress = { prefs.fbPillWidthPercent - 70 },
            fromProgress = { prefs.fbPillWidthPercent = it + 70 })

        bindSeek(binding.seekBottomSpacing, binding.valBottomSpacing, "%d dp",
            toProgress = { prefs.fbBottomSpacingDp },
            fromProgress = { prefs.fbBottomSpacingDp = it })

        bindSeek(binding.seekAnimSpeed, binding.valAnimSpeed, "%.2fx",
            toProgress = { ((prefs.fbAnimSpeed - 0.5f) * 100f).roundToInt() },
            fromProgress = { prefs.fbAnimSpeed = 0.5f + it / 100f })

        binding.swAutoCollapse.setOnCheckedChangeListener { _, c -> prefs.fbAutoCollapse = c }
        binding.swHaptics.setOnCheckedChangeListener { _, c -> prefs.fbHaptics = c }
        binding.swShowTabs.setOnCheckedChangeListener { _, c -> prefs.fbShowTabCounter = c }
        binding.swShowMenu.setOnCheckedChangeListener { _, c -> prefs.fbShowMenu = c }
        binding.swShowShield.setOnCheckedChangeListener { _, c -> prefs.fbShowShield = c }
        binding.swShowReload.setOnCheckedChangeListener { _, c -> prefs.fbShowReload = c }
        binding.swDebugOverlay.setOnCheckedChangeListener { _, c -> prefs.fbDebugOverlay = c }

        binding.radioAdaptive.setOnClickListener { prefs.fbMode = 0; refreshPreview() }
        binding.radioLight.setOnClickListener { prefs.fbMode = 1; refreshPreview() }
        binding.radioDark.setOnClickListener { prefs.fbMode = 2; refreshPreview() }
        binding.radioAmoled.setOnClickListener { prefs.fbMode = 3; refreshPreview() }

        binding.radioQualityHigh.setOnClickListener { prefs.fbQuality = 0; refreshPreview() }
        binding.radioQualityBalanced.setOnClickListener { prefs.fbQuality = 1; refreshPreview() }
        binding.radioQualityOff.setOnClickListener { prefs.fbQuality = 2; refreshPreview() }

        binding.tintAuto.setOnClickListener { prefs.fbTintColor = 0; markTint(); refreshPreview() }
        binding.tintWhite.setOnClickListener { prefs.fbTintColor = 0xFFFFFF; markTint(); refreshPreview() }
        binding.tintBlack.setOnClickListener { prefs.fbTintColor = 0x101014; markTint(); refreshPreview() }
        binding.tintMint.setOnClickListener { prefs.fbTintColor = 0x3DDC97; markTint(); refreshPreview() }
        binding.tintBlue.setOnClickListener { prefs.fbTintColor = 0x0A84FF; markTint(); refreshPreview() }
        binding.tintPurple.setOnClickListener { prefs.fbTintColor = 0xBF5AF2; markTint(); refreshPreview() }

        binding.btnReset.setOnClickListener {
            prefs.resetFloatingBarDefaults()
            loadFromPrefs()
            refreshPreview()
        }
    }

    private fun markTint() {
        val views = listOf(
            binding.tintAuto, binding.tintWhite, binding.tintBlack,
            binding.tintMint, binding.tintBlue, binding.tintPurple
        )
        views.forEach { v ->
            v.alpha = 0.45f
            v.elevation = 0f
        }
        val selected = when (prefs.fbTintColor) {
            0 -> binding.tintAuto
            0xFFFFFF -> binding.tintWhite
            0x101014 -> binding.tintBlack
            0x3DDC97 -> binding.tintMint
            0x0A84FF -> binding.tintBlue
            else -> binding.tintPurple
        }
        selected.alpha = 1f
        selected.elevation = 6f
        selected.animate().setDuration(120L).start()
    }

    private fun loadFromPrefs() {
        binding.swAutoCollapse.isChecked = prefs.fbAutoCollapse
        binding.swHaptics.isChecked = prefs.fbHaptics
        binding.swShowTabs.isChecked = prefs.fbShowTabCounter
        binding.swShowMenu.isChecked = prefs.fbShowMenu
        binding.swShowShield.isChecked = prefs.fbShowShield
        binding.swShowReload.isChecked = prefs.fbShowReload
        binding.swDebugOverlay.isChecked = prefs.fbDebugOverlay

        when (prefs.fbMode) {
            0 -> binding.radioAdaptive.isChecked = true
            1 -> binding.radioLight.isChecked = true
            2 -> binding.radioDark.isChecked = true
            else -> binding.radioAmoled.isChecked = true
        }
        when (prefs.fbQuality) {
            0 -> binding.radioQualityHigh.isChecked = true
            1 -> binding.radioQualityBalanced.isChecked = true
            else -> binding.radioQualityOff.isChecked = true
        }

        binding.seekTransparency.progress = prefs.fbGlassTransparency
        binding.valTransparency.text = String.format("%d%%", prefs.fbGlassTransparency)
        binding.seekBlur.progress = prefs.fbBlurRadiusDp.roundToInt()
        binding.valBlur.text = String.format("%d dp", prefs.fbBlurRadiusDp.roundToInt())
        binding.seekShadow.progress = prefs.fbShadowIntensity
        binding.valShadow.text = String.format("%d%%", prefs.fbShadowIntensity)
        binding.seekBorder.progress = prefs.fbBorderHighlight
        binding.valBorder.text = String.format("%d%%", prefs.fbBorderHighlight)
        binding.seekPillHeight.progress = prefs.fbPillHeightDp - 40
        binding.valPillHeight.text = String.format("%d dp", prefs.fbPillHeightDp)
        binding.seekPillWidth.progress = prefs.fbPillWidthPercent - 70
        binding.valPillWidth.text = String.format("%d%%", prefs.fbPillWidthPercent)
        binding.seekBottomSpacing.progress = prefs.fbBottomSpacingDp
        binding.valBottomSpacing.text = String.format("%d dp", prefs.fbBottomSpacingDp)
        binding.seekAnimSpeed.progress = ((prefs.fbAnimSpeed - 0.5f) * 100f).roundToInt()
        binding.valAnimSpeed.text = String.format("%.2fx", prefs.fbAnimSpeed)

        markTint()
        refreshPreview()
    }
}
