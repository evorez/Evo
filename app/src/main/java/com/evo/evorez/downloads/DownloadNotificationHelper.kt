package com.evo.evorez.downloads

import android.Manifest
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

object DownloadNotificationHelper {

    private const val CHANNEL_ID = "evo_downloads_channel"
    private const val CHANNEL_NAME = "Evo Downloads"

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

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    fun updateProgress(context: Context, item: FastDownloadEngine.DownloadItem) {
        if (!canNotify(context)) return
        ensureChannel(context)

        val openIntent = Intent(context, BrowserActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            item.id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val indeterminate = item.totalBytes <= 0L
        val progress = if (!indeterminate && item.totalBytes > 0L) {
            ((item.downloadedBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
        } else {
            0
        }

        val speedStr = if (item.speedBytesPerSec > 0L) {
            "${Formatter.formatShortFileSize(context, item.speedBytesPerSec)}/s"
        } else {
            "Connecting…"
        }
        val sizeStr = if (item.totalBytes > 0L) {
            "${Formatter.formatShortFileSize(context, item.downloadedBytes)} / ${Formatter.formatShortFileSize(context, item.totalBytes)}"
        } else {
            Formatter.formatShortFileSize(context, item.downloadedBytes)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(item.fileName)
            .setContentText("$sizeStr • $speedStr (${item.threadsUsed}x)")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .setContentIntent(pi)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(item.id.hashCode(), notification)
        } catch (_: SecurityException) {
        }
    }

    fun showCompleted(context: Context, item: FastDownloadEngine.DownloadItem) {
        if (!canNotify(context)) return
        ensureChannel(context)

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
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(item.fileName)
            .setContentText("Download complete • $sizeStr")
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(item.id.hashCode(), notification)
        } catch (_: SecurityException) {
        }
    }

    fun showFailed(context: Context, item: FastDownloadEngine.DownloadItem) {
        if (!canNotify(context)) return
        ensureChannel(context)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(item.fileName)
            .setContentText("Download failed: ${item.errorMessage.ifBlank { "Network error" }}")
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(item.id.hashCode(), notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancelNotification(context: Context, id: String) {
        try {
            NotificationManagerCompat.from(context).cancel(id.hashCode())
        } catch (_: Exception) {
        }
    }
}
