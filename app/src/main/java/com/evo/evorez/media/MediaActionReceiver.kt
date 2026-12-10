package com.evo.evorez.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class MediaActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val appContext = context.applicationContext
        when (intent?.action) {
            ACTION_TOGGLE_PLAY_PAUSE -> {
                MediaPlaybackCoordinator.togglePlayPause(appContext, source = "user_toggle")
            }
            ACTION_PIP_REWIND -> {
                val interval = MediaSettingsRepository.fromContext(appContext).seekIntervalSeconds
                MediaPlaybackCoordinator.seekBy(appContext, -interval.toFloat())
            }
            ACTION_PIP_FAST_FORWARD -> {
                val interval = MediaSettingsRepository.fromContext(appContext).seekIntervalSeconds
                MediaPlaybackCoordinator.seekBy(appContext, interval.toFloat())
            }
            ACTION_CLOSE -> {
                MediaPlaybackCoordinator.stopAndClose(appContext, reason = MediaPauseReason.USER, detail = "notification_close")
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.evo.evorez.media.ACTION_TOGGLE_PLAY_PAUSE"
        const val ACTION_PIP_REWIND = "com.evo.evorez.media.ACTION_PIP_REWIND"
        const val ACTION_PIP_FAST_FORWARD = "com.evo.evorez.media.ACTION_PIP_FAST_FORWARD"
        const val ACTION_CLOSE = "com.evo.evorez.media.ACTION_CLOSE"
    }
}
