package com.evo.evorez.media

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.PictureInPictureUiState
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Rational
import android.view.View
import android.webkit.WebView
import androidx.core.content.ContextCompat
import com.evo.evorez.R
import com.evo.evorez.video.VideoJsBridge

/**
 * Coordinates Android native Picture-in-Picture (API 26+, Auto-Enter API 31+),
 * RemoteActions, fullscreen restoration, screen-lock handling, and WebView visibility.
 *
 * Video-only guarantee:
 * PiP entry is strictly gated on a mounted HTML5 fullscreen custom video View
 * (`WebChromeClient.onShowCustomView` -> `fullscreenVideoContainer`), preventing the
 * underlying webpage, headers, URL bars, or recommendations from rendering in PiP.
 */
class PipController(
    private val host: Host,
    private val settings: MediaSettingsRepository
) {

    interface Host {
        val activity: Activity
        fun activeTabId(): String?
        fun activeTabHost(): String?
        fun activeTabUrl(): String?
        fun activeTabIsHome(): Boolean
        fun activeTabIsIncognito(): Boolean
        fun activeWebView(): WebView?
        fun tabForId(tabId: String): Pair<WebView?, String?>?
        fun customVideoView(): View?
        fun customVideoOwnerTabId(): String?
        fun fullscreenContainer(): View
        fun switchToTabById(tabId: String)
        fun exitFullscreenVideo()
        fun onPipUiChanged(active: Boolean, presentation: PipSessionManager.PipPresentation)
        fun syncRendererPriorities()
        fun onPipBlockedMessage(message: String)
    }

    private data class PipParamsSignature(
        val isPlaying: Boolean,
        val isSeekable: Boolean,
        val seekIntervalSec: Int,
        val autoEnterEnabled: Boolean,
        val aspectNum: Int,
        val aspectDen: Int,
        val rectLeft: Int,
        val rectTop: Int,
        val rectRight: Int,
        val rectBottom: Int
    )

    val sessionManager = PipSessionManager()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingManualPipTabId: String? = null
    private var screenReceiverRegistered = false
    private var lastAppliedSignature: PipParamsSignature? = null

    private val pendingFullscreenTimeoutRunnable = Runnable {
        val tabId = pendingManualPipTabId ?: return@Runnable
        pendingManualPipTabId = null
        if (host.activity.isFinishing || host.activity.isDestroyed) return@Runnable
        if (host.activeTabId() != tabId) return@Runnable
        if (host.customVideoView() != null) {
            enterPipForFullscreen(tabId)
        } else {
            MediaDiagnostics.record("pip_manual", "fullscreen_promotion_timeout")
            host.onPipBlockedMessage(host.activity.getString(R.string.pip_fullscreen_required))
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val now = SystemClock.elapsedRealtime()
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    sessionManager.onScreenOff(now)
                    MediaDiagnostics.record("pip_screen", "screen_off state=${sessionManager.current().state}")
                }
                Intent.ACTION_USER_PRESENT -> {
                    sessionManager.onScreenUnlocked(now)
                    MediaDiagnostics.record("pip_screen", "user_present state=${sessionManager.current().state}")
                    syncAutoEnterParams()
                }
            }
        }
    }

    fun registerLifecycleReceivers() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        try {
            ContextCompat.registerReceiver(
                host.activity,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenReceiverRegistered = true
        } catch (_: Throwable) {
            screenReceiverRegistered = false
        }
    }

    fun unregisterLifecycleReceivers() {
        mainHandler.removeCallbacks(pendingFullscreenTimeoutRunnable)
        pendingManualPipTabId = null
        lastAppliedSignature = null
        if (!screenReceiverRegistered) return
        try {
            host.activity.unregisterReceiver(screenReceiver)
        } catch (_: Throwable) {
        }
        screenReceiverRegistered = false
    }

    fun isPipActive(): Boolean = sessionManager.isActive()

    fun isPipActiveOrEntering(): Boolean = sessionManager.isActiveOrEntering()

    fun isOwnerWebView(webView: WebView?): Boolean {
        if (webView == null) return false
        val ownerTabId = sessionManager.current().owner?.tabId ?: return false
        return host.tabForId(ownerTabId)?.first === webView
    }

    fun isManualPipButtonAvailableForActiveTab(): Boolean {
        if (!settings.isManualPipButtonEffective()) return false
        if (host.activeTabIsHome()) return false
        if (!MediaDiagnostics.inspectCapabilities(host.activity).hasPipFeature) return false
        val tabHost = host.activeTabHost()
        if (!settings.isPipAllowedForHost(tabHost)) return false
        if (host.customVideoView() != null) return true
        val wv = host.activeWebView() ?: return false
        val st = VideoJsBridge.getCachedPlaybackState(wv)
        return st.hasVideo && (st.isPlaying || st.isVideoActive)
    }

    fun onMediaStateUpdated(tabId: String, webView: WebView, state: VideoJsBridge.PlaybackState) {
        val ownerId = sessionManager.current().owner?.tabId
        if (ownerId == tabId || (ownerId == null && tabId == host.activeTabId())) {
            sessionManager.onPlaybackStateUpdated(state.isPlaying)
        }
        if (sessionManager.isActive() && ownerId == tabId) {
            updateActivePipParams(webView, state)
        } else if (tabId == host.activeTabId() || ownerId == tabId) {
            syncAutoEnterParams()
        }
    }

    fun onUserPlayPauseIntent(expectPlaying: Boolean) {
        sessionManager.onUserPlayPauseCommand(expectPlaying)
        if (sessionManager.isActive()) {
            val ownerId = sessionManager.current().owner?.tabId ?: return
            val wv = host.tabForId(ownerId)?.first ?: return
            updateActivePipParams(wv, VideoJsBridge.getCachedPlaybackState(wv))
        } else {
            syncAutoEnterParams()
        }
    }

    fun onFullscreenVideoEntered(tabId: String) {
        sessionManager.onFullscreenStateChanged(true)
        lastAppliedSignature = null
        MediaDiagnostics.record("pip_fs", "fullscreen_entered")
        if (pendingManualPipTabId == tabId) {
            mainHandler.removeCallbacks(pendingFullscreenTimeoutRunnable)
            pendingManualPipTabId = null
            enterPipForFullscreen(tabId)
            return
        }
        syncAutoEnterParams()
    }

    fun onFullscreenVideoExited() {
        sessionManager.onFullscreenStateChanged(false)
        lastAppliedSignature = null
        MediaDiagnostics.record("pip_fs", "fullscreen_exited")
        syncAutoEnterParams()
    }

    fun enterPipManually() {
        val caps = MediaDiagnostics.inspectCapabilities(host.activity)
        if (!caps.hasPipFeature) {
            host.onPipBlockedMessage(host.activity.getString(R.string.pip_unavailable_device))
            return
        }
        if (!caps.isAppOpsPipAllowed) {
            host.onPipBlockedMessage(host.activity.getString(R.string.pip_permission_denied))
            return
        }
        if (!settings.pipEnabled) {
            host.onPipBlockedMessage(host.activity.getString(R.string.pip_disabled_in_settings))
            return
        }
        val tabId = host.activeTabId() ?: return
        val tabHost = host.activeTabHost()
        if (!settings.isPipAllowedForHost(tabHost)) {
            host.onPipBlockedMessage(host.activity.getString(R.string.pip_blocked_for_site))
            return
        }
        if (host.customVideoView() != null) {
            enterPipForFullscreen(tabId)
            return
        }
        val wv = host.activeWebView() ?: return
        val st = VideoJsBridge.getCachedPlaybackState(wv)
        if (!st.hasVideo) {
            host.onPipBlockedMessage(host.activity.getString(R.string.pip_no_video_found))
            return
        }

        // Video-only enforcement: request native HTML5 fullscreen once so Chromium mounts the
        // dedicated video custom View. Never fall back to rendering the full webpage inside PiP.
        val profile = WebsiteMediaAdapter.classifyHost(tabHost, host.activeTabUrl())
        VideoJsBridge.clearDisablePipIfNeeded(wv, profile)
        pendingManualPipTabId = tabId
        mainHandler.removeCallbacks(pendingFullscreenTimeoutRunnable)
        mainHandler.postDelayed(pendingFullscreenTimeoutRunnable, FULLSCREEN_PROMOTION_TIMEOUT_MS)
        VideoJsBridge.requestFullscreenForPip(wv, profile) { result ->
            MediaDiagnostics.record("pip_manual", "request_fs_result=$result")
            if (result == "none" && pendingManualPipTabId == tabId) {
                mainHandler.removeCallbacks(pendingFullscreenTimeoutRunnable)
                pendingManualPipTabId = null
                host.onPipBlockedMessage(host.activity.getString(R.string.pip_fullscreen_required))
            }
        }
    }

    fun onUserLeaveHint() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (sessionManager.isActiveOrEntering()) return
        if (!settings.isAutomaticPipEffective()) return
        val now = SystemClock.elapsedRealtime()
        if (sessionManager.isWithinExitReentryCooldown(now)) {
            MediaDiagnostics.record("pip_auto", "blocked_cooldown")
            return
        }
        if (!isScreenInteractive()) return
        val tabId = host.activeTabId() ?: return
        val tabHost = host.activeTabHost()
        if (!settings.isPipAllowedForHost(tabHost)) return

        // Strictly require a mounted fullscreen custom video View so webpages never leak into PiP.
        val inFullscreen = host.customVideoView() != null
        val wv = host.activeWebView() ?: return
        val state = VideoJsBridge.getCachedPlaybackState(wv)
        if (!isEligibleForAutomaticPip(inFullscreen, state)) return

        enterPipForFullscreen(tabId)
    }

    fun onPictureInPictureModeChanged(isInPip: Boolean, newConfig: Configuration?) {
        val now = SystemClock.elapsedRealtime()
        MediaDiagnostics.record(
            "pip_mode",
            "isInPip=$isInPip,state=${sessionManager.current().state},hasFsView=${host.customVideoView() != null}"
        )

        if (isInPip) {
            val fallbackOwner = buildActiveOwnerCandidate()
            if (fallbackOwner == null) {
                MediaDiagnostics.record("pip_mode", "rejected_no_fullscreen_video")
                return
            }
            val wv = host.tabForId(fallbackOwner.tabId)?.first ?: host.activeWebView()
            val state = wv?.let { VideoJsBridge.getCachedPlaybackState(it) } ?: VideoJsBridge.PlaybackState()
            val accepted = sessionManager.onSystemPipEntered(
                fallbackOwner = fallbackOwner,
                isPlaying = state.isPlaying,
                nowMs = now
            )
            if (!accepted) {
                MediaDiagnostics.record("pip_mode", "rejected_stale_or_cooldown")
                return
            }
            val owner = sessionManager.current().owner ?: return
            host.onPipUiChanged(active = true, presentation = owner.presentation)
            host.syncRendererPriorities()
            if (wv != null) {
                updateActivePipParams(wv, state)
            }
            return
        }

        // Exiting PiP mode
        val ownerBefore = sessionManager.current().owner
        val appInForeground = !host.activity.isFinishing && !host.activity.isDestroyed &&
            isActivityInForeground()
        val classification = sessionManager.onSystemPipExited(
            nowMs = now,
            appInForeground = appInForeground,
            screenInteractive = isScreenInteractive()
        )
        MediaDiagnostics.record("pip_exit", "classification=$classification")
        lastAppliedSignature = null

        when (classification) {
            PipSessionManager.ExitClassification.RETURNED_TO_BROWSER -> {
                if (ownerBefore != null && ownerBefore.tabId != host.activeTabId()) {
                    host.switchToTabById(ownerBefore.tabId)
                }
                sessionManager.settleExitToIdle(keepFullscreen = host.customVideoView() != null)
                host.onPipUiChanged(active = false, presentation = PipSessionManager.PipPresentation.NONE)
                host.syncRendererPriorities()
                syncAutoEnterParams()
            }
            PipSessionManager.ExitClassification.INTERRUPTED_BY_SCREEN_LOCK -> {
                host.onPipUiChanged(active = false, presentation = PipSessionManager.PipPresentation.NONE)
                host.syncRendererPriorities()
            }
            PipSessionManager.ExitClassification.DISMISSED_BY_USER -> {
                host.onPipUiChanged(active = false, presentation = PipSessionManager.PipPresentation.NONE)
                host.syncRendererPriorities()
            }
            PipSessionManager.ExitClassification.IGNORED_STALE -> {
                host.onPipUiChanged(active = false, presentation = PipSessionManager.PipPresentation.NONE)
            }
        }
    }

    fun onPictureInPictureUiStateChanged(pipState: PictureInPictureUiState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaDiagnostics.record("pip_ui_state", "stashed=${pipState.isStashed}")
        }
    }

    fun onActivityResumed() {
        val now = SystemClock.elapsedRealtime()
        val prevState = sessionManager.current().state
        sessionManager.onActivityResumed(now)
        if (prevState == PipSessionManager.PipState.EXITING) {
            host.onPipUiChanged(active = false, presentation = PipSessionManager.PipPresentation.NONE)
        }
        val activeWv = host.activeWebView()
        if (activeWv != null) {
            val profile = WebsiteMediaAdapter.classifyHost(host.activeTabHost(), host.activeTabUrl())
            if (settings.isPipAllowedForHost(host.activeTabHost())) {
                VideoJsBridge.clearDisablePipIfNeeded(activeWv, profile)
            }
        }
        syncAutoEnterParams()
    }

    fun onActivityStopped() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && host.activity.isInPictureInPictureMode) {
            MediaDiagnostics.record("pip_stop", "ignored_still_in_pip")
            return
        }
        val now = SystemClock.elapsedRealtime()
        val owner = sessionManager.current().owner
        val targetTabId = owner?.tabId ?: host.activeTabId()
        val tabPair = targetTabId?.let { host.tabForId(it) }
        val targetWv = tabPair?.first ?: host.activeWebView()
        val targetHost = tabPair?.second ?: host.activeTabHost()
        val bgAllowed = settings.isBackgroundPlaybackAllowedForHost(targetHost)

        val action = sessionManager.onActivityStopped(
            nowMs = now,
            screenInteractive = isScreenInteractive(),
            backgroundAllowedForSite = bgAllowed,
            continueOnScreenLock = settings.continueOnScreenLock,
            dismissBehavior = settings.pipDismissBehavior
        )
        MediaDiagnostics.record("pip_stop", "action=$action,bgAllowed=$bgAllowed")

        when (action) {
            PipSessionManager.StopAction.NONE -> Unit
            PipSessionManager.StopAction.KEEP_PLAYING_LOCKED,
            PipSessionManager.StopAction.KEEP_PLAYING_BACKGROUND -> {
                host.syncRendererPriorities()
            }
            PipSessionManager.StopAction.PAUSE_ON_LOCK_PRESERVE_SESSION -> {
                if (targetWv != null) {
                    MediaPlaybackCoordinator.pause(
                        host.activity.applicationContext,
                        reason = MediaPauseReason.ON_STOP_GUARD,
                        detail = "screen_lock_preserve"
                    )
                }
            }
            PipSessionManager.StopAction.EXIT_FULLSCREEN_AND_CONTINUE_BG_AUDIO -> {
                if (host.customVideoView() != null) {
                    host.exitFullscreenVideo()
                }
                host.syncRendererPriorities()
            }
            PipSessionManager.StopAction.STOP_PLAYBACK_AND_TEARDOWN_FULLSCREEN -> {
                if (host.customVideoView() != null) {
                    host.exitFullscreenVideo()
                }
                MediaPlaybackCoordinator.stopAndClose(
                    host.activity.applicationContext,
                    reason = MediaPauseReason.USER,
                    detail = "pip_dismissed"
                )
            }
            PipSessionManager.StopAction.PAUSE_IN_BACKGROUND -> {
                if (targetWv != null) {
                    VideoJsBridge.pauseAll(targetWv, caller = "PipController.onActivityStopped")
                }
            }
        }
    }

    fun onTabSwitched(previousTabId: String?, previousWebView: WebView?, previousHost: String?) {
        if (previousTabId != null && previousWebView != null) {
            val isPipOwner = sessionManager.current().owner?.tabId == previousTabId
            val isFsOwner = host.customVideoOwnerTabId() == previousTabId
            val bgAllowed = settings.isBackgroundPlaybackAllowedForHost(previousHost)
            if (!isPipOwner && !isFsOwner && !bgAllowed) {
                VideoJsBridge.pauseAll(previousWebView, caller = "PipController.onTabSwitched")
            }
        }
        lastAppliedSignature = null
        syncAutoEnterParams()
    }

    fun onTabClosed(tabId: String) {
        if (pendingManualPipTabId == tabId) {
            pendingManualPipTabId = null
            mainHandler.removeCallbacks(pendingFullscreenTimeoutRunnable)
        }
        val wasOwner = sessionManager.onTabClosedOrNavigated(tabId)
        if (wasOwner && host.customVideoOwnerTabId() == tabId) {
            host.exitFullscreenVideo()
        }
        lastAppliedSignature = null
        syncAutoEnterParams()
    }

    fun syncAutoEnterParams() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val caps = MediaDiagnostics.inspectCapabilities(host.activity)
        if (!caps.supportsAutoEnter) return

        val isHome = host.activeTabIsHome()
        val tabHost = host.activeTabHost()
        val inFullscreen = host.customVideoView() != null
        val wv = host.activeWebView()
        val state = wv?.let { VideoJsBridge.getCachedPlaybackState(it) } ?: VideoJsBridge.PlaybackState()

        val allowAutoEnter = !isHome &&
            inFullscreen &&
            settings.isAutomaticPipEffective() &&
            settings.isPipAllowedForHost(tabHost) &&
            caps.isAppOpsPipAllowed &&
            !sessionManager.isWithinExitReentryCooldown(SystemClock.elapsedRealtime()) &&
            isEligibleForAutomaticPip(inFullscreen, state)

        applyPipParamsIfChanged(
            state = state,
            inFullscreen = inFullscreen,
            autoEnterEnabled = allowAutoEnter
        )
    }

    private fun enterPipForFullscreen(tabId: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (host.customVideoView() == null) {
            host.onPipBlockedMessage(host.activity.getString(R.string.pip_fullscreen_required))
            return
        }
        val wv = host.tabForId(tabId)?.first ?: host.activeWebView()
        val state = wv?.let { VideoJsBridge.getCachedPlaybackState(it) } ?: VideoJsBridge.PlaybackState()
        val tabHost = host.tabForId(tabId)?.second ?: host.activeTabHost().orEmpty()
        val owner = PipSessionManager.PipOwner(
            tabId = tabId,
            host = tabHost,
            presentation = PipSessionManager.PipPresentation.FULLSCREEN_CUSTOM_VIEW
        )
        if (!sessionManager.requestEnter(owner, state.isPlaying, SystemClock.elapsedRealtime())) return
        val params = buildPipParams(
            state = state,
            inFullscreen = true,
            autoEnterEnabled = settings.isAutomaticPipEffective()
        ).first
        launchPlatformPip(params)
    }

    private fun launchPlatformPip(params: PictureInPictureParams) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val ok = host.activity.enterPictureInPictureMode(params)
            MediaDiagnostics.record("pip_enter", "enterPictureInPictureMode=$ok")
            if (!ok) {
                sessionManager.onEnterFailed()
            }
        } catch (t: Throwable) {
            MediaDiagnostics.record("pip_enter_error", t.javaClass.simpleName)
            sessionManager.onEnterFailed()
        }
    }

    private fun updateActivePipParams(webView: WebView, state: VideoJsBridge.PlaybackState) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val inFs = host.customVideoView() != null
        applyPipParamsIfChanged(
            state = state,
            inFullscreen = inFs,
            autoEnterEnabled = settings.isAutomaticPipEffective()
        )
    }

    private fun applyPipParamsIfChanged(
        state: VideoJsBridge.PlaybackState,
        inFullscreen: Boolean,
        autoEnterEnabled: Boolean
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val (params, signature) = buildPipParams(state, inFullscreen, autoEnterEnabled)
        if (signature == lastAppliedSignature) return
        lastAppliedSignature = signature
        try {
            host.activity.setPictureInPictureParams(params)
            MediaDiagnostics.record(
                "pip_params",
                "updated auto=$autoEnterEnabled,playing=${state.isPlaying},aspect=${signature.aspectNum}:${signature.aspectDen}"
            )
        } catch (_: Throwable) {
        }
    }

    private fun buildPipParams(
        state: VideoJsBridge.PlaybackState,
        inFullscreen: Boolean,
        autoEnterEnabled: Boolean
    ): Pair<PictureInPictureParams, PipParamsSignature> {
        val aspect = computeAspectRatio(state, inFullscreen)
        val rect = computeSourceRectHint(inFullscreen)
        val seekSec = settings.seekIntervalSeconds
        val seekable = state.isSeekable()

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(aspect)

        if (rect != null) {
            builder.setSourceRectHint(rect)
        }

        val actions = buildPipRemoteActions(state)
        if (actions.isNotEmpty()) {
            builder.setActions(actions)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnterEnabled)
            builder.setSeamlessResizeEnabled(true)
        }

        val signature = PipParamsSignature(
            isPlaying = state.isPlaying,
            isSeekable = seekable,
            seekIntervalSec = seekSec,
            autoEnterEnabled = autoEnterEnabled,
            aspectNum = aspect.numerator,
            aspectDen = aspect.denominator,
            rectLeft = rect?.left ?: 0,
            rectTop = rect?.top ?: 0,
            rectRight = rect?.right ?: 0,
            rectBottom = rect?.bottom ?: 0
        )
        return builder.build() to signature
    }

    private fun buildPipRemoteActions(state: VideoJsBridge.PlaybackState): List<RemoteAction> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return emptyList()
        val maxActions = try {
            host.activity.maxNumPictureInPictureActions.coerceAtLeast(1)
        } catch (_: Throwable) {
            3
        }
        val seekSec = settings.seekIntervalSeconds
        val out = ArrayList<RemoteAction>(3)

        if (maxActions >= 3 && state.isSeekable()) {
            val rewIntent = PendingIntent.getBroadcast(
                host.activity,
                REQ_PIP_REWIND,
                Intent(host.activity, MediaActionReceiver::class.java).apply {
                    action = MediaActionReceiver.ACTION_PIP_REWIND
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val rewLabel = host.activity.getString(R.string.pip_action_rewind_fmt, seekSec)
            out.add(
                RemoteAction(
                    Icon.createWithResource(host.activity, R.drawable.ic_fast_rewind),
                    rewLabel,
                    rewLabel,
                    rewIntent
                )
            )
        }

        val toggleIntent = PendingIntent.getBroadcast(
            host.activity,
            REQ_PIP_PLAY_PAUSE,
            Intent(host.activity, MediaActionReceiver::class.java).apply {
                action = MediaActionReceiver.ACTION_TOGGLE_PLAY_PAUSE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleLabel = host.activity.getString(
            if (state.isPlaying) R.string.media_action_pause else R.string.media_action_play
        )
        out.add(
            RemoteAction(
                Icon.createWithResource(
                    host.activity,
                    if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
                ),
                toggleLabel,
                toggleLabel,
                toggleIntent
            )
        )

        if (maxActions >= 3 && state.isSeekable()) {
            val ffIntent = PendingIntent.getBroadcast(
                host.activity,
                REQ_PIP_FAST_FORWARD,
                Intent(host.activity, MediaActionReceiver::class.java).apply {
                    action = MediaActionReceiver.ACTION_PIP_FAST_FORWARD
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val ffLabel = host.activity.getString(R.string.pip_action_forward_fmt, seekSec)
            out.add(
                RemoteAction(
                    Icon.createWithResource(host.activity, R.drawable.ic_fast_forward),
                    ffLabel,
                    ffLabel,
                    ffIntent
                )
            )
        }
        return out.take(maxActions)
    }

    private fun computeAspectRatio(state: VideoJsBridge.PlaybackState, inFullscreen: Boolean): Rational {
        var w = state.videoWidth
        var h = state.videoHeight
        if ((w <= 0 || h <= 0) && inFullscreen) {
            val fs = host.customVideoView()
            if (fs != null && fs.width > 0 && fs.height > 0) {
                w = fs.width
                h = fs.height
            }
        }
        if (w <= 0 || h <= 0) return Rational(16, 9)
        val ratio = w.toFloat() / h.toFloat()
        return when {
            ratio < MIN_ASPECT_RATIO -> Rational(100, 239)
            ratio > MAX_ASPECT_RATIO -> Rational(239, 100)
            else -> Rational(w, h)
        }
    }

    private fun computeSourceRectHint(inFullscreen: Boolean): Rect? {
        if (!inFullscreen) return null
        val container = host.fullscreenContainer()
        if (container.width <= 0 || container.height <= 0) return null
        val rect = Rect()
        return if (container.getGlobalVisibleRect(rect) && !rect.isEmpty) rect else null
    }

    private fun isEligibleForAutomaticPip(
        inFullscreen: Boolean,
        state: VideoJsBridge.PlaybackState
    ): Boolean {
        if (!inFullscreen) return false
        return when (settings.pipActivationMode) {
            MediaSettingsRepository.PipActivationMode.FULLSCREEN_ONLY,
            MediaSettingsRepository.PipActivationMode.ANY_ELIGIBLE_VIDEO ->
                state.isPlaying || !state.hasAnyMedia()
            MediaSettingsRepository.PipActivationMode.MANUAL_ONLY -> false
        }
    }

    private fun buildActiveOwnerCandidate(): PipSessionManager.PipOwner? {
        val fsTabId = host.customVideoOwnerTabId()
        if (host.customVideoView() != null && !fsTabId.isNullOrBlank()) {
            val tabHost = host.tabForId(fsTabId)?.second ?: host.activeTabHost().orEmpty()
            return PipSessionManager.PipOwner(
                tabId = fsTabId,
                host = tabHost,
                presentation = PipSessionManager.PipPresentation.FULLSCREEN_CUSTOM_VIEW
            )
        }
        return null
    }

    private fun isScreenInteractive(): Boolean {
        val pm = host.activity.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isInteractive ?: true
    }

    private fun isActivityInForeground(): Boolean {
        val lifecycleOwner = host.activity as? androidx.lifecycle.LifecycleOwner ?: return true
        return lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    }

    companion object {
        private const val MIN_ASPECT_RATIO = 1f / 2.39f
        private const val MAX_ASPECT_RATIO = 2.39f
        private const val FULLSCREEN_PROMOTION_TIMEOUT_MS = 650L
        private const val REQ_PIP_REWIND = 9201
        private const val REQ_PIP_PLAY_PAUSE = 9202
        private const val REQ_PIP_FAST_FORWARD = 9203
    }
}
