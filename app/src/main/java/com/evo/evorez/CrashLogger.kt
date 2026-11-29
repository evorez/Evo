package com.evo.evorez

import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Synchronous, offline-only fatal crash logger writing rotated crash files to filesDir/crash/.
 * Stores no URLs, page titles, cookies, or profile names.
 */
object CrashLogger {

    private const val CRASH_DIR_NAME = "crash"
    private const val MAX_CRASH_FILES = 5
    private const val MAX_MESSAGE_CHARS = 300
    private const val MAX_STACK_BYTES = 16 * 1024

    @Volatile
    private var installed = false

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    @Volatile
    private var lastProfileId: String = "default"

    @Volatile
    private var lastTabCount: Int = 0

    @Volatile
    private var lastIncognitoActive: Boolean = false

    private val writeLock = Any()

    fun updateBrowserState(profileId: String, tabCount: Int, incognitoActive: Boolean) {
        lastProfileId = profileId.ifBlank { "default" }
        lastTabCount = tabCount.coerceAtLeast(0)
        lastIncognitoActive = incognitoActive
    }

    data class CrashSummary(
        val file: File,
        val timestampMs: Long,
        val formattedUtcTime: String,
        val exceptionSimpleName: String
    )

    fun install(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (installed) return
        synchronized(this) {
            if (installed) return
            previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    recordCrashSync(ctx, thread, throwable)
                } catch (_: Throwable) {
                } finally {
                    previousHandler?.uncaughtException(thread, throwable)
                }
            }
            installed = true
        }
    }

    fun getLastCrashSummary(context: Context): CrashSummary? {
        val dir = crashDir(context.applicationContext)
        val files = listCrashFiles(dir)
        val newest = files.firstOrNull() ?: return null
        val epochMs = parseTimestampFromName(newest.name) ?: newest.lastModified()
        val lines = runCatching { newest.readLines(Charsets.UTF_8) }.getOrNull().orEmpty()
        val utcLine = lines.firstOrNull { it.startsWith("UTC: ") }?.removePrefix("UTC: ")?.trim()
            ?: formatUtc(epochMs)
        val excLine = lines.firstOrNull { it.startsWith("Exception: ") }
            ?.removePrefix("Exception: ")
            ?.trim()
            ?.substringAfterLast('.')
            ?.ifBlank { "Exception" }
            ?: "Exception"
        return CrashSummary(
            file = newest,
            timestampMs = epochMs,
            formattedUtcTime = utcLine,
            exceptionSimpleName = excLine
        )
    }

    fun readLastCrashReport(context: Context): String? {
        val dir = crashDir(context.applicationContext)
        val newest = listCrashFiles(dir).firstOrNull() ?: return null
        return runCatching { newest.readText(Charsets.UTF_8) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun clear(context: Context) {
        synchronized(writeLock) {
            val dir = crashDir(context.applicationContext)
            dir.listFiles()?.forEach { f ->
                runCatching { f.delete() }
            }
        }
    }

    private fun recordCrashSync(context: Context, thread: Thread, throwable: Throwable) {
        synchronized(writeLock) {
            val nowMs = System.currentTimeMillis()
            val pid = Process.myPid()
            val dir = crashDir(context)
            if (!dir.exists()) {
                dir.mkdirs()
            }

            val pkgInfo = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0)
            }.getOrNull()
            val versionName = (pkgInfo?.versionName ?: "?")
                .replace("-debug", "", ignoreCase = true)
                .trim()
            @Suppress("DEPRECATION")
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo?.longVersionCode ?: 0L
            } else {
                pkgInfo?.versionCode?.toLong() ?: 0L
            }
            val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "unknown" }
            val utcTime = formatUtc(nowMs)
            val excClass = throwable::class.java.name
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
            val safeMsg = LocalDebugLog.sanitize(rawMsg).take(MAX_MESSAGE_CHARS)
            val rawStack = Log.getStackTraceString(throwable)
            val safeStack = truncateUtf8(LocalDebugLog.sanitize(rawStack), MAX_STACK_BYTES)

            val report = buildString {
                appendLine("Evo Crash Report")
                appendLine("UTC: $utcTime")
                appendLine("App: $versionName ($versionCode)")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) | ABI $primaryAbi")
                appendLine("State: profileId=$lastProfileId tabCount=$lastTabCount incognito=$lastIncognitoActive")
                appendLine("Thread: ${thread.name}")
                appendLine("Exception: $excClass")
                if (safeMsg.isNotBlank()) {
                    appendLine("Message: $safeMsg")
                }
                appendLine("--- Stack Trace ---")
                appendLine(safeStack)
            }

            val outFile = File(dir, "crash_${nowMs}_${pid}.txt")
            FileOutputStream(outFile, false).use { fos ->
                fos.write(report.toByteArray(Charsets.UTF_8))
                fos.flush()
                runCatching { fos.fd.sync() }
            }

            rotateOldFiles(dir)
        }
    }

    private fun rotateOldFiles(dir: File) {
        val files = listCrashFiles(dir)
        if (files.size <= MAX_CRASH_FILES) return
        for (i in MAX_CRASH_FILES until files.size) {
            runCatching { files[i].delete() }
        }
    }

    private fun listCrashFiles(dir: File): List<File> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles { f ->
            f.isFile && f.name.startsWith("crash_") && f.name.endsWith(".txt")
        }?.sortedByDescending { parseTimestampFromName(it.name) ?: it.lastModified() } ?: emptyList()
    }

    private fun parseTimestampFromName(name: String): Long? {
        if (!name.startsWith("crash_")) return null
        val body = name.removePrefix("crash_").substringBefore('_')
        return body.toLongOrNull()
    }

    private fun crashDir(context: Context): File = File(context.filesDir, CRASH_DIR_NAME)

    private fun formatUtc(epochMs: Long): String {
        val df = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return df.format(Date(epochMs))
    }

    private fun truncateUtf8(text: String, maxBytes: Int): String {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return text
        var end = maxBytes
        while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) {
            end--
        }
        return String(bytes, 0, end, Charsets.UTF_8) + "\n...(truncated)"
    }
}
