package com.evo.evorez.ui

import android.graphics.Color
import androidx.core.graphics.ColorUtils

/**
 * Registry of 12 static procedural ambient wallpaper presets organized into 4 groups.
 * Each preset provides tuned Dark and Light color palettes (base, primary glow, secondary glow)
 * with no bundled raster assets and no animation.
 */
object AmbientPresetRegistry {

    const val DEFAULT_ID = "accent_glow"

    enum class Group(val title: String) {
        ACCENT_STUDIO("Accent & Studio"),
        AURORA_SKY("Aurora & Sky"),
        OCEAN_EARTH("Ocean & Earth"),
        COSMIC_PRISM("Cosmic & Prism")
    }

    data class Palette(
        val baseTop: Int,
        val baseBottom: Int,
        val glowPrimary: Int,
        val glowSecondary: Int,
        val glowAlphaPrimary: Int,
        val glowAlphaSecondary: Int
    )

    data class Preset(
        val id: String,
        val label: String,
        val group: Group,
        val usesAccent: Boolean = false,
        private val darkBaseTop: Int = 0,
        private val darkBaseBottom: Int = 0,
        private val darkGlowPrimary: Int = 0,
        private val darkGlowSecondary: Int = 0,
        private val lightBaseTop: Int = 0,
        private val lightBaseBottom: Int = 0,
        private val lightGlowPrimary: Int = 0,
        private val lightGlowSecondary: Int = 0
    ) {
        fun resolvePalette(isDark: Boolean, accentColor: Int): Palette {
            if (usesAccent) {
                val base = if (isDark) Color.BLACK else Color.parseColor("#F2F2F7")
                val baseTop = ColorUtils.blendARGB(base, accentColor, if (isDark) 0.30f else 0.16f)
                val baseBottom = ColorUtils.blendARGB(base, accentColor, if (isDark) 0.06f else 0.03f)
                val glow1 = ColorUtils.blendARGB(base, accentColor, if (isDark) 0.54f else 0.34f)
                val glow2 = ColorUtils.blendARGB(base, accentColor, if (isDark) 0.24f else 0.18f)
                return Palette(
                    baseTop = baseTop,
                    baseBottom = baseBottom,
                    glowPrimary = glow1,
                    glowSecondary = glow2,
                    glowAlphaPrimary = if (isDark) 132 else 110,
                    glowAlphaSecondary = if (isDark) 84 else 72
                )
            }
            return if (isDark) {
                Palette(
                    baseTop = darkBaseTop,
                    baseBottom = darkBaseBottom,
                    glowPrimary = darkGlowPrimary,
                    glowSecondary = darkGlowSecondary,
                    glowAlphaPrimary = 148,
                    glowAlphaSecondary = 96
                )
            } else {
                Palette(
                    baseTop = lightBaseTop,
                    baseBottom = lightBaseBottom,
                    glowPrimary = lightGlowPrimary,
                    glowSecondary = lightGlowSecondary,
                    glowAlphaPrimary = 136,
                    glowAlphaSecondary = 88
                )
            }
        }
    }

