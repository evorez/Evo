package com.evo.evorez.media

/**
 * Pure Kotlin state machine for EVO PiP 2.0 session ownership and lifecycle transitions.
 *
 * Explicitly separates window state ([PipState]) from media playback intent ([isPlaying],
 * [pausedByUser]) and models screen-lock interruptions (Brave PR #39765) plus rapid
 * lock/unlock exit races (Brave Issue #56590).
 */
class PipSessionManager {

    enum class PipState {
        IDLE,
        ENTERING,
        ACTIVE,
        EXITING
    }

    enum class PipPresentation {
        NONE,
        FULLSCREEN_CUSTOM_VIEW,
        INLINE_VIDEO
    }

    data class PipOwner(
        val tabId: String,
        val host: String,
        val presentation: PipPresentation
    )

    data class Snapshot(
        val state: PipState = PipState.IDLE,
        val owner: PipOwner? = null,
        val isPlaying: Boolean = false,
        val pausedByUser: Boolean = false,
        val interruptedByScreenLock: Boolean = false,
        val fullscreenActive: Boolean = false,
        val lastExitElapsedMs: Long = 0L,
        val lastScreenToggleWhileExitingMs: Long = 0L
    )

    enum class ExitClassification {
        RETURNED_TO_BROWSER,
        DISMISSED_BY_USER,
        INTERRUPTED_BY_SCREEN_LOCK,
        IGNORED_STALE
    }

    enum class StopAction {
        NONE,
        KEEP_PLAYING_LOCKED,
        PAUSE_ON_LOCK_PRESERVE_SESSION,
        EXIT_FULLSCREEN_AND_CONTINUE_BG_AUDIO,
        STOP_PLAYBACK_AND_TEARDOWN_FULLSCREEN,
        KEEP_PLAYING_BACKGROUND,
        PAUSE_IN_BACKGROUND
    }

    private var snapshot = Snapshot()

    fun current(): Snapshot = snapshot

    fun isActiveOrEntering(): Boolean {
        return snapshot.state == PipState.ENTERING || snapshot.state == PipState.ACTIVE
    }

    fun isActive(): Boolean = snapshot.state == PipState.ACTIVE

    fun isWithinExitReentryCooldown(nowMs: Long): Boolean {
        val exitDelta = nowMs - snapshot.lastExitElapsedMs
        val lockToggleDelta = nowMs - snapshot.lastScreenToggleWhileExitingMs
        return (snapshot.lastExitElapsedMs > 0L && exitDelta in 0L until EXIT_REENTRY_COOLDOWN_MS) ||
            (snapshot.lastScreenToggleWhileExitingMs > 0L && lockToggleDelta in 0L until SCREEN_TOGGLE_COOLDOWN_MS)
    }

    /**
     * Requests a transition IDLE -> ENTERING for a single authoritative [owner].
     * Returns false if a PiP session is already transitioning/active or if we are inside
     * the rapid exit / screen-toggle cooldown window (#56590).
     */
    fun requestEnter(owner: PipOwner, isPlaying: Boolean, nowMs: Long): Boolean {
        if (owner.tabId.isBlank() || owner.presentation == PipPresentation.NONE) return false
        if (snapshot.state != PipState.IDLE) return false
        if (isWithinExitReentryCooldown(nowMs)) return false
        snapshot = snapshot.copy(
            state = PipState.ENTERING,
            owner = owner,
            isPlaying = isPlaying,
            interruptedByScreenLock = false,
            fullscreenActive = owner.presentation == PipPresentation.FULLSCREEN_CUSTOM_VIEW
        )
        return true
    }

