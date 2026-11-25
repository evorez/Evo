package com.evo.evorez.adblock

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.evo.evorez.AdBlockEngine
import com.evo.evorez.PrefsManager
import com.evo.evorez.net.SecureDnsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Weekly WorkManager job that updates dynamic EasyList / EasyPrivacy host rules
 * locally into filesDir/adblock_dynamic_hosts.txt with zero telemetry.
 */
class AdBlockUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val collected = LinkedHashSet<String>(16_000)
        val sources = listOf(
            "https://v.firebog.net/hosts/Easylist.txt",
            "https://v.firebog.net/hosts/Easyprivacy.txt",
            "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=nohtml&showintro=0&mimetype=plaintext"
        )

        var anySuccess = false
        for (src in sources) {
            try {
                val conn = SecureDnsEngine.openConnection(src, applicationContext).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)")
                }
                if (conn.responseCode in 200..299) {
                    anySuccess = true
                    conn.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { raw ->
                            if (collected.size >= 45_000) return@forEach
                            val line = raw.trim().lowercase(Locale.US)
                            if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) return@forEach
                            val host = when {
                                line.startsWith("0.0.0.0 ") -> line.removePrefix("0.0.0.0 ").substringBefore(" ").trim()
                                line.startsWith("127.0.0.1 ") -> line.removePrefix("127.0.0.1 ").substringBefore(" ").trim()
                                line.startsWith("||") && line.endsWith("^") -> line.removePrefix("||").removeSuffix("^")
                                !line.contains("/") && !line.contains(" ") && line.contains(".") -> line
                                else -> ""
                            }
                            if (host.isNotEmpty() && host != "localhost" && !host.contains("*")) {
                                collected.add(host)
                            }
                        }
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
            }
        }

        if (anySuccess && collected.isNotEmpty()) {
            try {
                val outFile = File(applicationContext.filesDir, "adblock_dynamic_hosts.txt")
                outFile.writeText(collected.joinToString("\n"))
                PrefsManager(applicationContext).lastFilterUpdateAt = System.currentTimeMillis()
                AdBlockEngine.reloadDynamicHosts(applicationContext)
                return@withContext Result.success()
            } catch (_: Exception) {
                return@withContext Result.retry()
            }
        }

        return@withContext if (runAttemptCount < 2) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_WEEKLY_WORK = "evo_adblock_weekly_update"
        private const val UNIQUE_NOW_WORK = "evo_adblock_manual_update"

        fun scheduleWeekly(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<AdBlockUpdateWorker>(7, TimeUnit.DAYS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WEEKLY_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun runNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<AdBlockUpdateWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_NOW_WORK,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