    val presets: List<Preset> = listOf(
        // Group 1: Accent & Studio
        Preset(
            id = "accent_glow",
            label = "Accent Glow",
            group = Group.ACCENT_STUDIO,
            usesAccent = true
        ),
        Preset(
            id = "obsidian_ember",
            label = "Ember",
            group = Group.ACCENT_STUDIO,
            darkBaseTop = Color.parseColor("#180A08"),
            darkBaseBottom = Color.parseColor("#060304"),
            darkGlowPrimary = Color.parseColor("#D9482B"),
            darkGlowSecondary = Color.parseColor("#F59E0B"),
            lightBaseTop = Color.parseColor("#FDF2EC"),
            lightBaseBottom = Color.parseColor("#F6EAE4"),
            lightGlowPrimary = Color.parseColor("#FDBA74"),
            lightGlowSecondary = Color.parseColor("#FCA5A5")
        ),
        Preset(
            id = "velvet_slate",
            label = "Slate",
            group = Group.ACCENT_STUDIO,
            darkBaseTop = Color.parseColor("#111622"),
            darkBaseBottom = Color.parseColor("#05070B"),
            darkGlowPrimary = Color.parseColor("#475569"),
            darkGlowSecondary = Color.parseColor("#64748B"),
            lightBaseTop = Color.parseColor("#EEF2F7"),
            lightBaseBottom = Color.parseColor("#E3E8F0"),
            lightGlowPrimary = Color.parseColor("#CBD5E1"),
            lightGlowSecondary = Color.parseColor("#94A3B8")
        ),

        // Group 2: Aurora & Sky
        Preset(
            id = "northern_aurora",
            label = "Aurora",
            group = Group.AURORA_SKY,
            darkBaseTop = Color.parseColor("#071B1E"),
            darkBaseBottom = Color.parseColor("#040914"),
            darkGlowPrimary = Color.parseColor("#10B981"),
            darkGlowSecondary = Color.parseColor("#38BDF8"),
            lightBaseTop = Color.parseColor("#E8FBF5"),
            lightBaseBottom = Color.parseColor("#EDF4FC"),
            lightGlowPrimary = Color.parseColor("#6EE7B7"),
            lightGlowSecondary = Color.parseColor("#7DD3FC")
        ),
        Preset(
            id = "twilight_horizon",
            label = "Twilight",
            group = Group.AURORA_SKY,
            darkBaseTop = Color.parseColor("#1B0E2E"),
            darkBaseBottom = Color.parseColor("#090510"),
            darkGlowPrimary = Color.parseColor("#A855F7"),
            darkGlowSecondary = Color.parseColor("#FB7185"),
            lightBaseTop = Color.parseColor("#F7EEFC"),
            lightBaseBottom = Color.parseColor("#FDF0F4"),
            lightGlowPrimary = Color.parseColor("#D8B4FE"),
            lightGlowSecondary = Color.parseColor("#FDA4AF")
        ),
        Preset(
            id = "arctic_dawn",
            label = "Arctic",
            group = Group.AURORA_SKY,
            darkBaseTop = Color.parseColor("#0A1A2B"),
            darkBaseBottom = Color.parseColor("#030811"),
            darkGlowPrimary = Color.parseColor("#0EA5E9"),
            darkGlowSecondary = Color.parseColor("#2DD4BF"),
            lightBaseTop = Color.parseColor("#EAF6FF"),
            lightBaseBottom = Color.parseColor("#EFF8FA"),
            lightGlowPrimary = Color.parseColor("#7DD3FC"),
            lightGlowSecondary = Color.parseColor("#99F6E4")
        ),

        // Group 3: Ocean & Earth
        Preset(
            id = "deep_lagoon",
            label = "Lagoon",
            group = Group.OCEAN_EARTH,
            darkBaseTop = Color.parseColor("#041E2B"),
            darkBaseBottom = Color.parseColor("#020A10"),
            darkGlowPrimary = Color.parseColor("#0284C7"),
            darkGlowSecondary = Color.parseColor("#0D9488"),
            lightBaseTop = Color.parseColor("#E6F4F9"),
            lightBaseBottom = Color.parseColor("#EAF6F4"),
            lightGlowPrimary = Color.parseColor("#38BDF8"),
            lightGlowSecondary = Color.parseColor("#5EEAD4")
        ),
        Preset(
            id = "sage_canopy",
            label = "Canopy",
            group = Group.OCEAN_EARTH,
            darkBaseTop = Color.parseColor("#0B1C14"),
            darkBaseBottom = Color.parseColor("#040906"),
            darkGlowPrimary = Color.parseColor("#22C55E"),
            darkGlowSecondary = Color.parseColor("#84CC16"),
            lightBaseTop = Color.parseColor("#ECF7EE"),
            lightBaseBottom = Color.parseColor("#F4F7EB"),
            lightGlowPrimary = Color.parseColor("#86EFAC"),
            lightGlowSecondary = Color.parseColor("#BEF264")
        ),
        Preset(
            id = "desert_dusk",
            label = "Dune",
            group = Group.OCEAN_EARTH,
            darkBaseTop = Color.parseColor("#23140A"),
            darkBaseBottom = Color.parseColor("#0B0604"),
            darkGlowPrimary = Color.parseColor("#C26A2D"),
            darkGlowSecondary = Color.parseColor("#EAB308"),
            lightBaseTop = Color.parseColor("#FAF2E8"),
            lightBaseBottom = Color.parseColor("#F5EDE2"),
            lightGlowPrimary = Color.parseColor("#FDBA74"),
            lightGlowSecondary = Color.parseColor("#FDE047")
        ),

        // Group 4: Cosmic & Prism
        Preset(
            id = "midnight_nebula",
            label = "Nebula",
            group = Group.COSMIC_PRISM,
            darkBaseTop = Color.parseColor("#160B29"),
            darkBaseBottom = Color.parseColor("#05030D"),
            darkGlowPrimary = Color.parseColor("#7C3AED"),
            darkGlowSecondary = Color.parseColor("#EC4899"),
            lightBaseTop = Color.parseColor("#F3EEFD"),
            lightBaseBottom = Color.parseColor("#F9EEF6"),
            lightGlowPrimary = Color.parseColor("#C4B5FD"),
            lightGlowSecondary = Color.parseColor("#F9A8D4")
        ),
        Preset(
            id = "solar_amber",
            label = "Amber",
            group = Group.COSMIC_PRISM,
            darkBaseTop = Color.parseColor("#211606"),
            darkBaseBottom = Color.parseColor("#080602"),
            darkGlowPrimary = Color.parseColor("#D97706"),
            darkGlowSecondary = Color.parseColor("#F59E0B"),
            lightBaseTop = Color.parseColor("#FEF6E4"),
            lightBaseBottom = Color.parseColor("#FBF1DA"),
            lightGlowPrimary = Color.parseColor("#FCD34D"),
            lightGlowSecondary = Color.parseColor("#FDBA74")
        ),
        Preset(
            id = "prism_indigo",
            label = "Prism",
            group = Group.COSMIC_PRISM,
            darkBaseTop = Color.parseColor("#0D1230"),
            darkBaseBottom = Color.parseColor("#040511"),
            darkGlowPrimary = Color.parseColor("#4F46E5"),
            darkGlowSecondary = Color.parseColor("#06B6D4"),
            lightBaseTop = Color.parseColor("#ECEEFF"),
            lightBaseBottom = Color.parseColor("#E9F7FB"),
            lightGlowPrimary = Color.parseColor("#A5B4FC"),
            lightGlowSecondary = Color.parseColor("#67E8F9")
        )
    )

    fun findById(id: String?): Preset {
        return presets.firstOrNull { it.id == id } ?: presets.first()
    }

    fun groupsWithPresets(): List<Pair<Group, List<Preset>>> {
        return Group.entries.map { grp -> grp to presets.filter { it.group == grp } }
    }

    fun sampledLuminance(presetId: String?, isDark: Boolean, accentColor: Int): Float {
        val p = findById(presetId).resolvePalette(isDark, accentColor)
        val lTop = StartPageContrastHelper.perceptualLuminance(p.baseTop)
        val lBot = StartPageContrastHelper.perceptualLuminance(p.baseBottom)
        val g1 = ColorUtils.blendARGB(p.baseTop, p.glowPrimary, p.glowAlphaPrimary / 255f)
        val g2 = ColorUtils.blendARGB(p.baseBottom, p.glowSecondary, p.glowAlphaSecondary / 255f)
        val lG1 = StartPageContrastHelper.perceptualLuminance(g1)
        val lG2 = StartPageContrastHelper.perceptualLuminance(g2)
        return (lTop * 0.25f + lBot * 0.30f + lG1 * 0.28f + lG2 * 0.17f).coerceIn(0f, 1f)
    }
}
