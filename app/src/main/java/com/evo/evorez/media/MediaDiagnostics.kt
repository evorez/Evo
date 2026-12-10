package com.evo.evorez.media

import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Privacy-safe diagnostics & Android PiP capability inspector.
 * Never records page URLs, titles, hosts, cookies, or authentication tokens.
 */
object MediaDiagnostics {

    data class DeviceCapabilities(
        val androidSdk: Int,
        val androidRelease: String,
        val hasPipFeature: Boolean,
        val isAppOpsPipAllowed: Boolean,
        val supportsAutoEnter: Boolean,
        val supportsSeamlessResize: Boolean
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
            appendLine("System PiP feature: ${caps.hasPipSystemSummary()}")
            appendLine("AppOps PiP permission: ${if (caps.isAppOpsPipAllowed) "Allowed" else "Denied"}")
            appendLine("Auto-Enter API (12+): ${if (caps.supportsAutoEnter) "Supported" else "Fallback onUserLeaveHint"}")
            appendLine("Seamless Resize (12+): ${if (caps.supportsSeamlessResize) "Supported" else "No"}")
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

    fun inspectCapabilities(context: Context): DeviceCapabilities {
        val hasPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        val appOpsAllowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            isAppOpsPipAllowed(context)
        } else {
            false
        }
        return DeviceCapabilities(
            androidSdk = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE ?: "unknown",
            hasPipFeature = hasPip,
            isAppOpsPipAllowed = appOpsAllowed,
            supportsAutoEnter = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hasPip,
            supportsSeamlessResize = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hasPip
        )
    }

    fun isAppOpsPipAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return true
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT
        } catch (_: Throwable) {
            true
        }
    }

    private fun DeviceCapabilities.hasPipSystemSummary(): String =
        if (hasPipFeature) "Available" else "Not supported"

    private fun sanitize(raw: String, maxLen: Int): String {
        return raw
            .replace(Regex("""https?://\S+""", RegexOption.IGNORE_CASE), "[redacted-url]")
            .replace('\n', ' ')
            .replace('\r', ' ')
            .take(maxLen)
    }
}
