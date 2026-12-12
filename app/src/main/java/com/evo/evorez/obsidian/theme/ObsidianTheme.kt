package com.evo.evorez.obsidian.theme

import android.graphics.Color

/**
 * Project Obsidian — Red × Obsidian design tokens.
 *
 * Single source of truth for EVO 2.0 visual identity.
 * Minimal by default. Powerful on demand.
 */
object ObsidianTheme {

    // ── Obsidian surfaces ──────────────────────────────────────────────
    const val PURE_AMOLED = 0xFF000000.toInt()         // #000000 — pure AMOLED black
    const val PURE_OBSIDIAN = 0xFF09090B.toInt()       // #09090B — background
    const val DEEP_GRAPHITE = 0xFF121214.toInt()       // #121214 — surface
    const val ELEVATED_SURFACE = 0xFF1C1C20.toInt()    // #1C1C20 — card / elevated

    // ── Crimson accents ────────────────────────────────────────────────
    const val EVO_CRIMSON = 0xFFFF1744.toInt()         // #FF1744 — primary accent
    const val BLOOD_RED = 0xFFB30024.toInt()           // #B30024 — pressed / deep

    // ── Text ───────────────────────────────────────────────────────────
    const val PRIMARY_TEXT = 0xFFF5F5F5.toInt()        // #F5F5F5
    const val SECONDARY_TEXT = 0xFFA1A1AA.toInt()      // #A1A1AA

    // ── Derived ────────────────────────────────────────────────────────
    val CRIMSON_ON_OBSIDIAN: Int = EVO_CRIMSON
    val CRIMSON_DIM: Int = Color.argb(0x33, 0xFF, 0x17, 0x44)   // 20% crimson wash
    val STROKE_SUBTLE: Int = Color.argb(0x1F, 0xFF, 0xFF, 0xFF) // 12% white stroke
    val SCRIM: Int = Color.argb(0xB3, 0x09, 0x09, 0x0B)        // 70% obsidian scrim

    // ── Motion (Phase II: spring physics) ──────────────────────────────
    const val MOTION_STIFFNESS = 320f
    const val MOTION_DAMPING = 0.82f
    const val ANIMATION_DURATION_MS = 220L
    const val ANIMATION_DURATION_FAST_MS = 140L

    // ── Shape ──────────────────────────────────────────────────────────
    const val CORNER_RADIUS_DP = 20f
    const val CORNER_RADIUS_SMALL_DP = 14f

    // ── Glass ──────────────────────────────────────────────────────────
    const val GLASS_BLUR_DP = 24f
    const val GLASS_ALPHA = 0.72f
}
