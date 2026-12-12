package com.evo.evorez.obsidian.tabs

/**
 * Advanced Tab Management — lifecycle contract (Phase I/II).
 *
 * Phase I: session restore, crash recovery, tab suspension hooks.
 * Phase II: groups, pinning, archiving, hibernation, split view.
 */
object TabLifecycle {

    enum class TabState { ACTIVE, BACKGROUND, SUSPENDED, HIBERNATED, ARCHIVED }

    data class TabInfo(
        val id: String,
        val title: String,
        val url: String,
        val state: TabState = TabState.ACTIVE,
        val isPrivate: Boolean = false,
        val groupId: String? = null,
    )

    const val MAX_BACKGROUND_TABS = 50
    const val HIBERNATION_THRESHOLD_MIN = 30
}
