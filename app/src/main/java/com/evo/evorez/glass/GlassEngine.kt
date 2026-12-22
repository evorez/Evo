package com.evo.evorez.glass

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Build
import android.os.PowerManager
import com.evo.evorez.PrefsManager

/**
 * GlassEngine — UI-X1 central material system.
 *
 * One persisted, independently configurable set of layers:
 * backdrop blur, refraction, tint, material opacity, edge/border, shadow,
 * geometry and interaction physics. Every rendering helper (EvoGlassHelper,
 * FrostedBackdropView, BrowserActivity geometry) reads from here, so a
 * slider change drives the REAL browser toolbar through the same code
 * paths the settings preview uses — not a preview-only simulation.
 *
 * Persistence: SharedPreferences "glass_studio_v1" (local, no restart needed).
 */
class GlassEngine(context: Context) {

    private val appContext = context.applicationContext
    private val sp: SharedPreferences =
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Legacy bridge: fill alpha still flows through PrefsManager.evoBlurTransparency (0-300). */
    private val legacyPrefs: PrefsManager by lazy { PrefsManager(appContext) }

    private fun i(key: String, def: Int): Int = sp.getInt(key, def)
    private fun put(key: String, v: Int) { sp.edit().putInt(key, v).apply() }
    private fun b(key: String, def: Boolean): Boolean = sp.getBoolean(key, def)
    private fun putB(key: String, v: Boolean) { sp.edit().putBoolean(key, v).apply() }

    // ---------------------------------------------------------------- material
    /** Address bar background transparency 0-100 (100 = fully clear). */
    var transparencyPct: Int
        get() = i(K_TRANSPARENCY, D_TRANSPARENCY)
        set(v) {
            put(K_TRANSPARENCY, v.coerceIn(0, 100))
            // Bridge: legacy frost alpha (0 opaque .. 300 clear) keeps every
            // existing fill path obeying this one slider.
            legacyPrefs.evoBlurTransparency = (v.coerceIn(0, 100)) * 3
        }

    var blurEnabled: Boolean
        get() = b(K_BLUR_ON, true)
        set(v) = putB(K_BLUR_ON, v)

    var blurIntensity: Int
        get() = i(K_BLUR_INT, D_BLUR_INT)
        set(v) = put(K_BLUR_INT, v.coerceIn(0, 100))

    /** 0 = LOW, 1 = MEDIUM, 2 = HIGH (sample radius floor 8 / 16 / 25 dp). */
    var blurQuality: Int
        get() = i(K_BLUR_Q, D_BLUR_Q)
        set(v) = put(K_BLUR_Q, v.coerceIn(0, 2))

    var refractionEnabled: Boolean
        get() = b(K_REFR_ON, true)
        set(v) = putB(K_REFR_ON, v)

    var refractionIntensity: Int
        get() = i(K_REFR_INT, D_REFR_INT)
        set(v) = put(K_REFR_INT, v.coerceIn(0, 100))

    var tintColor: Int
        get() = i(K_TINT_C, D_TINT_C)
        set(v) = put(K_TINT_C, v)

    var tintIntensity: Int
        get() = i(K_TINT_I, D_TINT_I)
        set(v) = put(K_TINT_I, v.coerceIn(0, 100))

    var adaptiveTint: Boolean
        get() = b(K_TINT_ADAPT, true)
        set(v) = putB(K_TINT_ADAPT, v)

    /** 0-100, 50 = neutral. */
    var brightness: Int
        get() = i(K_BRIGHT, 50)
        set(v) = put(K_BRIGHT, v.coerceIn(0, 100))

    /** 0-100, 100 = current (full) saturation. */
    var saturation: Int
        get() = i(K_SAT, 100)
        set(v) = put(K_SAT, v.coerceIn(0, 100))

    // --------------------------------------------------------------- geometry
    /** Corner radius dp; 0 = per-surface default. */
    var cornerRadiusDp: Float
        get() = i(K_CORNER, 0) / 10f
        set(v) = put(K_CORNER, (v * 10f).toInt().coerceIn(0, 600))

    /** Pill height dp; 0 = follow Address bar size slider. */
    var pillHeightDp: Float
        get() = i(K_PILL_H, 0) / 10f
        set(v) = put(K_PILL_H, (v * 10f).toInt().coerceIn(0, 1400))

    /** Horizontal floating margin dp; 0 = default 14. */
    var hMarginDp: Float
        get() = i(K_H_MARG, 0) / 10f
        set(v) = put(K_H_MARG, (v * 10f).toInt().coerceIn(0, 400))

    /** Icon size dp; 0 = follow element size slider. */
    var iconSizeDp: Float
        get() = i(K_ICON, 0) / 10f
        set(v) = put(K_ICON, (v * 10f).toInt().coerceIn(0, 400))

