package com.evo.evorez.media

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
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

    private lateinit var audioManager: AudioManager
    private lateinit var mediaSession: MediaSession
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var lastAudioFocusRequestElapsedMs: Long = 0L
    private var noisyReceiverRegistered = false
    private var wakeLock: PowerManager.WakeLock? = null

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
                MediaPlaybackCoordinator.pause(
                    applicationContext,
                    fromTransientFocusLoss = false,
                    reason = MediaPauseReason.FOCUS_LOSS,
                    detail = "becoming_noisy"
                )
            }
        }
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        val nowMs = SystemClock.elapsedRealtime()
        val sinceReqMs = if (lastAudioFocusRequestElapsedMs > 0L) {
            nowMs - lastAudioFocusRequestElapsedMs
        } else {
            -1L
        }
        val focusLabel = when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> "AUDIOFOCUS_LOSS"
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> "AUDIOFOCUS_LOSS_TRANSIENT"
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> "AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK"
            AudioManager.AUDIOFOCUS_GAIN -> "AUDIOFOCUS_GAIN"
            else -> "CODE_$focusChange"
        }
        MediaDebugLogger.log(
            applicationContext,
            "audio_focus_change",
            "code=$focusChange($focusLabel),sinceReqMs=$sinceReqMs,hasFocus=$hasAudioFocus,tsMs=$nowMs"
        )
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                if (sinceReqMs in 0L..FOCUS_SELF_COLLISION_WINDOW_MS) {
                    MediaDebugLogger.log(
                        applicationContext,
                        "audio_focus_self_collision",
                        "ignored_loss_within_window_ms=$sinceReqMs,tsMs=$nowMs"
                    )
                    return@OnAudioFocusChangeListener
                }
                hasAudioFocus = false
                MediaPlaybackCoordinator.pause(
                    applicationContext,
                    fromTransientFocusLoss = false,
                    reason = MediaPauseReason.FOCUS_LOSS
                )
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                MediaPlaybackCoordinator.pause(
                    applicationContext,
                    fromTransientFocusLoss = true,
                    reason = MediaPauseReason.FOCUS_TRANSIENT
                )
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                MediaPlaybackCoordinator.setDucking(true)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                MediaPlaybackCoordinator.onAudioFocusRegained(applicationContext)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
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
            })
            isActive = true
        }

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "evo:MediaPlayback")?.apply {
            setReferenceCounted(false)
        }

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
            // Satisfy startForeground() contract before immediate stopSelf() if launched via startForegroundService.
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
            requestAudioFocusIfNeeded()
            acquireWakeLockIfNeeded()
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
            abandonAudioFocus()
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
        abandonAudioFocus()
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

    private fun updateSessionAndForeground(snap: MediaPlaybackCoordinator.Snapshot): Boolean {
        val title = if (snap.isIncognito) {
            getString(R.string.media_notif_incognito_title)
        } else {
            snap.title.trim().ifBlank { getString(R.string.media_notif_default_title) }
        }
        val artist = if (snap.isIncognito) {
            getString(R.string.media_notif_incognito_subtitle)
        } else {
            snap.host.trim().ifBlank { getString(R.string.app_name) }
        }

        val metadataBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
        if (!snap.isIncognito && snap.durationSec > 0f) {
            metadataBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, (snap.durationSec * 1000f).toLong())
        }
        mediaSession.setMetadata(metadataBuilder.build())

        val stateCode = if (snap.isPlaying) {
            PlaybackState.STATE_PLAYING
        } else {
            PlaybackState.STATE_PAUSED
        }
        val posMs = if (!snap.isIncognito) (snap.positionSec * 1000f).toLong().coerceAtLeast(0L) else 0L
        val playbackState = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_STOP
            )
            .setState(stateCode, posMs, if (snap.isPlaying) 1.0f else 0f)
            .build()
        mediaSession.setPlaybackState(playbackState)

        val notification = MediaNotificationHelper.buildNotification(
            context = this,
            sessionToken = mediaSession.sessionToken,
            title = title,
            subtitle = artist,
            isPlaying = snap.isPlaying,
            isIncognito = snap.isIncognito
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

    private fun requestAudioFocusIfNeeded() {
        if (hasAudioFocus && audioFocusRequest != null) {
            MediaDebugLogger.log(
                applicationContext,
                "audio_focus_request_skipped",
                "reason=already_held,tsMs=${SystemClock.elapsedRealtime()}"
            )
            return
        }
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(true)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(audioFocusChangeListener, mainHandler)
            .build()
        audioFocusRequest = req
        lastAudioFocusRequestElapsedMs = SystemClock.elapsedRealtime()
        val res = audioManager.requestAudioFocus(req)
        val granted = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        hasAudioFocus = granted
        MediaDebugLogger.log(
            applicationContext,
            "audio_focus_request",
            "status=${if (granted) "granted" else "denied"},code=$res,tsMs=$lastAudioFocusRequestElapsedMs"
        )
    }

    private fun abandonAudioFocus() {
        val req = audioFocusRequest ?: return
        try {
            audioManager.abandonAudioFocusRequest(req)
            MediaDebugLogger.log(applicationContext, "audio_focus_abandoned")
        } catch (_: Throwable) {
        }
        audioFocusRequest = null
        hasAudioFocus = false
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
        private const val IDLE_TIMEOUT_MS = 5L * 60L * 1000L // 5 minutes
        private const val WAKE_LOCK_TIMEOUT_MS = 4L * 60L * 60L * 1000L // 4h safety cap
        private const val FOCUS_SELF_COLLISION_WINDOW_MS = 2_000L
    }
}
