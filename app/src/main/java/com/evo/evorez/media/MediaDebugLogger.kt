package com.evo.evorez.media

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.util.Log
import java.util.ArrayDeque

enum class MediaPauseReason {
    FOCUS_LOSS,
    FOCUS_TRANSIENT,
    ON_STOP_GUARD,
    IDLE_TIMER,
    JS_PAUSE,
    USER,
    PIP_ENTER,
    SERVICE_STOP
}

/**
 * Debug-build-only telemetry for Evo background media playback & PiP.
 * Never logs page titles, URLs, hosts, or favicons (safe for Incognito).
 */
object MediaDebugLogger {

    private const val TAG = "EvoMedia"
    private const val MAX_EVENTS = 100

    private val lock = Any()
    private val events = ArrayDeque<String>(MAX_EVENTS)

    fun isEnabled(context: Context): Boolean {
        return (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    fun log(context: Context, event: String, detail: String = "") {
        if (!isEnabled(context)) return
        val ts = SystemClock.elapsedRealtime()
        val line = if (detail.isBlank()) "[$ts] $event" else "[$ts] $event: $detail"
        synchronized(lock) {
            if (events.size >= MAX_EVENTS) events.removeFirst()
            events.addLast(line)
        }
        Log.d(TAG, line)
    }

    fun logPause(context: Context, reason: MediaPauseReason, detail: String = "") {
        val extra = if (detail.isBlank()) "" else ",$detail"
        log(context, "pause_trigger", "reason=${reason.name}$extra")
    }

    fun logBridgeCall(context: Context?, fn: String, caller: String) {
        val app = context?.applicationContext ?: return
        log(app, "bridge_call", "fn=$fn,caller=$caller")
    }

    fun dumpRecent(): List<String> {
        synchronized(lock) {
            return events.toList()
        }
    }
}
