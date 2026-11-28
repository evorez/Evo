package com.evo.evorez.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class MediaActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val appContext = context.applicationContext
        when (intent?.action) {
            ACTION_TOGGLE_PLAY_PAUSE, ACTION_PIP_TOGGLE -> {
                MediaPlaybackCoordinator.togglePlayPause(appContext)
            }
            ACTION_CLOSE -> {
                MediaPlaybackCoordinator.stopAndClose(appContext)
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.evo.evorez.media.ACTION_TOGGLE_PLAY_PAUSE"
        const val ACTION_PIP_TOGGLE = "com.evo.evorez.media.ACTION_PIP_TOGGLE"
        const val ACTION_CLOSE = "com.evo.evorez.media.ACTION_CLOSE"
    }
}
