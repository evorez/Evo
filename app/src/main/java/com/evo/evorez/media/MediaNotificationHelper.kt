package com.evo.evorez.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.session.MediaSession
import android.os.Build
import com.evo.evorez.BrowserActivity
import com.evo.evorez.R

object MediaNotificationHelper {

    const val CHANNEL_ID = "evo_media_playback_channel"
    private const val CHANNEL_NAME = "Evo Media Playback"
    const val NOTIFICATION_ID = 9101

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Background audio and video playback controls"
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun actionPendingIntent(context: Context, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, MediaActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildNotification(
        context: Context,
        sessionToken: MediaSession.Token,
        title: String,
        subtitle: String,
        isPlaying: Boolean,
        isIncognito: Boolean
    ): Notification {
        ensureChannel(context)

        val contentIntent = PendingIntent.getActivity(
            context,
            9100,
            Intent(context, BrowserActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val safeTitle = if (isIncognito) {
            context.getString(R.string.media_notif_incognito_title)
        } else {
            title.trim().ifBlank { context.getString(R.string.media_notif_default_title) }
        }
        val safeSubtitle = if (isIncognito) {
            context.getString(R.string.media_notif_incognito_subtitle)
        } else {
            subtitle.trim().ifBlank { context.getString(R.string.app_name) }
        }

        val toggleIcon = Icon.createWithResource(
            context,
            if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        )
        val toggleLabel = if (isPlaying) "Pause" else "Play"
        val toggleAction = Notification.Action.Builder(
            toggleIcon,
            toggleLabel,
            actionPendingIntent(context, MediaActionReceiver.ACTION_TOGGLE_PLAY_PAUSE, 9110)
        ).build()

        val closeAction = Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_close),
            "Close",
            actionPendingIntent(context, MediaActionReceiver.ACTION_CLOSE, 9111)
        ).build()

        val mediaStyle = Notification.MediaStyle()
            .setMediaSession(sessionToken)
            .setShowActionsInCompactView(0, 1)

        return Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_evo)
            .setContentTitle(safeTitle)
            .setContentText(safeSubtitle)
            .setContentIntent(contentIntent)
            .setVisibility(
                if (isIncognito) Notification.VISIBILITY_SECRET else Notification.VISIBILITY_PUBLIC
            )
            .setOnlyAlertOnce(true)
            .setOngoing(isPlaying)
            .setShowWhen(false)
            .addAction(toggleAction)
            .addAction(closeAction)
            .setStyle(mediaStyle)
            .build()
    }
}
