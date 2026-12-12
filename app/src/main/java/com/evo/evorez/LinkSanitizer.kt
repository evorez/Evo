package com.evo.evorez

import java.net.URI
import java.util.Locale

/**
 * EVO LINK INTELLIGENCE — deterministic URL normalization + tracking cleanup.
 *
 * Pure JVM, unit-testable, no Android dependencies.
 *
 * Safety model: DENYLIST only. A parameter is removed exclusively when its
 * name is a known tracking key (exact or prefix match below), so signed
 * URLs, OAuth callbacks, payment links, password-reset tokens and app deep
 * links (sig, token, code, state, redirect_uri, client_id, ...) are never
 * touched. Query parameters that survive are re-emitted byte-for-byte in
 * their original order and encoding — no decode/re-encode cycle.
 *
 * Normalization (only applied to the cleaned output): lowercase scheme,
 * lowercase ASCII host, drop default port (80/443), keep path, keep
 * fragment, keep all non-tracking params.
 */
object LinkSanitizer {

    data class CleanResult(
        val original: String,
        val cleaned: String,
        val removedParams: List<String>,
        /** Host exactly as it appears in the URL (punycode form when present). */
        val host: String,
        /** Host decoded to Unicode for display. */
        val displayHost: String,
        /** True when the host uses punycode or contains non-ASCII characters. */
        val isIdnSuspicious: Boolean,
        /** "http" for cleartext, other risky scheme names, null when https. */
        val protocolRisk: String?,
        val isHttp: Boolean,
        val changed: Boolean
    )

    /** Exact tracking parameter names, matched case-insensitively. */
    private val EXACT_TRACKING_PARAMS: Set<String> = setOf(
        "fbclid", "gclid", "gclsrc", "dclid", "gbraid", "wbraid",
        "yclid", "msclkid", "twclid", "ttclid", "li_fat_id",
        "igshid", "igsh", "srsltid",
        "mc_cid", "mc_eid", "mkt_tok",
        "vero_id", "vero_conv", "oly_anon_id", "oly_enc_id",
        "_hsenc", "_hsmi", "hsctatracking",
        "spm", "scid", "wickedid",
        "ml_subscriber", "ml_subscriber_hash"
    )

    /** Tracking parameter prefixes (lowercase), e.g. utm_source -> utm_. */
    private val TRACKING_PARAM_PREFIXES: List<String> = listOf(
        "utm_", "pk_", "mtm_", "hsa_"
    )

