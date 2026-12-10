package com.evo.evorez

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local-only ring buffer storing the last 50 caught exceptions (no URLs, page data,
 * or personal info) so issues on physical devices without logcat can be copied from About.
 */
object LocalDebugLog {

    private const val PREF_NAME = "evo_local_debug_log"
    private const val KEY_ENTRIES = "entries_json"
    private const val MAX_ENTRIES = 50
    private val lock = Any()

    private val URI_SCHEME_REGEX = Regex("""(https?|content|file|data|javascript|intent)://[^\s'"\)\],>]+""", RegexOption.IGNORE_CASE)
    private val DATA_URI_REGEX = Regex("""data:[^\s'"\)\],>]+""", RegexOption.IGNORE_CASE)
    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")

    data class LogEntry(
        val timestampMs: Long,
        val tag: String,
        val exceptionClass: String,
        val message: String,
        val stackLines: List<String>
    )

    fun record(context: Context, tag: String, throwable: Throwable, maxMsgLen: Int = 300) {
        val safeTag = tag.take(40)
        val cls = throwable::class.java.name
        val rawMsg = buildString {
            append(throwable.message.orEmpty())
            val cause = throwable.cause
            if (cause != null && cause !== throwable) {
                if (isNotEmpty()) append(" | cause=")
                append(cause::class.java.simpleName)
                val cm = cause.message
                if (!cm.isNullOrBlank()) {
                    append(": ").append(cm)
                }
            }
        }
        val safeMsg = sanitize(rawMsg).take(maxMsgLen.coerceIn(100, 1500))
        val stack = throwable.stackTrace
            .take(5)
            .map { frame ->
                "${frame.className.substringAfterLast('.')}.${frame.methodName}(${frame.fileName ?: "?"}:${frame.lineNumber})"
            }

        val entryObj = JSONObject().apply {
            put("ts", System.currentTimeMillis())
            put("tag", safeTag)
            put("cls", cls)
            put("msg", safeMsg)
            put("stack", JSONArray(stack))
        }

        synchronized(lock) {
            try {
                val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                val existing = try {
                    JSONArray(prefs.getString(KEY_ENTRIES, "[]") ?: "[]")
                } catch (_: Exception) {
                    JSONArray()
                }
                val list = mutableListOf<JSONObject>()
                for (i in 0 until existing.length()) {
                    existing.optJSONObject(i)?.let { list.add(it) }
                }
                list.add(entryObj)
                while (list.size > MAX_ENTRIES) {
                    list.removeAt(0)
                }
                val out = JSONArray()
                list.forEach { out.put(it) }
                prefs.edit().putString(KEY_ENTRIES, out.toString()).apply()
            } catch (_: Exception) {
            }
        }
    }

    fun recordMessage(context: Context, tag: String, category: String, detail: String) {
        record(context, tag, RuntimeException("$category: ${sanitize(detail)}"), maxMsgLen = 1200)
    }

    fun count(context: Context): Int {
        synchronized(lock) {
            return try {
                val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                JSONArray(prefs.getString(KEY_ENTRIES, "[]") ?: "[]").length()
            } catch (_: Exception) {
                0
            }
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            try {
                context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit().remove(KEY_ENTRIES).apply()
            } catch (_: Exception) {
            }
        }
    }

    fun formatReport(context: Context): String {
        val entries = readEntries(context)
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        val pkgInfo = try {
            context.packageManager.getPackageInfo(context.packageName, 0)
        } catch (_: Exception) {
            null
        }
        val versionName = (pkgInfo?.versionName ?: "?")
            .replace("-debug", "", ignoreCase = true)
            .trim()
        @Suppress("DEPRECATION")
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo?.longVersionCode ?: 0L
        } else {
            pkgInfo?.versionCode?.toLong() ?: 0L
        }

        return buildString {
            appendLine("Evo Local Debug Log")
            appendLine("App: $versionName ($versionCode)")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Entries: ${entries.size}/$MAX_ENTRIES (local only, URLs/personal info redacted)")
            appendLine("---")
            if (entries.isEmpty()) {
                appendLine("(No caught exceptions recorded)")
            } else {
                entries.asReversed().forEachIndexed { idx, e ->
                    appendLine("#${idx + 1} [${df.format(Date(e.timestampMs))}] [${e.tag}] ${e.exceptionClass}")
                    if (e.message.isNotBlank()) {
                        appendLine("  msg: ${e.message}")
                    }
                    e.stackLines.forEach { line ->
                        appendLine("    at $line")
                    }
                }
            }
        }
    }

    private fun readEntries(context: Context): List<LogEntry> {
        synchronized(lock) {
            return try {
                val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                val arr = JSONArray(prefs.getString(KEY_ENTRIES, "[]") ?: "[]")
                val out = ArrayList<LogEntry>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val stackArr = obj.optJSONArray("stack")
                    val stack = mutableListOf<String>()
                    if (stackArr != null) {
                        for (j in 0 until stackArr.length()) {
                            stackArr.optString(j).takeIf { it.isNotBlank() }?.let { stack.add(it) }
                        }
                    }
                    out.add(
                        LogEntry(
                            timestampMs = obj.optLong("ts", 0L),
                            tag = obj.optString("tag", ""),
                            exceptionClass = obj.optString("cls", ""),
                            message = obj.optString("msg", ""),
                            stackLines = stack
                        )
                    )
                }
                out
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    internal fun sanitize(raw: String): String {
        if (raw.isBlank()) return ""
        var s = raw
        s = URI_SCHEME_REGEX.replace(s) { m -> "${m.groupValues[1]}://<redacted>" }
        s = DATA_URI_REGEX.replace(s, "data:<redacted>")
        s = EMAIL_REGEX.replace(s, "<email>")
        return s.trim()
    }
}