    var spacingDp: Float
        get() = i(K_SPACING, 0) / 10f
        set(v) = put(K_SPACING, (v * 10f).toInt().coerceIn(0, 320))

    var compactness: Int
        get() = i(K_COMPACT, 50)
        set(v) = put(K_COMPACT, v.coerceIn(0, 100))

    // --------------------------------------------------------------- lighting
    var shadowEnabled: Boolean
        get() = b(K_SH_ON, true)
        set(v) = putB(K_SH_ON, v)

    var shadowOpacity: Int
        get() = i(K_SH_OP, D_SH_OP)
        set(v) = put(K_SH_OP, v.coerceIn(0, 100))

    /** Shadow radius dp (maps to elevation factor). */
    var shadowRadiusDp: Float
        get() = i(K_SH_RAD, D_SH_RAD) / 10f
        set(v) = put(K_SH_RAD, (v * 10f).toInt().coerceIn(0, 400))

    var edgeIntensity: Int
        get() = i(K_EDGE, D_EDGE)
        set(v) = put(K_EDGE, v.coerceIn(0, 100))

    /** Border thickness dp; 0 = per-surface default. */
    var borderWidthDp: Float
        get() = i(K_BRD_W, 0) / 10f
        set(v) = put(K_BRD_W, (v * 10f).toInt().coerceIn(0, 60))

    /** Border opacity 0-100; 0 = per-surface default. */
    var borderOpacity: Int
        get() = i(K_BRD_OP, 0)
        set(v) = put(K_BRD_OP, v.coerceIn(0, 100))

    var specularIntensity: Int
        get() = i(K_SPEC, D_SPEC)
        set(v) = put(K_SPEC, v.coerceIn(0, 100))

    // ------------------------------------------------------------- interaction
    var animIntensity: Int
        get() = i(K_ANIM, 60)
        set(v) = put(K_ANIM, v.coerceIn(0, 100))

    var springStiffness: Int
        get() = i(K_SPRING_K, 300)
        set(v) = put(K_SPRING_K, v.coerceIn(100, 800))

    var springDamping: Int
        get() = i(K_SPRING_C, 26)
        set(v) = put(K_SPRING_C, v.coerceIn(5, 60))

    var gestureSensitivity: Int
        get() = i(K_GEST, 50)
        set(v) = put(K_GEST, v.coerceIn(0, 100))

    var haptics: Boolean
        get() = b(K_HAP, true)
        set(v) = putB(K_HAP, v)

    var autoHideToolbar: Boolean
        get() = b(K_AUTOHIDE, false)
        set(v) = putB(K_AUTOHIDE, v)

    var collapseOnScroll: Boolean
        get() = b(K_COLLOPS, false)
        set(v) = putB(K_COLLOPS, v)

    var expandOnReverseScroll: Boolean
        get() = b(K_EXPREV, false)
        set(v) = putB(K_EXPREV, v)

    // ------------------------------------------------------------- derived APIs

    /** True only when the device can render real backdrop blur at all. */
    fun blurCapable(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val am = runCatching {
            appContext.getSystemService(ActivityManager::class.java)
        }.getOrNull()
        if (am?.isLowRamDevice == true) return false
        val pm = runCatching {
            appContext.getSystemService(PowerManager::class.java)
        }.getOrNull()
        if (pm?.isPowerSaveMode == true) return false
        return true
    }

    fun effectiveBlurEnabled(): Boolean = blurEnabled && blurCapable()

    /** Real sample radius from quality floor x intensity factor (4-30 dp). */
    fun blurRadiusDp(): Float {
        val floor = when (blurQuality) { 0 -> 8f; 1 -> 16f; else -> 25f }
        val factor = 0.35f + (blurIntensity.coerceIn(0, 100) / 100f) * 0.65f
        return (floor * factor).coerceIn(4f, 30f)
    }

    /** Corner override: engine value when set (>0), else the per-surface default. */
    fun corner(auto: Float): Float = if (cornerRadiusDp > 0f) cornerRadiusDp else auto

    fun shadowRadiusFactor(): Float = shadowRadiusDp / 12f

    val refractionFactor: Float get() = 0.2f + (refractionIntensity.coerceIn(0, 100) / 100f) * 1.3f

    val saturationFactor: Float get() = saturation.coerceIn(0, 100) / 100f

    val iconScale: Float get() = if (iconSizeDp > 0f) iconSizeDp / 22f else 1f

    /** Border alpha (0-255) for the engine when the slider is set, else caller default. */
    fun borderAlphaOrElse(defaultAlpha: Int): Int =
        if (borderOpacity > 0) (borderOpacity * 255 / 100) else defaultAlpha

