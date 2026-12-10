package com.evo.evorez.media

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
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
    private var lastServiceUpdateElapsedMs: Long = 0L

    @Volatile
    private var lastServiceSnapshot: Snapshot = Snapshot()

    @Volatile
    private var pausedByTransientFocusLoss: Boolean = false

    @Volatile
    private var pendingToggleBeforePlaying: Boolean? = null

    @Volatile
    private var pendingToggleSource: String? = null

    @Volatile
    private var onPlaybackStateMirrored: ((Snapshot) -> Unit)? = null

    @Volatile
    private var onPlaybackIntent: ((webView: WebView?, expectPlaying: Boolean, source: String) -> Unit)? = null

    fun setUiObserver(observer: ((Snapshot) -> Unit)?) {
        onPlaybackStateMirrored = observer
    }

    fun setPlaybackIntentListener(listener: ((webView: WebView?, expectPlaying: Boolean, source: String) -> Unit)?) {
        onPlaybackIntent = listener
    }

    fun registerActiveMediaTarget(tabId: String, webView: WebView) {
        activeTabId = tabId
        activeWebViewRef = WeakReference(webView)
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
            if (state.hasAnyMedia() && (activeTabId.isBlank() || activeWebViewRef?.get() == null)) {
                activeTabId = tabId
                activeWebViewRef = WeakReference(webView)
            } else {
                return
            }
        }

        if (state.isPlaying) {
            pausedByTransientFocusLoss = false
            activeTabId = tabId
            activeWebViewRef = WeakReference(webView)
        } else if (tabId != activeTabId) {
            return
        } else if (activeWebViewRef?.get() == null) {
            activeWebViewRef = WeakReference(webView)
        }

        val prevSnap = currentSnapshot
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

        if (prevSnap.tabId != tabId || prevSnap.isPlaying != state.isPlaying || prevSnap.isVideo != state.hasVideo) {
            MediaDebugLogger.log(
                appContext,
                "state_transition",
                "fromPlaying=${prevSnap.isPlaying},toPlaying=${state.isPlaying},isVideo=${state.hasVideo},tsMs=${SystemClock.elapsedRealtime()}"
            )
            if (prevSnap.isPlaying && !state.isPlaying) {
                MediaDebugLogger.logPause(
                    appContext,
                    MediaPauseReason.JS_PAUSE,
                    "tabIdMatch=${prevSnap.tabId == tabId},tsMs=${SystemClock.elapsedRealtime()}"
                )
            }
        }
        val toggleBefore = pendingToggleBeforePlaying
        if (toggleBefore != null && state.isPlaying != toggleBefore) {
            val src = pendingToggleSource ?: "user_toggle"
            pendingToggleBeforePlaying = null
            pendingToggleSource = null
            MediaDebugLogger.log(
                appContext,
                "toggle_play_pause_after",
                "source=$src,before=$toggleBefore,after=${state.isPlaying},tsMs=${SystemClock.elapsedRealtime()}"
            )
        }

        if (!prefs.backgroundAudioEnabled) {
            if (serviceStarted) {
                stopServiceOnly(appContext)
            }
            return
        }

        val nowMs = SystemClock.elapsedRealtime()
        val lastSvc = lastServiceSnapshot
        val semanticChanged = !serviceStarted ||
            lastSvc.tabId != snap.tabId ||
            lastSvc.isPlaying != snap.isPlaying ||
            lastSvc.isVideo != snap.isVideo ||
            lastSvc.isIncognito != snap.isIncognito ||
            lastSvc.title != snap.title ||
            lastSvc.host != snap.host ||
            kotlin.math.abs(lastSvc.durationSec - snap.durationSec) > 1.0f ||
            kotlin.math.abs(lastSvc.positionSec - snap.positionSec) > 5.0f ||
            (nowMs - lastServiceUpdateElapsedMs) >= 15_000L

        if (!semanticChanged) {
            return
        }

        if (state.isPlaying) {
            if (appInForeground || serviceStarted) {
                lastServiceUpdateElapsedMs = nowMs
                lastServiceSnapshot = snap
                startOrUpdateService(appContext, MediaPlaybackService.CMD_UPDATE)
            }
        } else if (serviceStarted) {
            lastServiceUpdateElapsedMs = nowMs
            lastServiceSnapshot = snap
            startOrUpdateService(appContext, MediaPlaybackService.CMD_UPDATE)
        }
    }

    fun togglePlayPause(context: Context, source: String = "user_toggle") {
        val appContext = context.applicationContext
        val wv = activeWebViewRef?.get()
        if (wv == null) {
            stopAndClose(appContext, reason = MediaPauseReason.SERVICE_STOP, detail = "source=$source")
            return
        }
        pausedByTransientFocusLoss = false
        val beforePlaying = currentSnapshot.isPlaying
        val targetPlaying = !beforePlaying
        pendingToggleBeforePlaying = beforePlaying
        pendingToggleSource = source
        MediaDebugLogger.log(
            appContext,
            "toggle_play_pause",
            "source=$source,before=$beforePlaying,tsMs=${SystemClock.elapsedRealtime()}"
        )
        onPlaybackIntent?.invoke(wv, targetPlaying, source)
        VideoJsBridge.togglePlayPause(wv, caller = "MediaPlaybackCoordinator.$source")
    }

    fun play(context: Context) {
        val wv = activeWebViewRef?.get() ?: return
        pausedByTransientFocusLoss = false
        MediaDebugLogger.log(
            context.applicationContext,
            "play",
            "before=${currentSnapshot.isPlaying},tsMs=${SystemClock.elapsedRealtime()}"
        )
        onPlaybackIntent?.invoke(wv, true, "media_session")
        VideoJsBridge.play(wv)
    }

    fun pause(
        context: Context,
        fromTransientFocusLoss: Boolean = false,
        reason: MediaPauseReason = MediaPauseReason.USER,
        detail: String = ""
    ) {
        val appContext = context.applicationContext
        val wv = activeWebViewRef?.get() ?: return
        if (fromTransientFocusLoss) {
            if (currentSnapshot.isPlaying) {
                pausedByTransientFocusLoss = true
            }
        } else {
            pausedByTransientFocusLoss = false
        }
        MediaDebugLogger.logPause(
            appContext,
            reason,
            "transient=$fromTransientFocusLoss,wasPlaying=${currentSnapshot.isPlaying},tsMs=${SystemClock.elapsedRealtime()}${if (detail.isBlank()) "" else ",$detail"}"
        )
        onPlaybackIntent?.invoke(wv, false, reason.name)
        VideoJsBridge.pauseAll(wv, caller = "MediaPlaybackCoordinator.pause.${reason.name}")
        currentSnapshot = currentSnapshot.copy(isPlaying = false)
        onPlaybackStateMirrored?.invoke(currentSnapshot)
        if (serviceStarted) {
            startOrUpdateService(appContext, MediaPlaybackService.CMD_UPDATE)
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

    fun stopAndClose(
        context: Context,
        reason: MediaPauseReason = MediaPauseReason.SERVICE_STOP,
        detail: String = ""
    ) {
        val appContext = context.applicationContext
        val wasPlaying = currentSnapshot.isPlaying
        val hadActive = activeTabId.isNotBlank() || serviceStarted
        if (hadActive || wasPlaying) {
            MediaDebugLogger.logPause(
                appContext,
                reason,
                "stopAndClose=true,wasPlaying=$wasPlaying,tsMs=${SystemClock.elapsedRealtime()}${if (detail.isBlank()) "" else ",$detail"}"
            )
        }
        pausedByTransientFocusLoss = false
        pendingToggleBeforePlaying = null
        pendingToggleSource = null
        activeWebViewRef?.get()?.let { wv ->
            VideoJsBridge.setVolumeMultiplier(wv, 1.0f)
            VideoJsBridge.pauseAll(wv, caller = "MediaPlaybackCoordinator.stopAndClose.${reason.name}")
        }
        activeTabId = ""
        activeWebViewRef = null
        currentSnapshot = Snapshot()
        onPlaybackStateMirrored?.invoke(currentSnapshot)
        stopServiceOnly(appContext)
    }

    fun onTabClosed(context: Context, tabId: String) {
        if (tabId == activeTabId) {
            stopAndClose(context, reason = MediaPauseReason.USER, detail = "tab_closed")
        }
    }

    fun onIncognitoClosed(context: Context) {
        if (currentSnapshot.isIncognito) {
            stopAndClose(context, reason = MediaPauseReason.USER, detail = "incognito_closed")
        }
    }

    fun onActivityFinishing(context: Context) {
        stopAndClose(context, reason = MediaPauseReason.SERVICE_STOP, detail = "activity_finishing")
    }

    internal fun markServiceStopped() {
        serviceStarted = false
        lastServiceUpdateElapsedMs = 0L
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
        lastServiceUpdateElapsedMs = 0L
        try {
            appContext.stopService(Intent(appContext, MediaPlaybackService::class.java))
            if (wasStarted) {
                MediaDebugLogger.log(appContext, "stop_service_requested")
            }
        } catch (_: Throwable) {
        }
    }
}
