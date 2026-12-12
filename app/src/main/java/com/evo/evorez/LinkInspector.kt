package com.evo.evorez

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.util.Locale

/**
 * EVO LINK INTELLIGENCE — safe, local redirect-chain inspection.
 *
 * Rules (from the roadmap):
 *  - HEAD first (GET fallback when the server rejects HEAD); no response
 *    body is ever read, so large bodies are never downloaded
 *  - redirect following is MANUAL ([HttpURLConnection.instanceFollowRedirects]
 *    = false) so every hop is captured and capped at [MAX_HOPS]
 *  - bounded timeouts per connection
 *  - NO cookies, NO auth, NO credentials of any kind are attached — a fresh
 *    HttpURLConnection with no CookieManager involvement
 *  - non-http(s) redirect targets are NOT followed (javascript:/data:/...)
 *  - when the destination cannot be safely determined the result says so
 *    instead of guessing
 *
 * Processing is entirely local; nothing is sent to any inspection service.
 * Only the target site itself receives the (credential-less) probe requests.
 */
object LinkInspector {

    const val MAX_HOPS = 5
    const val CONNECT_TIMEOUT_MS = 4_000
    const val READ_TIMEOUT_MS = 4_000

    data class Hop(
        val url: String,
        val status: Int,
        /** Resolved next URL for redirects, null for the terminal response. */
        val nextUrl: String?
    )

    data class Trace(
        val startUrl: String,
        val hops: List<Hop>,
        /** Final URL when it was determined with a non-redirect response. */
        val finalUrl: String?,
        /** Non-null when the destination could NOT be determined. */
        val indeterminateReason: String?
    ) {
        val isDeterminate: Boolean get() = indeterminateReason == null && finalUrl != null
    }

    const val REASON_TIMEOUT = "timeout"
    const val REASON_HOP_CAP = "hop-cap"
    const val REASON_BLOCKED_SCHEME = "blocked-scheme"
    const val REASON_MISSING_LOCATION = "missing-location"
    const val REASON_LOOP = "redirect-loop"
    const val REASON_ERROR = "error"

    fun inspect(startUrl: String, maxHops: Int = MAX_HOPS): Trace {
        val hops = mutableListOf<Hop>()
        var current = startUrl.trim()
        if (current.isEmpty()) {
            return Trace(startUrl, hops, null, REASON_ERROR)
        }

        var followed = 0
        while (followed < maxHops) {
            val lower = current.lowercase(Locale.US)
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
                return Trace(startUrl, hops, null, REASON_BLOCKED_SCHEME)
            }

            val response = probe(current)
                ?: return Trace(startUrl, hops, null, REASON_ERROR)

            when {
                response.isTimeout ->
                    return Trace(startUrl, hops, null, REASON_TIMEOUT)

                response.status in 300..399 -> {
                    val location = response.location
                    if (location.isNullOrBlank()) {
                        hops.add(Hop(current, response.status, null))
                        return Trace(startUrl, hops, null, REASON_MISSING_LOCATION)
                    }
                    val next = LinkSanitizer.resolveLocation(current, location)
                        ?: run {
                            hops.add(Hop(current, response.status, location))
                            return Trace(startUrl, hops, null, REASON_BLOCKED_SCHEME)
                        }
                    hops.add(Hop(current, response.status, next))
                    if (next == current) {
                        return Trace(startUrl, hops, null, REASON_LOOP)
                    }
                    current = next
                    followed++
                }

                else -> {
                    hops.add(Hop(current, response.status, null))
                    return Trace(startUrl, hops, current, null)
                }
            }
        }
        // Redirect budget exhausted while still redirecting — indeterminate.
        return Trace(startUrl, hops, null, REASON_HOP_CAP)
    }

    private data class ProbeResult(val status: Int, val location: String?, val isTimeout: Boolean)

    /**
     * Single credential-less probe. HEAD first; GET (headers only, body
     * never read) when HEAD is rejected or fails.
     */
    private fun probe(url: String): ProbeResult? {
        val head = tryMethod(url, "HEAD")
        if (head != null && head.status != 405 && head.status != 501 && head.status != 400) {
            return head
        }
        val get = tryMethod(url, "GET")
        return get ?: head
    }

    private fun tryMethod(url: String, method: String): ProbeResult? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URI(url).toURL().openConnection() as? HttpURLConnection) ?: return null
            conn.instanceFollowRedirects = false // manual chain tracking
            conn.requestMethod = method
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.instanceFollowRedirects = false
            // No CookieManager, no auth, no custom headers with credentials.
            val status = conn.responseCode
            val location = conn.getHeaderField("Location")
            ProbeResult(status, location, false)
        } catch (_: SocketTimeoutException) {
            ProbeResult(-1, null, true)
        } catch (_: IOException) {
            null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}
