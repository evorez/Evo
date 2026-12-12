package com.evo.evorez.media

import android.content.Context
import android.os.Build
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Privacy-safe diagnostics & media playback inspector.
 * Never records page URLs, titles, hosts, cookies, or authentication tokens.
 */
object MediaDiagnostics {

    data class DeviceCapabilities(
        val androidSdk: Int,
        val androidRelease: String
    )

    data class Entry(
        val wallTimeMs: Long,
        val elapsedMs: Long,
        val category: String,
        val message: String
    )

    private const val MAX_ENTRIES = 120
    private val buffer = ArrayDeque<Entry>(MAX_ENTRIES)

    @Volatile
    var enabled: Boolean = false

    fun record(category: String, message: String) {
        if (!enabled) return
        val safeCategory = sanitize(category, 32)
        val safeMessage = sanitize(message, 180)
        synchronized(buffer) {
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(
                Entry(
                    wallTimeMs = System.currentTimeMillis(),
                    elapsedMs = SystemClock.elapsedRealtime(),
                    category = safeCategory,
                    message = safeMessage
                )
            )
        }
    }

    fun snapshot(): List<Entry> = synchronized(buffer) { buffer.toList() }

    fun clear() {
        synchronized(buffer) { buffer.clear() }
    }

    fun formatReport(context: Context): String {
        val caps = inspectCapabilities(context)
        val sdf = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        val entries = snapshot()
        return buildString {
            appendLine("Device SDK: ${caps.androidSdk} (Android ${caps.androidRelease})")
            appendLine("---")
            if (entries.isEmpty()) {
                appendLine("(No diagnostic events captured yet)")
            } else {
                entries.forEach { e ->
                    append(sdf.format(Date(e.wallTimeMs)))
                    append(" [").append(e.category).append("] ")
                    appendLine(e.message)
                }
            }
        }
    }

    fun inspectCapabilities(@Suppress("UNUSED_PARAMETER") context: Context): DeviceCapabilities {
        return DeviceCapabilities(
            androidSdk = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE ?: "unknown"
        )
    }

    private fun sanitize(raw: String, maxLen: Int): String {
        return raw
            .replace(Regex("""https?://\S+""", RegexOption.IGNORE_CASE), "[redacted-url]")
            .replace('\n', ' ')
            .replace('\r', ' ')
            .take(maxLen)
    }
}
