package com.evo.evorez.obsidian.shield

/**
 * EVO Shield — Privacy & Security facade (Phase I).
 *
 * Wraps existing AdBlockEngine / SecureDnsEngine behind a single
 * Obsidian API so BrowserActivity can migrate incrementally
 * without a big-bang rewrite.
 *
 * Phase I scope: adblock, tracker blocking, HTTPS-only, Secure DNS.
 * Phase II+: fingerprinting mitigation, GPC, per-site reports.
 */
object ShieldFacade {

    data class ShieldStatus(
        val adBlockEnabled: Boolean,
        val trackerBlockEnabled: Boolean,
        val httpsOnlyEnabled: Boolean,
        val secureDnsEnabled: Boolean,
        val blockedCount: Int = 0,
    )

    fun isEnabled(): Boolean = true

    fun defaultStatus(): ShieldStatus = ShieldStatus(
        adBlockEnabled = true,
        trackerBlockEnabled = true,
        httpsOnlyEnabled = true,
        secureDnsEnabled = true,
    )
}
