package com.evo.evorez.media

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.webkit.WebView
import com.evo.evorez.PrefsManager
import com.evo.evorez.video.VideoJsBridge
import java.lang.ref.WeakReference

/**
 * Coordinates HTML5 media state across BrowserActivity tabs and MediaPlaybackService.
 * Only starts the foreground service when media is actually playing and the setting is enabled.
 */
object MediaPlaybackCoordinator {

    data class Snapshot(
        val tabId: String = "",
        val title: String = "",
        val host: String = "",
        val isIncognito: Boolean = false,
        val isPlaying: Boolean = false,
        val isVideo: Boolean = false,
        val durationSec: Float = 0f,
        val positionSec: Float = 0f
    )

    @Volatile
    private var activeTabId: String = ""

    @Volatile
    private var activeWebViewRef: WeakReference<WebView>? = null

    @Volatile
    private var currentSnapshot: Snapshot = Snapshot()

    @Volatile
    private var appInForeground: Boolean = true

    @Volatile
    private var serviceStarted: Boolean = false

    @Volatile
    private var pausedByTransientFocusLoss: Boolean = false

    @Volatile
    private var onPlaybackStateMirrored: ((Snapshot) -> Unit)? = null

    fun setUiObserver(observer: ((Snapshot) -> Unit)?) {
        onPlaybackStateMirrored = observer
    }

    fun getSnapshot(): Snapshot = currentSnapshot

    fun getActiveWebView(): WebView? = activeWebViewRef?.get()

    fun setAppForeground(context: Context, inForeground: Boolean) {
        appInForeground = inForeground
        val prefs = PrefsManager(context.applicationContext)
        if (!inForeground && !prefs.backgroundAudioEnabled && serviceStarted) {
            stopServiceOnly(context.applicationContext)
        }
    }

    fun onTabMediaStateChanged(
        context: Context,
        tabId: String,
        webView: WebView,
        pageTitle: String,
        pageHost: String,
        isIncognito: Boolean,
        state: VideoJsBridge.PlaybackState
    ) {
        val appContext = context.applicationContext
        val prefs = PrefsManager(appContext)

        if (!state.isPlaying && tabId != activeTabId) {
            return
        }

        if (state.isPlaying) {
            pausedByTransientFocusLoss = false
            activeTabId = tabId
            activeWebViewRef = WeakReference(webView)
        } else if (tabId != activeTabId) {
            return
        }

        val resolvedTitle = state.mediaTitle.takeIf { it.isNotBlank() } ?: pageTitle
        val snap = Snapshot(
            tabId = tabId,
            title = resolvedTitle,
            host = pageHost,
            isIncognito = isIncognito,
            isPlaying = state.isPlaying,
            isVideo = state.hasVideo,
            durationSec = state.durationSec,
            positionSec = state.currentTimeSec
        )
        currentSnapshot = snap
        onPlaybackStateMirrored?.invoke(snap)

        if (!prefs.backgroundAudioEnabled) {
            if (serviceStarted) {
                stopServiceOnly(appContext)
            }
            return
        }

        if (state.isPlaying) {
            if (appInForeground || serviceStarted) {
                startOrUpdateService(appContext, MediaPlaybackService.CMD_UPDATE)
            }
        } else if (serviceStarted) {
            startOrUpdateService(appContext, MediaPlaybackService.CMD_UPDATE)
        }
    }

    fun togglePlayPause(context: Context) {
        val wv = activeWebViewRef?.get()
        if (wv == null) {
            stopAndClose(context)
            return
        }
        pausedByTransientFocusLoss = false
        VideoJsBridge.togglePlayPause(wv) { nowPlaying ->
            currentSnapshot = currentSnapshot.copy(isPlaying = nowPlaying)
            onPlaybackStateMirrored?.invoke(currentSnapshot)
            if (serviceStarted) {
                startOrUpdateService(context.applicationContext, MediaPlaybackService.CMD_UPDATE)
            }
        }
    }

