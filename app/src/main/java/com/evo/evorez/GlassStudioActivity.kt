package com.evo.evorez

import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.evo.evorez.databinding.ActivityGlassStudioBinding
import com.evo.evorez.glass.GlassEngine
import com.evo.evorez.ui.EvoToast
import com.evo.evorez.ui.SettingsDesign
import com.evo.evorez.ui.SettingsLivePreviewRenderer
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * UI-X1 — Liquid Glass Studio.
 *
 * Live, interactive material editor. Every control writes straight into
 * [GlassEngine]; the preview card and the REAL browser toolbar are driven
 * by the same engine paths (EvoGlassHelper / FrostedBackdropView / bar
 * geometry), so changes apply without restarting the browser or
 * recreating the active WebView.
 */
class GlassStudioActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGlassStudioBinding
    private lateinit var engine: GlassEngine
    private lateinit var prefs: PrefsManager
    private val sections: LinearLayout get() = binding.studioSections

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGlassStudioBinding.inflate(layoutInflater)
        setContentView(binding.root)
        engine = GlassEngine(this)
        prefs = PrefsManager(this)

        binding.btnStudioResetAll.setOnClickListener {
            engine.resetAll()
            rebuild()
            toast("All glass settings reset")
        }

        rebuild()
    }

    override fun onResume() {
        super.onResume()
        renderPreview()
    }

    // ------------------------------------------------------------------ build

    private fun rebuild() {
        sections.removeAllViews()

        header("Material")
        slider("transparency", "Background transparency", 0, 100) { engine.transparencyPct = it }
        toggle("blur_on", "Backdrop blur") { engine.blurEnabled = it }
        slider("blur_int", "Blur intensity", 0, 100) { engine.blurIntensity = it }
        slider("blur_q", "Blur quality (Low / Med / High)", 0, 2) { engine.blurQuality = it }
        toggle("refr_on", "Refraction") { engine.refractionEnabled = it }
        slider("refr_int", "Refraction intensity", 0, 100) { engine.refractionIntensity = it }
        slider("tint_i", "Glass tint intensity", 0, 100) { engine.tintIntensity = it }
        tintSwatches()
        toggle("tint_adapt", "Adaptive website tint") { engine.adaptiveTint = it }
        slider("bright", "Material brightness", 0, 100) { engine.brightness = it }
        slider("sat", "Material saturation", 0, 100) { engine.saturation = it }

        header("Geometry")
        slider("corner", "Corner radius (0 = auto, dp)", 0, 60) { engine.cornerRadiusDp = it.toFloat() }
        slider("pill_h", "Pill height (0 = auto, dp)", 0, 140) { engine.pillHeightDp = it.toFloat() }
        slider("h_marg", "Horizontal margin (0 = auto, dp)", 0, 40) { engine.hMarginDp = it.toFloat() }
        slider("icon_sz", "Icon size (0 = auto, dp)", 0, 40) { engine.iconSizeDp = it.toFloat() }
        slider("spacing", "Internal spacing (dp)", 0, 32) { engine.spacingDp = it.toFloat() }
        slider("compact", "Compactness", 0, 100) { engine.compactness = it }

        header("Lighting")
        toggle("sh_on", "Shadow") { engine.shadowEnabled = it }
        slider("sh_op", "Shadow opacity", 0, 100) { engine.shadowOpacity = it }
        slider("sh_rad", "Shadow radius (dp)", 0, 40) { engine.shadowRadiusDp = it.toFloat() }
        slider("edge", "Edge highlight intensity", 0, 100) { engine.edgeIntensity = it }
        slider("brd_w", "Border thickness (dp)", 0, 6) { engine.borderWidthDp = it.toFloat() }
        slider("brd_op", "Border opacity", 0, 100) { engine.borderOpacity = it }
        slider("spec", "Specular highlight", 0, 100) { engine.specularIntensity = it }

        header("Interaction")
        slider("anim", "Animation intensity", 0, 100) { engine.animIntensity = it }
        slider("spring_k", "Spring stiffness", 100, 800) { engine.springStiffness = it }
        slider("spring_c", "Spring damping", 5, 60) { engine.springDamping = it }
        slider("gest", "Gesture sensitivity", 0, 100) { engine.gestureSensitivity = it }
        toggle("hap", "Haptic feedback") { engine.haptics = it }
        toggle("autohide", "Auto-hide toolbar") { engine.autoHideToolbar = it }
        toggle("collops", "Collapse on scroll") { engine.collapseOnScroll = it }
        toggle("exprev", "Expand on reverse scroll") { engine.expandOnReverseScroll = it }

        header("Presets")
        presetRow()
        customRow()

        renderPreview()
    }

    private fun header(title: String) {
        val tv = TextView(this)
        tv.text = title
        tv.textSize = 13f
        tv.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
        tv.setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface, Color.DKGRAY))
        tv.gravity = Gravity.CENTER_VERTICAL
        tv.setPadding(0, dp(18), 0, dp(6))
        sections.addView(tv)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    // ---------------------------------------------------------------- controls

    private fun slider(key: String, label: String, min: Int, max: Int, onChange: (Int) -> Unit) {
        val def = GlassEngine.DEFAULTS[key] ?: min
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(4))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val name = TextView(this).apply {
            text = label
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val value = TextView(this).apply {
            textSize = 13f
            tag = "val_$key"
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY))
        }
        val reset = TextView(this).apply {
            text = "↺"
            textSize = 15f
            setPadding(dp(10), 0, 0, 0)
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY))
            setOnClickListener {
                engineResetKey(key, def)
                rebuild()
            }
        }
        top.addView(name); top.addView(value); top.addView(reset)
        val seek = SeekBar(this).apply {
            this.max = max - min
            progress = (readKey(key) - min).coerceIn(0, max - min)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val v = p + min
                    writeKey(key, v)
                    onChange(v)
                    value.text = formatValue(key, v)
                    renderPreview()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        wrap.addView(top); wrap.addView(seek)
        value.text = formatValue(key, readKey(key))
        sections.addView(wrap)
    }

    private fun toggle(key: String, label: String, onChange: (Boolean) -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        val name = TextView(this).apply {
            text = label
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val sw = MaterialSwitch(this).apply {
            isChecked = readKey(key) != 0
            setOnCheckedChangeListener { _, checked ->
                writeKey(key, if (checked) 1 else 0)
                onChange(checked)
                renderPreview()
            }
        }
        val reset = TextView(this).apply {
            text = "↺"
            textSize = 15f
            setPadding(dp(12), 0, 0, 0)
            setOnClickListener {
                engineResetKey(key, GlassEngine.DEFAULTS[key] ?: 0)
                rebuild()
            }
        }
        row.addView(name); row.addView(sw); row.addView(reset)
        sections.addView(row)
    }

    private fun tintSwatches() {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(4))
        }
        val label = TextView(this).apply {
            text = "Tint color"
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(label)
        val colors = intArrayOf(
            0xFF0A84FF.toInt(), 0xFF30D158.toInt(), 0xFFFF375F.toInt(),
            0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFF9F0A.toInt()
        )
        colors.forEach { c ->
            val dot = View(this).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(c)
                    setStroke(dp(2), if (c == 0xFFFFFFFF.toInt()) Color.GRAY else Color.TRANSPARENT)
                }
                val lp = LinearLayout.LayoutParams(dp(26), dp(26))
                lp.marginStart = dp(6)
                layoutParams = lp
                setOnClickListener {
                    engine.tintColor = c
                    renderPreview()
                }
            }
            row.addView(dot)
        }
        sections.addView(row)
    }

    private fun presetRow() {
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        GlassEngine.PRESETS.keys.chunked(3).forEach { chunk ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEach { name ->
                val btn = MaterialButton(this).apply {
                    text = name
                    textSize = 12f
                    isAllCaps = false
                    val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    lp.marginEnd = dp(6)
                    layoutParams = lp
                    setOnClickListener {
                        engine.applyPreset(GlassEngine.PRESETS.getValue(name))
                        rebuild()
                        toast("Preset: $name")
                    }
                }
                line.addView(btn)
            }
            grid.addView(line)
        }
        sections.addView(grid)
    }

    private fun customRow() {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val save = MaterialButton(this).apply {
            text = "Save current"
            textSize = 12f
            isAllCaps = false
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.marginEnd = dp(6)
            layoutParams = lp
            setOnClickListener {
                engine.saveCustom()
                toast("Custom preset saved")
            }
        }
        val load = MaterialButton(this).apply {
            text = "Apply custom"
            textSize = 12f
            isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (engine.loadCustom()) {
                    rebuild()
                    toast("Custom preset applied")
                } else {
                    toast("No custom preset saved yet")
                }
            }
        }
        line.addView(save); line.addView(load)
        sections.addView(line)
    }

    // ------------------------------------------------------------------ engine

    private fun readKey(key: String): Int = when (key) {
        "transparency" -> engine.transparencyPct
        "blur_on" -> if (engine.blurEnabled) 1 else 0
        "blur_int" -> engine.blurIntensity
        "blur_q" -> engine.blurQuality
        "refr_on" -> if (engine.refractionEnabled) 1 else 0
        "refr_int" -> engine.refractionIntensity
        "tint_i" -> engine.tintIntensity
        "tint_adapt" -> if (engine.adaptiveTint) 1 else 0
        "bright" -> engine.brightness
        "sat" -> engine.saturation
        "corner" -> engine.cornerRadiusDp.toInt()
        "pill_h" -> engine.pillHeightDp.toInt()
        "h_marg" -> engine.hMarginDp.toInt()
        "icon_sz" -> engine.iconSizeDp.toInt()
        "spacing" -> engine.spacingDp.toInt()
        "compact" -> engine.compactness
        "sh_on" -> if (engine.shadowEnabled) 1 else 0
        "sh_op" -> engine.shadowOpacity
        "sh_rad" -> engine.shadowRadiusDp.toInt()
        "edge" -> engine.edgeIntensity
        "brd_w" -> engine.borderWidthDp.toInt()
        "brd_op" -> engine.borderOpacity
        "spec" -> engine.specularIntensity
        "anim" -> engine.animIntensity
        "spring_k" -> engine.springStiffness
        "spring_c" -> engine.springDamping
        "gest" -> engine.gestureSensitivity
        "hap" -> if (engine.haptics) 1 else 0
        "autohide" -> if (engine.autoHideToolbar) 1 else 0
        "collops" -> if (engine.collapseOnScroll) 1 else 0
        "exprev" -> if (engine.expandOnReverseScroll) 1 else 0
        else -> GlassEngine.DEFAULTS[key] ?: 0
    }

    private fun writeKey(key: String, v: Int) {
        when (key) {
            "transparency" -> engine.transparencyPct = v
            "blur_on" -> engine.blurEnabled = v != 0
            "blur_int" -> engine.blurIntensity = v
            "blur_q" -> engine.blurQuality = v
            "refr_on" -> engine.refractionEnabled = v != 0
            "refr_int" -> engine.refractionIntensity = v
            "tint_i" -> engine.tintIntensity = v
            "tint_adapt" -> engine.adaptiveTint = v != 0
            "bright" -> engine.brightness = v
            "sat" -> engine.saturation = v
            "corner" -> engine.cornerRadiusDp = v.toFloat()
            "pill_h" -> engine.pillHeightDp = v.toFloat()
            "h_marg" -> engine.hMarginDp = v.toFloat()
            "icon_sz" -> engine.iconSizeDp = v.toFloat()
            "spacing" -> engine.spacingDp = v.toFloat()
            "compact" -> engine.compactness = v
            "sh_on" -> engine.shadowEnabled = v != 0
            "sh_op" -> engine.shadowOpacity = v
            "sh_rad" -> engine.shadowRadiusDp = v.toFloat()
            "edge" -> engine.edgeIntensity = v
            "brd_w" -> engine.borderWidthDp = v.toFloat()
            "brd_op" -> engine.borderOpacity = v
            "spec" -> engine.specularIntensity = v
            "anim" -> engine.animIntensity = v
            "spring_k" -> engine.springStiffness = v
            "spring_c" -> engine.springDamping = v
            "gest" -> engine.gestureSensitivity = v
            "hap" -> engine.haptics = v != 0
            "autohide" -> engine.autoHideToolbar = v != 0
            "collops" -> engine.collapseOnScroll = v != 0
            "exprev" -> engine.expandOnReverseScroll = v != 0
        }
    }

    private fun engineResetKey(key: String, def: Int) = when (key) {
        "blur_on" -> engine.blurEnabled = def != 0
        "refr_on" -> engine.refractionEnabled = def != 0
        "tint_adapt" -> engine.adaptiveTint = def != 0
        "sh_on" -> engine.shadowEnabled = def != 0
        "hap" -> engine.haptics = def != 0
        "autohide" -> engine.autoHideToolbar = def != 0
        "collops" -> engine.collapseOnScroll = def != 0
        "exprev" -> engine.expandOnReverseScroll = def != 0
        else -> {
            engine.resetKey(key, def)
            // Float-valued keys go through their property for correct scaling.
            when (key) {
                "corner" -> engine.cornerRadiusDp = def / 10f
                "pill_h" -> engine.pillHeightDp = def / 10f
                "h_marg" -> engine.hMarginDp = def / 10f
                "icon_sz" -> engine.iconSizeDp = def / 10f
                "spacing" -> engine.spacingDp = def / 10f
                "sh_rad" -> engine.shadowRadiusDp = def / 10f
                "brd_w" -> engine.borderWidthDp = def / 10f
                else -> {}
            }
        }
    }

    private fun formatValue(key: String, v: Int): String = when (key) {
        "blur_q" -> when (v) { 0 -> "Low"; 1 -> "Med"; else -> "High" }
        "corner", "pill_h", "h_marg", "icon_sz", "spacing", "sh_rad", "brd_w" ->
            if (v == 0) "Auto" else "${v}dp"
        "transparency", "blur_int", "refr_int", "tint_i", "bright", "sat",
        "compact", "sh_op", "edge", "brd_op", "spec", "anim", "gest" -> "$v%"
        else -> "$v"
    }

    // ----------------------------------------------------------------- preview

    private fun renderPreview() {
        if (::binding.isInitialized.not()) return
        runCatching {
            SettingsLivePreviewRenderer.render(
                context = this,
                prefs = prefs,
                preview = binding.studioPreview,
                theme = SettingsDesign.resolveTheme(this, prefs),
                animated = false,
                showExtraWidgets = true,
                badgeOverride = null
            )
        }
    }

    private fun toast(msg: String) {
        EvoToast.show(this, msg, android.widget.Toast.LENGTH_SHORT)
    }
}
