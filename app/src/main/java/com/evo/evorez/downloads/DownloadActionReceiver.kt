package com.evo.evorez.downloads

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.evo.evorez.FastDownloadEngine

class DownloadActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val downloadId = intent.getStringExtra(EXTRA_DOWNLOAD_ID)?.takeIf { it.isNotBlank() } ?: return
        when (action) {
            ACTION_PAUSE -> FastDownloadEngine.pause(context.applicationContext, downloadId)
            ACTION_RESUME, ACTION_RETRY -> FastDownloadEngine.resume(context.applicationContext, downloadId)
            ACTION_CANCEL -> FastDownloadEngine.cancel(context.applicationContext, downloadId)
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.evo.evorez.downloads.ACTION_PAUSE"
        const val ACTION_RESUME = "com.evo.evorez.downloads.ACTION_RESUME"
        const val ACTION_CANCEL = "com.evo.evorez.downloads.ACTION_CANCEL"
        const val ACTION_RETRY = "com.evo.evorez.downloads.ACTION_RETRY"
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"
    }
}
