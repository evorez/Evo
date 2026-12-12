package com.evo.evorez.obsidian.core

/**
 * Project Obsidian — central config + feature flags.
 *
 * Phase I: Foundation. Flags gate Phase II–IV features so the
 * browser stays stable while new engines land incrementally.
 */
object ObsidianConfig {

    const val PROJECT_NAME = "Project Obsidian"
    const val VERSION_LABEL = "3.0.0-obsidian"
    const val DESIGN_LANGUAGE = "Red × Obsidian"

    /** Phase II — Motion engine, Spaces, Gestures */
    const val FLAG_MOTION_ENGINE = false

    /** Phase II — EVO Spaces (workspaces) */
    const val FLAG_SPACES = false

    /** Phase III — Dev toolkit, split view, automation */
    const val FLAG_DEV_TOOLKIT = false

    /** Phase IV — AI assistant (BYO API key) */
    const val FLAG_AI_ASSISTANT = false

    /** Phase IV — Encrypted sync */
    const val FLAG_SYNC = false

    /** Phase IV — Extensions / user-scripts */
    const val FLAG_EXTENSIONS = false

    /** Phase I — Always-on foundation */
    const val FLAG_OBSIDIAN_THEME = true
    const val FLAG_SHIELD = true
    const val FLAG_DOWNLOAD_ENGINE = true
}
