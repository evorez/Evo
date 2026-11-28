package com.evo.evorez.downloads

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedDeque

/**
 * Debug-only download throughput & connection telemetry logger (MorphPerfLogger style).
 * Completely no-ops in non-debuggable release builds.
 */
object DownloadPerfLogger {

    private const val TAG = "EvoDlPerf"
    private const val MAX_ENTRIES = 50

    data class Entry(
        val id: String,
        val fileName: String,
        val mode: String,
        val requestedConns: Int,
        val effectiveConns: Int,
        val probeMs: Long,
        val durationMs: Long,
        val totalBytes: Long,
        val adaptiveReductions: Int,
        val retries: Int,
        val status: String
    )

    private val entries = ConcurrentLinkedDeque<Entry>()

    fun isEnabled(context: Context): Boolean {
        return (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    fun record(context: Context, entry: Entry) {
        if (!isEnabled(context)) return
        entries.addFirst(entry)
        while (entries.size > MAX_ENTRIES) {
            entries.pollLast()
        }
        val secs = (entry.durationMs / 1000.0).coerceAtLeast(0.001)
        val mbps = ((entry.totalBytes * 8.0) / 1_000_000.0) / secs
        Log.d(
            TAG,
            String.format(
                Locale.US,
                "id=%s mode=%s req=%d eff=%d probeMs=%d durMs=%d bytes=%d mbps=%.2f adapt=%d retries=%d status=%s file=%s",
                entry.id,
                entry.mode,
                entry.requestedConns,
                entry.effectiveConns,
                entry.probeMs,
                entry.durationMs,
                entry.totalBytes,
                mbps,
                entry.adaptiveReductions,
                entry.retries,
                entry.status,
                entry.fileName
            )
        )
    }

    fun snapshot(): List<Entry> = entries.toList()

    fun clear() {
        entries.clear()
    }

    fun dumpFormatted(): String {
        val list = snapshot()
        if (list.isEmpty()) return "No completed downloads logged in this session yet."
        return list.joinToString("\n\n") { e ->
            val secs = (e.durationMs / 1000.0).coerceAtLeast(0.001)
            val mbps = ((e.totalBytes * 8.0) / 1_000_000.0) / secs
            String.format(
                Locale.US,
                "%s\n%s • req %dx -> eff %dx • %.2f Mbps\nprobe %dms • total %dms • adapt %d • retries %d",
                e.fileName,
                e.mode,
                e.requestedConns,
                e.effectiveConns,
                mbps,
                e.probeMs,
                e.durationMs,
                e.adaptiveReductions,
                e.retries
            )
        }
    }
}
