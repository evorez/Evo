package com.evo.evorez.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioInterruptionTrackerTest {

    @Test
    fun resumesOnceAfterExternalInterruptionWhenEnabledAndPlaying() {
        val tracker = AudioInterruptionTracker()
        tracker.onTabOrPlaybackState("tab-1", isPlaying = true)
        tracker.onExternalInterruptionStarted(resumeAfterInterruptionEnabled = true)
        tracker.onTabOrPlaybackState("tab-1", isPlaying = false)

        assertTrue(tracker.onExternalInterruptionEnded(resumeAfterInterruptionEnabled = true))
        // Second end call must not emit duplicate resume
        assertFalse(tracker.onExternalInterruptionEnded(resumeAfterInterruptionEnabled = true))
    }

    @Test
    fun neverResumesWhenSettingDisabled() {
        val tracker = AudioInterruptionTracker()
        tracker.onTabOrPlaybackState("tab-1", isPlaying = true)
        tracker.onExternalInterruptionStarted(resumeAfterInterruptionEnabled = false)
        tracker.onTabOrPlaybackState("tab-1", isPlaying = false)

        assertFalse(tracker.onExternalInterruptionEnded(resumeAfterInterruptionEnabled = false))
    }

    @Test
    fun neverResumesAfterIntentionalUserPause() {
        val tracker = AudioInterruptionTracker()
        tracker.onTabOrPlaybackState("tab-1", isPlaying = true)
        tracker.onExplicitUserPause()
        tracker.onTabOrPlaybackState("tab-1", isPlaying = false)
        tracker.onExternalInterruptionStarted(resumeAfterInterruptionEnabled = true)

        assertFalse(tracker.onExternalInterruptionEnded(resumeAfterInterruptionEnabled = true))
    }

    @Test
    fun neverResumesAfterHeadphonesDisconnected() {
        val tracker = AudioInterruptionTracker()
        tracker.onTabOrPlaybackState("tab-1", isPlaying = true)
        tracker.onHeadphonesDisconnected()
        tracker.onTabOrPlaybackState("tab-1", isPlaying = false)

        assertFalse(tracker.onExternalInterruptionEnded(resumeAfterInterruptionEnabled = true))
    }
}
