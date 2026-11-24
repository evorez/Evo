package com.arenalauncher.app.downloads

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.arenalauncher.app.FastDownloadEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Keeps large multi-part downloads alive in background via WorkManager.
 */
class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val downloadId = inputData.getString(KEY_DOWNLOAD_ID) ?: return@withContext Result.success()
        var waitTicks = 0
        while (waitTicks < 7200) {
            val item = FastDownloadEngine.getItems(applicationContext).firstOrNull { it.id == downloadId }
                ?: return@withContext Result.success()
            when (item.status) {
                FastDownloadEngine.Status.COMPLETED,
                FastDownloadEngine.Status.CANCELED,
                FastDownloadEngine.Status.FAILED,
                FastDownloadEngine.Status.PAUSED -> return@withContext Result.success()
                else -> {
                    delay(1000L)
                    waitTicks++
                }
            }
        }
        Result.success()
    }

    companion object {
        private const val KEY_DOWNLOAD_ID = "download_id"

        fun track(context: Context, downloadId: String) {
            val data = Data.Builder().putString(KEY_DOWNLOAD_ID, downloadId).build()
            val req = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setInputData(data)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork("dl_keepalive_$downloadId", ExistingWorkPolicy.REPLACE, req)
        }
    }
}