    /**
     * Handles the platform entering PiP mode.
     * Supports both ENTERING -> ACTIVE (explicit/onUserLeaveHint) and IDLE -> ACTIVE
     * (Android 12+ PictureInPictureParams.setAutoEnterEnabled).
     * Rejects stale entry callbacks if we are currently EXITING or within screen-toggle cooldown.
     */
    fun onSystemPipEntered(
        fallbackOwner: PipOwner?,
        isPlaying: Boolean,
        nowMs: Long
    ): Boolean {
        if (snapshot.state == PipState.EXITING) return false
        if (snapshot.state == PipState.IDLE && isWithinExitReentryCooldown(nowMs)) {
            return false
        }
        val resolvedOwner = snapshot.owner ?: fallbackOwner ?: return false
        if (resolvedOwner.tabId.isBlank() || resolvedOwner.presentation == PipPresentation.NONE) {
            return false
        }
        snapshot = snapshot.copy(
            state = PipState.ACTIVE,
            owner = resolvedOwner,
            isPlaying = isPlaying,
            interruptedByScreenLock = false,
            fullscreenActive = snapshot.fullscreenActive ||
                resolvedOwner.presentation == PipPresentation.FULLSCREEN_CUSTOM_VIEW
        )
        return true
    }

    /**
     * Reverts ENTERING -> IDLE when platform enterPictureInPictureMode() fails or throws.
     */
    fun onEnterFailed() {
        if (snapshot.state != PipState.ENTERING) return
        val keepFullscreen = snapshot.fullscreenActive
        snapshot = snapshot.copy(
            state = PipState.IDLE,
            owner = null,
            interruptedByScreenLock = false,
            fullscreenActive = keepFullscreen
        )
    }

    /**
     * Handles onPictureInPictureModeChanged(false).
     * Transitions ACTIVE/ENTERING -> EXITING (or directly settles on return to foreground).
     */
    fun onSystemPipExited(
        nowMs: Long,
        appInForeground: Boolean,
        screenInteractive: Boolean
    ): ExitClassification {
        if (snapshot.state == PipState.IDLE) {
            return ExitClassification.IGNORED_STALE
        }
        if (!screenInteractive) {
            // Screen locked while PiP was active (Brave #39765): preserve session/fullscreen intent.
            snapshot = snapshot.copy(
                state = PipState.EXITING,
                interruptedByScreenLock = true,
                lastExitElapsedMs = nowMs
            )
            return ExitClassification.INTERRUPTED_BY_SCREEN_LOCK
        }

        snapshot = snapshot.copy(
            state = PipState.EXITING,
            lastExitElapsedMs = nowMs
        )
        return if (appInForeground) {
            ExitClassification.RETURNED_TO_BROWSER
        } else {
            ExitClassification.DISMISSED_BY_USER
        }
    }

    /**
     * Completes EXITING -> IDLE once Activity resumes into the browser or finishes dismissal teardown.
     */
    fun settleExitToIdle(keepFullscreen: Boolean) {
        snapshot = snapshot.copy(
            state = PipState.IDLE,
            owner = null,
            interruptedByScreenLock = false,
            fullscreenActive = keepFullscreen
        )
    }

