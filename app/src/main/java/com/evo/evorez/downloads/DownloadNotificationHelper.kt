package com.evo.evorez.downloads

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.evo.evorez.BrowserActivity
import com.evo.evorez.FastDownloadEngine
import com.evo.evorez.R
import java.util.concurrent.ConcurrentHashMap

object DownloadNotificationHelper {

    private const val CHANNEL_ID = "evo_downloads_channel"
    private const val CHANNEL_NAME = "Evo Downloads"
    private const val GROUP_KEY = "evo_downloads_group"
    const val SUMMARY_NOTIFICATION_ID = 9001
    const val FOREGROUND_NOTIFICATION_ID = 9002

    private val activeNotifIds = ConcurrentHashMap.newKeySet<String>()

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Download progress and completion status"
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    private fun actionPendingIntent(context: Context, action: String, downloadId: String, reqOffset: Int): PendingIntent {
        val intent = Intent(context, DownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(DownloadActionReceiver.EXTRA_DOWNLOAD_ID, downloadId)
        }
        return PendingIntent.getBroadcast(
            context,
            downloadId.hashCode() + reqOffset,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildForegroundNotification(context: Context, activeCount: Int): Notification {
        ensureChannel(context)
        val openIntent = Intent(context, BrowserActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            FOREGROUND_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val subtitle = if (activeCount <= 1) {
            "Downloading file in background"
        } else {
            "Downloading $activeCount files in background"
        }
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_evo)
            .setContentTitle("Evo Downloads")
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setGroup(GROUP_KEY)
            .setContentIntent(pi)
            .build()
    }

    fun updateProgress(context: Context, item: FastDownloadEngine.DownloadItem) {
        if (!canNotify(context)) return
        ensureChannel(context)
        activeNotifIds.add(item.id)

        val openIntent = Intent(context, BrowserActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            item.id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isPaused = item.status == FastDownloadEngine.Status.PAUSED
        val isQueued = item.status == FastDownloadEngine.Status.QUEUED
        val indeterminate = !isPaused && (isQueued || item.status == FastDownloadEngine.Status.PROBING || item.totalBytes <= 0L)
        val progress = if (item.totalBytes > 0L) {
            ((item.downloadedBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
        } else {
            0
        }

        val speedStr = when {
            isPaused && item.errorMessage.isNotBlank() -> item.errorMessage
            isPaused -> "Paused"
            isQueued -> "Queued"
            item.speedBytesPerSec > 0L -> "${Formatter.formatShortFileSize(context, item.speedBytesPerSec)}/s"
            item.errorMessage.isNotBlank() -> item.errorMessage
            else -> "Connecting…"
        }
        val sizeStr = if (item.totalBytes > 0L) {
            "${Formatter.formatShortFileSize(context, item.downloadedBytes)} / ${Formatter.formatShortFileSize(context, item.totalBytes)}"
        } else {
            Formatter.formatShortFileSize(context, item.downloadedBytes)
        }
        // M5 — real ETA from measured speed; omitted when unknown.
        val etaStr = item.etaSeconds?.let { eta ->
            when {
                eta >= 3600 -> "${eta / 3600}h ${(eta % 3600) / 60}m"
                eta >= 60 -> "${eta / 60}m ${eta % 60}s"
                else -> "${eta}s"
            }
        }?.let { " • $it left" } ?: ""

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_evo)
            .setContentTitle(item.fileName)
            .setContentText("$sizeStr • $speedStr (${item.threadsUsed}x)$etaStr")
            .setOngoing(!isPaused)
            .setOnlyAlertOnce(true)
            .setGroup(GROUP_KEY)
            .setProgress(100, progress, indeterminate)
            .setContentIntent(pi)

        if (isPaused) {
            builder.addAction(
                0,
                "Resume",
                actionPendingIntent(context, DownloadActionReceiver.ACTION_RESUME, item.id, 1)
            )
        } else {
            builder.addAction(
                0,
                "Pause",
                actionPendingIntent(context, DownloadActionReceiver.ACTION_PAUSE, item.id, 2)
            )
        }
        builder.addAction(
            0,
            "Cancel",
            actionPendingIntent(context, DownloadActionReceiver.ACTION_CANCEL, item.id, 3)
        )

        try {
            NotificationManagerCompat.from(context).notify(item.id.hashCode(), builder.build())
            updateSummaryIfNeeded(context)
        } catch (_: SecurityException) {
        }
    }

    fun showCompleted(context: Context, item: FastDownloadEngine.DownloadItem) {
        if (!canNotify(context)) return
        ensureChannel(context)
        activeNotifIds.remove(item.id)

        val tapIntent = if (FastDownloadEngine.isApkDownload(item)) {
            Intent(context, BrowserActivity::class.java).apply {
                action = BrowserActivity.ACTION_INSTALL_DOWNLOADED_APK
                putExtra(BrowserActivity.EXTRA_DOWNLOAD_ID, item.id)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        } else if (item.contentUri.isNotBlank()) {
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(item.contentUri), item.mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(context, BrowserActivity::class.java)
        }
        val pi = PendingIntent.getActivity(
            context,
            item.id.hashCode(),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val sizeStr = if (item.totalBytes > 0L) {
            Formatter.formatShortFileSize(context, item.totalBytes)
        } else {
            "Done"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_evo)
            .setContentTitle(item.fileName)
            .setContentText("Download complete • $sizeStr")
            .setAutoCancel(true)
            .setGroup(GROUP_KEY)
            .setContentIntent(pi)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(item.id.hashCode(), notification)
            updateSummaryIfNeeded(context)
        } catch (_: SecurityException) {
        }
    }

    fun showFailed(context: Context, item: FastDownloadEngine.DownloadItem) {
        if (!canNotify(context)) return
        ensureChannel(context)
        activeNotifIds.remove(item.id)

        val openIntent = Intent(context, BrowserActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            item.id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_evo)
            .setContentTitle(item.fileName)
            .setContentText("Download failed: ${item.errorMessage.ifBlank { "Network error" }}")
            .setAutoCancel(true)
            .setGroup(GROUP_KEY)
            .setContentIntent(pi)
            .addAction(
                0,
                "Retry",
                actionPendingIntent(context, DownloadActionReceiver.ACTION_RETRY, item.id, 4)
            )
            .build()

        try {
            NotificationManagerCompat.from(context).notify(item.id.hashCode(), notification)
            updateSummaryIfNeeded(context)
        } catch (_: SecurityException) {
        }
    }

    fun cancelNotification(context: Context, id: String) {
        activeNotifIds.remove(id)
        try {
            NotificationManagerCompat.from(context).cancel(id.hashCode())
            updateSummaryIfNeeded(context)
        } catch (_: Exception) {
        }
    }

    private fun updateSummaryIfNeeded(context: Context) {
        val mgr = NotificationManagerCompat.from(context)
        if (activeNotifIds.size >= 2) {
            val summary = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notif_evo)
                .setContentTitle("Evo Downloads")
                .setContentText("${activeNotifIds.size} downloads in progress")
                .setGroup(GROUP_KEY)
                .setGroupSummary(true)
                .setOnlyAlertOnce(true)
                .build()
            try {
                mgr.notify(SUMMARY_NOTIFICATION_ID, summary)
            } catch (_: SecurityException) {
            }
        } else {
            try {
                mgr.cancel(SUMMARY_NOTIFICATION_ID)
            } catch (_: Exception) {
            }
        }
    }
}