    fun play(context: Context) {
        val wv = activeWebViewRef?.get() ?: return
        pausedByTransientFocusLoss = false
        VideoJsBridge.play(wv)
        currentSnapshot = currentSnapshot.copy(isPlaying = true)
        onPlaybackStateMirrored?.invoke(currentSnapshot)
        if (serviceStarted) {
            startOrUpdateService(context.applicationContext, MediaPlaybackService.CMD_UPDATE)
        }
    }

    fun pause(context: Context, fromTransientFocusLoss: Boolean = false) {
        val wv = activeWebViewRef?.get() ?: return
        if (fromTransientFocusLoss) {
            if (currentSnapshot.isPlaying) {
                pausedByTransientFocusLoss = true
            }
        } else {
            pausedByTransientFocusLoss = false
        }
        VideoJsBridge.pauseAll(wv)
        currentSnapshot = currentSnapshot.copy(isPlaying = false)
        onPlaybackStateMirrored?.invoke(currentSnapshot)
        if (serviceStarted) {
            startOrUpdateService(context.applicationContext, MediaPlaybackService.CMD_UPDATE)
        }
    }

    fun onAudioFocusRegained(context: Context) {
        val wv = activeWebViewRef?.get() ?: return
        VideoJsBridge.setVolumeMultiplier(wv, 1.0f)
        if (pausedByTransientFocusLoss) {
            pausedByTransientFocusLoss = false
            play(context)
        }
    }

    fun setDucking(ducked: Boolean) {
        val wv = activeWebViewRef?.get() ?: return
        VideoJsBridge.setVolumeMultiplier(wv, if (ducked) 0.25f else 1.0f)
    }

    fun stopAndClose(context: Context) {
        pausedByTransientFocusLoss = false
        activeWebViewRef?.get()?.let { wv ->
            VideoJsBridge.setVolumeMultiplier(wv, 1.0f)
            VideoJsBridge.pauseAll(wv)
        }
        activeTabId = ""
        activeWebViewRef = null
        currentSnapshot = Snapshot()
        onPlaybackStateMirrored?.invoke(currentSnapshot)
        stopServiceOnly(context.applicationContext)
    }

    fun onTabClosed(context: Context, tabId: String) {
        if (tabId == activeTabId) {
            stopAndClose(context)
        }
    }

    fun onIncognitoClosed(context: Context) {
        if (currentSnapshot.isIncognito) {
            stopAndClose(context)
        }
    }

    fun onActivityFinishing(context: Context) {
        stopAndClose(context)
    }

    internal fun markServiceStopped() {
        serviceStarted = false
    }

    private fun startOrUpdateService(appContext: Context, command: String) {
        val intent = Intent(appContext, MediaPlaybackService::class.java).apply {
            action = command
        }
        try {
            if (!serviceStarted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(intent)
            } else {
                appContext.startService(intent)
            }
            serviceStarted = true
        } catch (e: SecurityException) {
            serviceStarted = false
            MediaDebugLogger.log(appContext, "start_service_error", "SecurityException")
        } catch (e: IllegalStateException) {
            serviceStarted = false
            val kind = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            ) {
                "ForegroundServiceStartNotAllowedException"
            } else {
                "IllegalStateException"
            }
            MediaDebugLogger.log(appContext, "start_service_error", kind)
        } catch (t: Throwable) {
            serviceStarted = false
            MediaDebugLogger.log(appContext, "start_service_error", t.javaClass.simpleName)
        }
    }

    private fun stopServiceOnly(appContext: Context) {
        val wasStarted = serviceStarted
        serviceStarted = false
        try {
            appContext.stopService(Intent(appContext, MediaPlaybackService::class.java))
            if (wasStarted) {
                MediaDebugLogger.log(appContext, "stop_service_requested")
            }
        } catch (_: Throwable) {
        }
    }
}