    /**
     * Evaluates what media/fullscreen actions to take in Activity.onStop().
     */
    fun onActivityStopped(
        nowMs: Long,
        screenInteractive: Boolean,
        backgroundAllowedForSite: Boolean,
        continueOnScreenLock: Boolean,
        dismissBehavior: MediaSettingsRepository.PipDismissBehavior
    ): StopAction {
        if (!screenInteractive) {
            // Device screen turned off / locked.
            if (snapshot.state == PipState.EXITING) {
                snapshot = snapshot.copy(lastScreenToggleWhileExitingMs = nowMs)
            }
            if (snapshot.state == PipState.ACTIVE || snapshot.state == PipState.ENTERING) {
                snapshot = snapshot.copy(interruptedByScreenLock = true)
            }
            val shouldKeepPlaying = backgroundAllowedForSite && continueOnScreenLock &&
                snapshot.isPlaying && !snapshot.pausedByUser
            return if (shouldKeepPlaying) {
                StopAction.KEEP_PLAYING_LOCKED
            } else if (snapshot.state == PipState.ACTIVE ||
                snapshot.interruptedByScreenLock ||
                snapshot.fullscreenActive
            ) {
                StopAction.PAUSE_ON_LOCK_PRESERVE_SESSION
            } else if (snapshot.isPlaying) {
                StopAction.PAUSE_IN_BACKGROUND
            } else {
                StopAction.NONE
            }
        }

        // Screen is interactive while Activity stopped.
        return when (snapshot.state) {
            PipState.ACTIVE, PipState.ENTERING -> {
                // Still in PiP (e.g. OEM quirk); do not stop playback.
                StopAction.NONE
            }
            PipState.EXITING -> {
                val keepBg = dismissBehavior == MediaSettingsRepository.PipDismissBehavior.CONTINUE_BACKGROUND_AUDIO &&
                    backgroundAllowedForSite &&
                    !snapshot.pausedByUser
                settleExitToIdle(keepFullscreen = false)
                if (keepBg) {
                    StopAction.EXIT_FULLSCREEN_AND_CONTINUE_BG_AUDIO
                } else {
                    StopAction.STOP_PLAYBACK_AND_TEARDOWN_FULLSCREEN
                }
            }
            PipState.IDLE -> {
                if (backgroundAllowedForSite && snapshot.isPlaying && !snapshot.pausedByUser) {
                    StopAction.KEEP_PLAYING_BACKGROUND
                } else if (snapshot.isPlaying) {
                    StopAction.PAUSE_IN_BACKGROUND
                } else {
                    StopAction.NONE
                }
            }
        }
    }

    fun onActivityResumed(nowMs: Long) {
        if (snapshot.state == PipState.EXITING) {
            settleExitToIdle(keepFullscreen = snapshot.fullscreenActive)
        } else if (snapshot.interruptedByScreenLock && snapshot.state == PipState.IDLE) {
            snapshot = snapshot.copy(interruptedByScreenLock = false)
        }
        // Refresh cooldown guard if screen had just toggled off/on around exit (#56590)
        if (snapshot.lastScreenToggleWhileExitingMs > 0L &&
            (nowMs - snapshot.lastScreenToggleWhileExitingMs) > SCREEN_TOGGLE_COOLDOWN_MS
        ) {
            snapshot = snapshot.copy(lastScreenToggleWhileExitingMs = 0L)
        }
    }

    fun onScreenOff(nowMs: Long) {
        if (snapshot.state == PipState.EXITING) {
            snapshot = snapshot.copy(lastScreenToggleWhileExitingMs = nowMs)
        }
        if (snapshot.state == PipState.ACTIVE || snapshot.state == PipState.ENTERING) {
            snapshot = snapshot.copy(interruptedByScreenLock = true)
        }
    }

    fun onScreenUnlocked(nowMs: Long) {
        if (snapshot.state == PipState.EXITING) {
            snapshot = snapshot.copy(lastScreenToggleWhileExitingMs = nowMs)
        }
    }

    fun onFullscreenStateChanged(active: Boolean) {
        snapshot = snapshot.copy(fullscreenActive = active)
    }

    fun onPlaybackStateUpdated(isPlaying: Boolean) {
        snapshot = snapshot.copy(isPlaying = isPlaying)
    }

    fun onUserPlayPauseCommand(expectPlaying: Boolean) {
        snapshot = snapshot.copy(
            pausedByUser = !expectPlaying,
            isPlaying = expectPlaying
        )
    }

    fun onTabClosedOrNavigated(tabId: String): Boolean {
        val ownerTabId = snapshot.owner?.tabId
        if (ownerTabId != null && ownerTabId == tabId) {
            snapshot = Snapshot(lastExitElapsedMs = snapshot.lastExitElapsedMs)
            return true
        }
        return false
    }

    fun reset() {
        snapshot = Snapshot()
    }

    companion object {
        const val EXIT_REENTRY_COOLDOWN_MS = 450L
        const val SCREEN_TOGGLE_COOLDOWN_MS = 1200L
    }
}