    /** Blend engine tint + brightness over a base overlay color. */
    fun tint(base: Int): Int {
        val i = tintIntensity.coerceIn(0, 100) / 100f
        var out = base
        if (i > 0f) {
            val c = tintColor
            out = Color.argb(
                Color.alpha(base),
                ((Color.red(base) * (1 - i)) + (Color.red(c) * i)).toInt().coerceIn(0, 255),
                ((Color.green(base) * (1 - i)) + (Color.green(c) * i)).toInt().coerceIn(0, 255),
                ((Color.blue(base) * (1 - i)) + (Color.blue(c) * i)).toInt().coerceIn(0, 255)
            )
        }
        return brightnessAdjust(out)
    }

    private fun brightnessAdjust(c: Int): Int {
        val f = (brightness.coerceIn(0, 100) - 50) / 50f
        if (f == 0f) return c
        fun ch(v: Int): Int =
            if (f > 0) (v + ((255 - v) * f * 0.6f)).toInt().coerceIn(0, 255)
            else (v + (v * f * 0.6f)).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(c), ch(Color.red(c)), ch(Color.green(c)), ch(Color.blue(c)))
    }

    // ----------------------------------------------------------------- presets

    /** Reset every key to its factory default (and re-bridge legacy alpha). */
    fun resetAll() {
        sp.edit().clear().apply()
        transparencyPct = D_TRANSPARENCY
    }

    fun resetKey(key: String, def: Int) {
        put(key, def)
        if (key == K_TRANSPARENCY) legacyPrefs.evoBlurTransparency = def * 3
    }

    fun applyPreset(preset: Map<String, Int>) {
        val e = sp.edit()
        preset.forEach { (k, v) -> e.putInt(k, v) }
        e.apply()
        // Re-bridge transparency from the preset (or default when absent).
        transparencyPct = preset[K_TRANSPARENCY] ?: D_TRANSPARENCY
    }

    fun saveCustom() {
        val e = sp.edit()
        PREF_KEYS.forEach { k -> e.putInt(CUSTOM_PREFIX + k, i(k, DEFAULTS.getValue(k))) }
        e.putBoolean(CUSTOM_PREFIX + "has", true)
        e.apply()
    }

    fun loadCustom(): Boolean {
        if (!b(CUSTOM_PREFIX + "has", false)) return false
        val e = sp.edit()
        PREF_KEYS.forEach { k ->
            val v = sp.getInt(CUSTOM_PREFIX + k, DEFAULTS.getValue(k))
            e.putInt(k, v)
        }
        e.apply()
        transparencyPct = i(K_TRANSPARENCY, D_TRANSPARENCY)
        return true
    }

    companion object {
        const val PREFS = "glass_studio_v1"
        private const val CUSTOM_PREFIX = "custom_"

        private const val K_TRANSPARENCY = "transparency"
        private const val K_BLUR_ON = "blur_on"
        private const val K_BLUR_INT = "blur_int"
        private const val K_BLUR_Q = "blur_q"
        private const val K_REFR_ON = "refr_on"
        private const val K_REFR_INT = "refr_int"
        private const val K_TINT_C = "tint_c"
        private const val K_TINT_I = "tint_i"
        private const val K_TINT_ADAPT = "tint_adapt"
        private const val K_BRIGHT = "bright"
        private const val K_SAT = "sat"
        private const val K_CORNER = "corner"
        private const val K_PILL_H = "pill_h"
        private const val K_H_MARG = "h_marg"
        private const val K_ICON = "icon_sz"
        private const val K_SPACING = "spacing"
        private const val K_COMPACT = "compact"
        private const val K_SH_ON = "sh_on"
        private const val K_SH_OP = "sh_op"
        private const val K_SH_RAD = "sh_rad"
        private const val K_EDGE = "edge"
        private const val K_BRD_W = "brd_w"
        private const val K_BRD_OP = "brd_op"
        private const val K_SPEC = "spec"
        private const val K_ANIM = "anim"
        private const val K_SPRING_K = "spring_k"
        private const val K_SPRING_C = "spring_c"
        private const val K_GEST = "gest"
        private const val K_HAP = "hap"
        private const val K_AUTOHIDE = "autohide"
        private const val K_COLLOPS = "collops"
        private const val K_EXPREV = "exprev"

        private const val D_TRANSPARENCY = 60
        private const val D_BLUR_INT = 85
        private const val D_BLUR_Q = 2
        private const val D_REFR_INT = 60
        private const val D_TINT_C = 0xFF0A84FF.toInt()
        private const val D_TINT_I = 15
        private const val D_SH_OP = 60
        private const val D_SH_RAD = 120
        private const val D_EDGE = 50
        private const val D_SPEC = 50

        /** Factory defaults for every slider (per-row reset uses these). */
        val DEFAULTS: Map<String, Int> = mapOf(
            K_TRANSPARENCY to D_TRANSPARENCY,
            K_BLUR_ON to 1, K_BLUR_INT to D_BLUR_INT, K_BLUR_Q to D_BLUR_Q,
            K_REFR_ON to 1, K_REFR_INT to D_REFR_INT,
            K_TINT_C to D_TINT_C, K_TINT_I to D_TINT_I, K_TINT_ADAPT to 1,
            K_BRIGHT to 50, K_SAT to 100,
            K_CORNER to 0, K_PILL_H to 0, K_H_MARG to 0, K_ICON to 0,
            K_SPACING to 0, K_COMPACT to 50,
            K_SH_ON to 1, K_SH_OP to D_SH_OP, K_SH_RAD to D_SH_RAD,
            K_EDGE to D_EDGE, K_BRD_W to 0, K_BRD_OP to 0, K_SPEC to D_SPEC,
            K_ANIM to 60, K_SPRING_K to 300, K_SPRING_C to 26, K_GEST to 50,
            K_HAP to 1, K_AUTOHIDE to 0, K_COLLOPS to 0, K_EXPREV to 0
        )

        val PREF_KEYS: List<String> = DEFAULTS.keys.toList()

        // Six professionally tuned, genuinely different presets (spec section 5).
        val PRESETS: Map<String, Map<String, Int>> = linkedMapOf(
            "Crystal" to mapOf(
                K_TRANSPARENCY to 92, K_BLUR_ON to 1, K_BLUR_INT to 55, K_BLUR_Q to 2,
                K_REFR_ON to 1, K_REFR_INT to 45, K_TINT_I to 8, K_TINT_ADAPT to 1,
                K_BRIGHT to 55, K_SAT to 100, K_SH_ON to 1, K_SH_OP to 40, K_SH_RAD to 100,
                K_EDGE to 70, K_BRD_OP to 25, K_SPEC to 75
            ),
            "Frost" to mapOf(
                K_TRANSPARENCY to 45, K_BLUR_ON to 1, K_BLUR_INT to 100, K_BLUR_Q to 2,
                K_REFR_ON to 1, K_REFR_INT to 40, K_TINT_I to 18, K_TINT_ADAPT to 0,
                K_BRIGHT to 50, K_SAT to 100, K_SH_ON to 1, K_SH_OP to 70, K_SH_RAD to 160,
                K_EDGE to 40, K_BRD_OP to 15, K_SPEC to 45
            ),
            "Obsidian" to mapOf(
                K_TRANSPARENCY to 18, K_BLUR_ON to 1, K_BLUR_INT to 95, K_BLUR_Q to 2,
                K_REFR_ON to 1, K_REFR_INT to 70, K_TINT_C to 0xFF000000.toInt(),
                K_TINT_I to 45, K_TINT_ADAPT to 0, K_BRIGHT to 30, K_SAT to 90,
                K_SH_ON to 1, K_SH_OP to 85, K_SH_RAD to 180, K_EDGE to 55,
                K_BRD_OP to 30, K_SPEC to 60
            ),
            "Porcelain" to mapOf(
                K_TRANSPARENCY to 70, K_BLUR_ON to 1, K_BLUR_INT to 75, K_BLUR_Q to 2,
                K_REFR_ON to 1, K_REFR_INT to 50, K_TINT_C to 0xFFFFFFFF.toInt(),
                K_TINT_I to 12, K_TINT_ADAPT to 0, K_BRIGHT to 62, K_SAT to 100,
                K_SH_ON to 1, K_SH_OP to 55, K_SH_RAD to 120, K_EDGE to 60,
                K_BRD_OP to 20, K_SPEC to 65
            ),
            "Adaptive" to mapOf(
                K_TRANSPARENCY to 65, K_BLUR_ON to 1, K_BLUR_INT to 80, K_BLUR_Q to 2,
                K_REFR_ON to 1, K_REFR_INT to 60, K_TINT_I to 25, K_TINT_ADAPT to 1,
                K_BRIGHT to 50, K_SAT to 100, K_SH_ON to 1, K_SH_OP to 60, K_SH_RAD to 120,
                K_EDGE to 55, K_BRD_OP to 18, K_SPEC to 55
            ),
            "Minimal" to mapOf(
                K_TRANSPARENCY to 85, K_BLUR_ON to 0, K_REFR_ON to 0,
                K_TINT_I to 5, K_BRIGHT to 52, K_SAT to 100,
                K_SH_ON to 1, K_SH_OP to 30, K_SH_RAD to 80, K_EDGE to 30,
                K_BRD_OP to 0, K_SPEC to 30
            )
        )
    }
}
