package com.evo.evorez.media

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.evo.evorez.R

class MediaPlaybackService : Service() {

    private lateinit var mediaSession: MediaSession
    private var noisyReceiverRegistered = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioManager: AudioManager? = null
    private var audioPlaybackCallback: AudioManager.AudioPlaybackCallback? = null
    private var interruptionObserved = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private var idlePauseStartedElapsedMs: Long = 0L

    private val idleStopRunnable = Runnable {
        val snap = MediaPlaybackCoordinator.getSnapshot()
        val elapsedIdle = SystemClock.elapsedRealtime() - idlePauseStartedElapsedMs
        if (!snap.isPlaying && idlePauseStartedElapsedMs > 0L && elapsedIdle >= IDLE_TIMEOUT_MS) {
            MediaDebugLogger.log(applicationContext, "idle_timer_fired", "elapsedMs=$elapsedIdle")
            MediaPlaybackCoordinator.stopAndClose(applicationContext, reason = MediaPauseReason.IDLE_TIMER)
        }
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                MediaDebugLogger.log(applicationContext, "audio_focus", "becoming_noisy")
                MediaPlaybackCoordinator.onHeadphonesDisconnected(applicationContext)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        MediaNotificationHelper.ensureChannel(this)

        mediaSession = MediaSession(this, "EvoMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    MediaPlaybackCoordinator.play(applicationContext)
                }

                override fun onPause() {
                    MediaPlaybackCoordinator.pause(
                        applicationContext,
                        fromTransientFocusLoss = false,
                        reason = MediaPauseReason.USER
                    )
                }

                override fun onStop() {
                    MediaPlaybackCoordinator.stopAndClose(
                        applicationContext,
                        reason = MediaPauseReason.SERVICE_STOP,
                        detail = "media_session_stop"
                    )
                }

                override fun onSeekTo(pos: Long) {
                    MediaPlaybackCoordinator.seekTo(applicationContext, pos)
                }

                override fun onRewind() {
                    val sec = MediaSettingsRepository.fromContext(applicationContext).seekIntervalSeconds
                    MediaPlaybackCoordinator.seekBy(applicationContext, -sec.toFloat())
                }

                override fun onFastForward() {
                    val sec = MediaSettingsRepository.fromContext(applicationContext).seekIntervalSeconds
                    MediaPlaybackCoordinator.seekBy(applicationContext, sec.toFloat())
                }
            })
            isActive = true
        }

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "evo:MediaPlayback")?.apply {
            setReferenceCounted(false)
        }

        registerAudioPlaybackObserver()

        try {
            ContextCompat.registerReceiver(
                this,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            noisyReceiverRegistered = true
        } catch (_: Throwable) {
            noisyReceiverRegistered = false
        }
        MediaDebugLogger.log(applicationContext, "service_created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val snap = MediaPlaybackCoordinator.getSnapshot()
        if (snap.tabId.isBlank()) {
            updateSessionAndForeground(
                MediaPlaybackCoordinator.Snapshot(isPlaying = false, isIncognito = true)
            )
            MediaDebugLogger.log(applicationContext, "service_stop", "empty_snapshot")
            stopSelfSafely()
            return START_NOT_STICKY
        }

        if (snap.isPlaying) {
            if (idlePauseStartedElapsedMs > 0L) {
                MediaDebugLogger.log(applicationContext, "idle_timer_cancelled")
            }
            idlePauseStartedElapsedMs = 0L
            mainHandler.removeCallbacks(idleStopRunnable)
            // Only hold partial wake lock when actively playing in background/screen-off mode.
            syncWakeLockForState(snap)
        } else {
            releaseWakeLock("paused")
            if (idlePauseStartedElapsedMs == 0L) {
                idlePauseStartedElapsedMs = SystemClock.elapsedRealtime()
                MediaDebugLogger.log(applicationContext, "idle_timer_scheduled", "timeoutMs=$IDLE_TIMEOUT_MS")
            }
            mainHandler.removeCallbacks(idleStopRunnable)
            val remaining = (IDLE_TIMEOUT_MS - (SystemClock.elapsedRealtime() - idlePauseStartedElapsedMs))
                .coerceAtLeast(0L)
            mainHandler.postDelayed(idleStopRunnable, remaining)
        }

        if (!updateSessionAndForeground(snap)) {
            releaseWakeLock("start_foreground_failed")
            stopSelfSafely()
            return START_NOT_STICKY
        }
        MediaDebugLogger.log(
            applicationContext,
            "service_updated",
            "playing=${snap.isPlaying},incognito=${snap.isIncognito}"
        )
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        MediaDebugLogger.log(applicationContext, "service_on_task_removed")
        releaseWakeLock("task_removed")
        MediaPlaybackCoordinator.stopAndClose(
            applicationContext,
            reason = MediaPauseReason.SERVICE_STOP,
            detail = "task_removed"
        )
        stopSelfSafely()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(idleStopRunnable)
        releaseWakeLock("service_destroy")
        unregisterAudioPlaybackObserver()
        if (noisyReceiverRegistered) {
            try {
                unregisterReceiver(becomingNoisyReceiver)
            } catch (_: Throwable) {
            }
            noisyReceiverRegistered = false
        }
        try {
            mediaSession.isActive = false
            mediaSession.release()
        } catch (_: Throwable) {
        }
        MediaPlaybackCoordinator.markServiceStopped()
        MediaDebugLogger.log(applicationContext, "service_destroyed")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun registerAudioPlaybackObserver() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioManager = am
        val cb = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                val hasExternalInterruption = configs?.any { cfg ->
                    val usage = cfg.audioAttributes.usage
                    usage == AudioAttributes.USAGE_VOICE_COMMUNICATION ||
                        usage == AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING ||
                        usage == AudioAttributes.USAGE_ALARM ||
                        usage == AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE ||
                        usage == AudioAttributes.USAGE_ASSISTANT
                } == true

                if (hasExternalInterruption && !interruptionObserved) {
                    interruptionObserved = true
                    MediaPlaybackCoordinator.onExternalAudioInterruptionStarted(applicationContext)
                } else if (!hasExternalInterruption && interruptionObserved) {
                    interruptionObserved = false
                    mainHandler.postDelayed({
                        MediaPlaybackCoordinator.onExternalAudioInterruptionEnded(applicationContext)
                    }, 350L)
                }
            }
        }
        audioPlaybackCallback = cb
        try {
            am.registerAudioPlaybackCallback(cb, mainHandler)
        } catch (_: Throwable) {
            audioPlaybackCallback = null
        }
    }

    private fun unregisterAudioPlaybackObserver() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val am = audioManager ?: return
        val cb = audioPlaybackCallback ?: return
        try {
            am.unregisterAudioPlaybackCallback(cb)
        } catch (_: Throwable) {
        }
        audioPlaybackCallback = null
    }

    private fun updateSessionAndForeground(snap: MediaPlaybackCoordinator.Snapshot): Boolean {
        val settings = MediaSettingsRepository.fromContext(applicationContext)
        val resolved = MediaSessionContract.resolveMetadata(
            isIncognito = snap.isIncognito,
            mediaTitle = snap.title,
            mediaArtist = snap.artist,
            host = snap.host,
            durationSec = snap.durationSec,
            defaultTitle = getString(R.string.media_notif_default_title),
            incognitoTitle = getString(R.string.media_notif_incognito_title),
            incognitoSubtitle = getString(R.string.media_notif_incognito_subtitle),
            appName = getString(R.string.app_name)
        )

        val metadataBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, resolved.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, resolved.artist)
        if (resolved.durationMs > 0L) {
            metadataBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, resolved.durationMs)
        }
        val artwork = if (resolved.includeArtwork) snap.artwork?.takeIf { !it.isRecycled } else null
        if (artwork != null) {
            metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ART, artwork)
        }
        mediaSession.setMetadata(metadataBuilder.build())

        val stateCode = if (snap.isPlaying) {
            PlaybackState.STATE_PLAYING
        } else {
            PlaybackState.STATE_PAUSED
        }
        val posMs = if (!snap.isIncognito) (snap.positionSec * 1000f).toLong().coerceAtLeast(0L) else 0L
        val seekable = snap.isSeekable()
        val playbackState = PlaybackState.Builder()
            .setActions(MediaSessionContract.computeSupportedActionsMask(isSeekable = seekable))
            .setState(stateCode, posMs, if (snap.isPlaying) snap.playbackRate else 0f)
            .build()
        mediaSession.setPlaybackState(playbackState)

        val notification = MediaNotificationHelper.buildNotification(
            context = this,
            sessionToken = mediaSession.sessionToken,
            title = resolved.title,
            subtitle = resolved.artist,
            isPlaying = snap.isPlaying,
            isIncognito = snap.isIncognito,
            isSeekable = seekable,
            seekIntervalSeconds = settings.seekIntervalSeconds,
            artwork = artwork
        )

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    MediaNotificationHelper.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(MediaNotificationHelper.NOTIFICATION_ID, notification)
            }
            true
        } catch (e: SecurityException) {
            MediaDebugLogger.log(applicationContext, "start_foreground_error", "SecurityException")
            false
        } catch (e: IllegalStateException) {
            val kind = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            ) {
                "ForegroundServiceStartNotAllowedException"
            } else {
                "IllegalStateException"
            }
            MediaDebugLogger.log(applicationContext, "start_foreground_error", kind)
            false
        }
    }

    private fun syncWakeLockForState(snap: MediaPlaybackCoordinator.Snapshot) {
        val settings = MediaSettingsRepository.fromContext(applicationContext)
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val screenOff = pm?.isInteractive == false
        val inBackground = !MediaPlaybackCoordinator.isAppInForeground()
        val needsWakeLock = snap.isPlaying &&
            (screenOff && settings.isContinueOnScreenLockEffective() ||
                (inBackground && settings.isBackgroundPlaybackAllowedForHost(snap.host)))
        if (needsWakeLock) {
            acquireWakeLockIfNeeded()
        } else {
            releaseWakeLock("foreground_or_not_needed")
        }
    }

    private fun acquireWakeLockIfNeeded() {
        val wl = wakeLock ?: return
        try {
            if (!wl.isHeld) {
                wl.acquire(WAKE_LOCK_TIMEOUT_MS)
                MediaDebugLogger.log(applicationContext, "wakelock_acquired", "timeoutMs=$WAKE_LOCK_TIMEOUT_MS")
            }
        } catch (t: Throwable) {
            MediaDebugLogger.log(applicationContext, "wakelock_acquire_error", t.javaClass.simpleName)
        }
    }

    private fun releaseWakeLock(reason: String) {
        val wl = wakeLock ?: return
        try {
            if (wl.isHeld) {
                wl.release()
                MediaDebugLogger.log(applicationContext, "wakelock_released", reason)
            }
        } catch (t: Throwable) {
            MediaDebugLogger.log(applicationContext, "wakelock_release_error", t.javaClass.simpleName)
        }
    }

    private fun stopSelfSafely() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
        }
        stopSelf()
    }

    companion object {
        const val CMD_UPDATE = "com.evo.evorez.media.CMD_UPDATE"
        private const val IDLE_TIMEOUT_MS = 5L * 60L * 1000L
        private const val WAKE_LOCK_TIMEOUT_MS = 4L * 60L * 60L * 1000L
    }
}
