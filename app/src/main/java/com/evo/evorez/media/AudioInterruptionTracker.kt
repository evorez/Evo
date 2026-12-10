package com.evo.evorez.media

/**
 * Pure Kotlin tracker for temporary audio interruptions (calls, assistant, transient duck/pause)
 * and MediaSession capability flags.
 *
 * Guarantees:
 * - Intentional user pauses NEVER auto-resume.
 * - Headphone disconnects (ACTION_AUDIO_BECOMING_NOISY) NEVER auto-resume.
 * - Only one resume attempt is emitted when an external interruption ends and
 *   [resumeAfterInterruptionEnabled] is true.
 */
class AudioInterruptionTracker {

    private var activeTabId: String = ""
    private var playingNow: Boolean = false
    private var pausedByUser: Boolean = false
    private var externalInterruptionActive: Boolean = false
    private var shouldResumeWhenCleared: Boolean = false
    private var lastPauseFromHeadphones: Boolean = false

    fun onTabOrPlaybackState(tabId: String, isPlaying: Boolean) {
        if (tabId != activeTabId) {
            activeTabId = tabId
            playingNow = isPlaying
            pausedByUser = false
            externalInterruptionActive = false
            shouldResumeWhenCleared = false
            lastPauseFromHeadphones = false
            return
        }
        val wasPlaying = playingNow
        playingNow = isPlaying
        if (isPlaying) {
            // Playback resumed (either user or automatic)
            pausedByUser = false
            shouldResumeWhenCleared = false
            lastPauseFromHeadphones = false
        } else if (wasPlaying && externalInterruptionActive && !pausedByUser && !lastPauseFromHeadphones) {
            shouldResumeWhenCleared = true
        }
    }

    fun onExplicitUserPause() {
        pausedByUser = true
        shouldResumeWhenCleared = false
    }

    fun onExplicitUserPlay() {
        pausedByUser = false
        lastPauseFromHeadphones = false
    }

    fun onHeadphonesDisconnected() {
        lastPauseFromHeadphones = true
        shouldResumeWhenCleared = false
    }

    fun onExternalInterruptionStarted(resumeAfterInterruptionEnabled: Boolean) {
        externalInterruptionActive = true
        if (resumeAfterInterruptionEnabled && playingNow && !pausedByUser && !lastPauseFromHeadphones) {
            shouldResumeWhenCleared = true
        }
    }

    /**
     * Returns true if playback should be resumed once because a temporary interruption ended
     * while the user had not intentionally paused.
     */
    fun onExternalInterruptionEnded(resumeAfterInterruptionEnabled: Boolean): Boolean {
        externalInterruptionActive = false
        val resume = resumeAfterInterruptionEnabled &&
            shouldResumeWhenCleared &&
            !pausedByUser &&
            !lastPauseFromHeadphones &&
            !playingNow
        shouldResumeWhenCleared = false
        return resume
    }

    fun reset() {
        activeTabId = ""
        playingNow = false
        pausedByUser = false
        externalInterruptionActive = false
        shouldResumeWhenCleared = false
        lastPauseFromHeadphones = false
    }
}