    fun clean(raw: String): CleanResult {
        val original = raw.trim()
        if (original.isEmpty()) {
            return CleanResult("", "", emptyList(), "", "", false, null, false, false)
        }

        // Split off the fragment first (never touched).
        val hashIdx = original.indexOf('#')
        val beforeFragment = if (hashIdx >= 0) original.substring(0, hashIdx) else original
        val fragment = if (hashIdx >= 0) original.substring(hashIdx) else ""

        val schemeEnd = beforeFragment.indexOf("://")
        if (schemeEnd <= 0) {
            // Not an http(s)-style absolute URL — nothing safe to clean.
            return notHttpResult(original)
        }
        val rawScheme = beforeFragment.substring(0, schemeEnd)
        val scheme = rawScheme.lowercase(Locale.US)
        val rest = beforeFragment.substring(schemeEnd + 3)

        val authorityEnd = rest.indexOfFirst { it == '/' || it == '?' }
        val authority = if (authorityEnd >= 0) rest.substring(0, authorityEnd) else rest
        val pathAndQuery = if (authorityEnd >= 0) rest.substring(authorityEnd) else ""

        if (authority.isEmpty()) return notHttpResult(original)

        // Strip userinfo for display/parsing (user:pass@host).
        val hostPort = authority.substringAfterLast('@', authority)

        // IPv6-aware host/port split.
        val host: String
        val port: String?
        if (hostPort.startsWith("[")) {
            val bracketEnd = hostPort.indexOf(']')
            if (bracketEnd < 0) return notHttpResult(original)
            host = hostPort.substring(0, bracketEnd + 1)
            val after = hostPort.substring(bracketEnd + 1)
            port = if (after.startsWith(":")) after.substring(1).takeIf { it.isNotBlank() } else null
        } else {
            val colonIdx = hostPort.lastIndexOf(':')
            if (colonIdx >= 0 && hostPort.substring(colonIdx + 1).all { it.isDigit() }) {
                host = hostPort.substring(0, colonIdx)
                port = hostPort.substring(colonIdx + 1)
            } else {
                host = hostPort
                port = null
            }
        }
        if (host.isEmpty()) return notHttpResult(original)

        // Split path / query.
        val queryIdx = pathAndQuery.indexOf('?')
        val path = if (queryIdx >= 0) pathAndQuery.substring(0, queryIdx) else pathAndQuery
        val rawQuery = if (queryIdx >= 0) pathAndQuery.substring(queryIdx + 1) else ""

        // Filter query parameters — raw pairs, order and encoding preserved.
        val keptPairs = mutableListOf<String>()
        val removed = mutableListOf<String>()
        if (rawQuery.isNotEmpty()) {
            for (pair in rawQuery.split('&')) {
                if (pair.isEmpty()) continue
                val name = pair.substringBefore('=')
                val nameLower = name.lowercase(Locale.US)
                if (isTrackingParam(nameLower)) {
                    removed.add(name)
                } else {
                    keptPairs.add(pair)
                }
            }
        }

        // Rebuild with normalization.
        val hostLower = host.lowercase(Locale.US)
        val defaultPort = (scheme == "http" && port == "80") || (scheme == "https" && port == "443")
        val portPart = if (port != null && !defaultPort && port != hostPort) ":$port" else ""
        val cleanedQuery = if (keptPairs.isEmpty()) "" else "?" + keptPairs.joinToString("&")
        val cleaned = scheme + "://" + hostLower + portPart + path + cleanedQuery + fragment

        val displayHost = try {
            java.net.IDN.toUnicode(hostLower).ifEmpty { hostLower }
        } catch (_: Throwable) {
            hostLower
        }
        val isIdnSuspicious = hostLower.contains("xn--") ||
            displayHost.any { it.code > 127 }

        val protocolRisk = when (scheme) {
            "https" -> null
            "http" -> "http"
            else -> scheme
        }

        return CleanResult(
            original = original,
            cleaned = cleaned,
            removedParams = removed,
            host = hostLower,
            displayHost = displayHost,
            isIdnSuspicious = isIdnSuspicious,
            protocolRisk = protocolRisk,
            isHttp = scheme == "http",
            changed = cleaned != original
        )
    }

    private fun isTrackingParam(nameLower: String): Boolean {
        if (nameLower in EXACT_TRACKING_PARAMS) return true
        for (prefix in TRACKING_PARAM_PREFIXES) {
            if (nameLower.startsWith(prefix)) return true
        }
        return false
    }

    private fun notHttpResult(original: String): CleanResult {
        val scheme = original.substringBefore(':', "").lowercase(Locale.US)
        return CleanResult(
            original = original,
            cleaned = original,
            removedParams = emptyList(),
            host = "",
            displayHost = "",
            isIdnSuspicious = false,
            protocolRisk = if (scheme.isEmpty() || scheme == "https") null else scheme,
            isHttp = false,
            changed = false
        )
    }

    /** Exposed for tests: resolves a Location header against the current URL. */
    internal fun resolveLocation(baseUrl: String, location: String): String? {
        val loc = location.trim()
        if (loc.isEmpty()) return null
        val lower = loc.lowercase(Locale.US)
        if (lower.startsWith("http://") || lower.startsWith("https://")) return loc
        return try {
            val resolved = URI(baseUrl).resolve(loc).toString()
            val rLower = resolved.lowercase(Locale.US)
            if (rLower.startsWith("http://") || rLower.startsWith("https://")) resolved else null
        } catch (_: Throwable) {
            // Absolute non-http target (javascript:, data:, ftp:, ...) — blocked.
            null
        }
    }
}
