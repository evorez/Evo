package com.evo.evorez.downloads

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.evo.evorez.FastDownloadEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Keeps active/queued downloads alive in background via a dataSync ForegroundInfo when permitted.
 */
class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        promoteToForeground(1)
        var lastCount = 1
        while (isActive) {
            val items = FastDownloadEngine.getAllItems(applicationContext)
            val activeCount = items.count {
                it.status == FastDownloadEngine.Status.QUEUED ||
                    it.status == FastDownloadEngine.Status.PROBING ||
                    it.status == FastDownloadEngine.Status.DOWNLOADING ||
                    FastDownloadEngine.isWaitingForNetwork(it.id)
            }
            if (activeCount <= 0) {
                return@withContext Result.success()
            }
            if (activeCount != lastCount) {
                lastCount = activeCount
                promoteToForeground(activeCount)
            }
            delay(1000L)
        }
        Result.success()
    }

    private suspend fun promoteToForeground(activeCount: Int) {
        if (!DownloadNotificationHelper.canNotify(applicationContext)) return
        val notif = DownloadNotificationHelper.buildForegroundNotification(applicationContext, activeCount)
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                DownloadNotificationHelper.FOREGROUND_NOTIFICATION_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(DownloadNotificationHelper.FOREGROUND_NOTIFICATION_ID, notif)
        }
        try {
            setForeground(info)
        } catch (_: Exception) {
            // Android 12+ may disallow foreground start if triggered solely from background;
            // download continues cleanly as long as process lives.
        }
    }

    companion object {
        private const val KEY_DOWNLOAD_ID = "download_id"

        fun track(context: Context, downloadId: String) {
            val data = Data.Builder().putString(KEY_DOWNLOAD_ID, downloadId).build()
            val req = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setInputData(data)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork("dl_keepalive_global", ExistingWorkPolicy.KEEP, req)
        }
    }
}
