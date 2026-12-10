package com.evo.evorez.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PipSessionManagerTest {

    private val fsOwner = PipSessionManager.PipOwner(
        tabId = "tab-1",
        host = "m.youtube.com",
        presentation = PipSessionManager.PipPresentation.FULLSCREEN_CUSTOM_VIEW
    )

    private val inlineOwner = PipSessionManager.PipOwner(
        tabId = "tab-2",
        host = "vimeo.com",
        presentation = PipSessionManager.PipPresentation.INLINE_VIDEO
    )

    @Test
    fun standardManualPipLifecycleTransitionsCleanly() {
        val mgr = PipSessionManager()
        assertEquals(PipSessionManager.PipState.IDLE, mgr.current().state)

        assertTrue(mgr.requestEnter(fsOwner, isPlaying = true, nowMs = 1000L))
        assertEquals(PipSessionManager.PipState.ENTERING, mgr.current().state)
        assertFalse(mgr.requestEnter(inlineOwner, isPlaying = true, nowMs = 1050L))

        assertTrue(mgr.onSystemPipEntered(fallbackOwner = null, isPlaying = true, nowMs = 1100L))
        assertEquals(PipSessionManager.PipState.ACTIVE, mgr.current().state)
        assertEquals("tab-1", mgr.current().owner?.tabId)

        val exitClass = mgr.onSystemPipExited(
            nowMs = 2000L,
            appInForeground = true,
            screenInteractive = true
        )
        assertEquals(PipSessionManager.ExitClassification.RETURNED_TO_BROWSER, exitClass)
        assertEquals(PipSessionManager.PipState.EXITING, mgr.current().state)

        mgr.settleExitToIdle(keepFullscreen = true)
        assertEquals(PipSessionManager.PipState.IDLE, mgr.current().state)
        assertNull(mgr.current().owner)
        assertTrue(mgr.current().fullscreenActive)
    }

    @Test
    fun android12AutoEnterDirectlyTransitionsIdleToActive() {
        val mgr = PipSessionManager()
        assertTrue(mgr.onSystemPipEntered(fallbackOwner = fsOwner, isPlaying = true, nowMs = 5000L))
        assertEquals(PipSessionManager.PipState.ACTIVE, mgr.current().state)
        assertEquals("tab-1", mgr.current().owner?.tabId)
        assertTrue(mgr.current().fullscreenActive)
    }

    @Test
    fun rapidReentryWithinCooldownAfterExitIsBlocked() {
        val mgr = PipSessionManager()
        assertTrue(mgr.requestEnter(fsOwner, isPlaying = true, nowMs = 1000L))
        assertTrue(mgr.onSystemPipEntered(null, isPlaying = true, nowMs = 1050L))
        mgr.onSystemPipExited(nowMs = 2000L, appInForeground = false, screenInteractive = true)
        mgr.settleExitToIdle(keepFullscreen = false)

        // Immediate re-entry within 450ms cooldown must be rejected (#56590)
        assertFalse(mgr.requestEnter(fsOwner, isPlaying = true, nowMs = 2200L))
        assertFalse(mgr.onSystemPipEntered(fsOwner, isPlaying = true, nowMs = 2250L))

        // After cooldown elapses, entry succeeds again
        assertTrue(mgr.requestEnter(fsOwner, isPlaying = true, nowMs = 2600L))
    }

    @Test
    fun enterFailedRevertsToIdlePreservingFullscreen() {
        val mgr = PipSessionManager()
        assertTrue(mgr.requestEnter(fsOwner, isPlaying = true, nowMs = 1000L))
        mgr.onEnterFailed()
        assertEquals(PipSessionManager.PipState.IDLE, mgr.current().state)
        assertNull(mgr.current().owner)
        assertTrue(mgr.current().fullscreenActive)
    }

    @Test
    fun dismissPipWithStopPlaybackTearsDownFullscreen() {
        val mgr = PipSessionManager()
        assertTrue(mgr.requestEnter(fsOwner, isPlaying = true, nowMs = 1000L))
        assertTrue(mgr.onSystemPipEntered(null, isPlaying = true, nowMs = 1050L))

        val exitClass = mgr.onSystemPipExited(
            nowMs = 3000L,
            appInForeground = false,
            screenInteractive = true
        )
        assertEquals(PipSessionManager.ExitClassification.DISMISSED_BY_USER, exitClass)

        val stopAction = mgr.onActivityStopped(
            nowMs = 3050L,
            screenInteractive = true,
            backgroundAllowedForSite = true,
            continueOnScreenLock = false,
            dismissBehavior = MediaSettingsRepository.PipDismissBehavior.STOP_PLAYBACK
        )
        assertEquals(PipSessionManager.StopAction.STOP_PLAYBACK_AND_TEARDOWN_FULLSCREEN, stopAction)
        assertEquals(PipSessionManager.PipState.IDLE, mgr.current().state)
    }

    @Test
    fun dismissPipWithContinueBgAudioRequiresBackgroundAllowedForSite() {
        val mgr = PipSessionManager()
        assertTrue(mgr.requestEnter(fsOwner, isPlaying = true, nowMs = 1000L))
        assertTrue(mgr.onSystemPipEntered(null, isPlaying = true, nowMs = 1050L))
        mgr.onSystemPipExited(nowMs = 3000L, appInForeground = false, screenInteractive = true)

        val stopActionAllowed = mgr.onActivityStopped(
            nowMs = 3050L,
            screenInteractive = true,
            backgroundAllowedForSite = true,
            continueOnScreenLock = false,
            dismissBehavior = MediaSettingsRepository.PipDismissBehavior.CONTINUE_BACKGROUND_AUDIO
        )
        assertEquals(PipSessionManager.StopAction.EXIT_FULLSCREEN_AND_CONTINUE_BG_AUDIO, stopActionAllowed)

        // When site/global background playback is OFF, fallback must stop cleanly
        assertTrue(mgr.requestEnter(fsOwner, isPlaying = true, nowMs = 5000L))
        assertTrue(mgr.onSystemPipEntered(null, isPlaying = true, nowMs = 5050L))
        mgr.onSystemPipExited(nowMs = 6000L, appInForeground = false, screenInteractive = true)

        val stopActionBlocked = mgr.onActivityStopped(
            nowMs = 6050L,
            screenInteractive = true,
            backgroundAllowedForSite = false,
            continueOnScreenLock = false,
            dismissBehavior = MediaSettingsRepository.PipDismissBehavior.CONTINUE_BACKGROUND_AUDIO
        )
        assertEquals(PipSessionManager.StopAction.STOP_PLAYBACK_AND_TEARDOWN_FULLSCREEN, stopActionBlocked)
    }

    @Test
    fun screenLockPreservesSessionWhenScreenOffPlaybackDisabledAndKeepsPlayingWhenEnabled() {
        val mgr = PipSessionManager()
        assertTrue(mgr.requestEnter(fsOwner, isPlaying = true, nowMs = 1000L))
        assertTrue(mgr.onSystemPipEntered(null, isPlaying = true, nowMs = 1050L))

        val pausePreserve = mgr.onActivityStopped(
            nowMs = 2000L,
            screenInteractive = false,
            backgroundAllowedForSite = false,
            continueOnScreenLock = false,
            dismissBehavior = MediaSettingsRepository.PipDismissBehavior.STOP_PLAYBACK
        )
        assertEquals(PipSessionManager.StopAction.PAUSE_ON_LOCK_PRESERVE_SESSION, pausePreserve)
        assertTrue(mgr.current().interruptedByScreenLock)
        assertTrue(mgr.current().fullscreenActive)

        val keepLocked = mgr.onActivityStopped(
            nowMs = 2100L,
            screenInteractive = false,
            backgroundAllowedForSite = true,
            continueOnScreenLock = true,
            dismissBehavior = MediaSettingsRepository.PipDismissBehavior.STOP_PLAYBACK
        )
        assertEquals(PipSessionManager.StopAction.KEEP_PLAYING_LOCKED, keepLocked)
    }

    @Test
    fun intentionalUserPauseIsPreservedAcrossBackgrounding() {
        val mgr = PipSessionManager()
        mgr.onPlaybackStateUpdated(true)
        mgr.onUserPlayPauseCommand(expectPlaying = false)

        val stopAction = mgr.onActivityStopped(
            nowMs = 4000L,
            screenInteractive = false,
            backgroundAllowedForSite = true,
            continueOnScreenLock = true,
            dismissBehavior = MediaSettingsRepository.PipDismissBehavior.CONTINUE_BACKGROUND_AUDIO
        )
        assertEquals(PipSessionManager.StopAction.NONE, stopAction)
    }

    @Test
    fun closingOwningTabClearsPipSession() {
        val mgr = PipSessionManager()
        assertTrue(mgr.requestEnter(fsOwner, isPlaying = true, nowMs = 1000L))
        assertTrue(mgr.onSystemPipEntered(null, isPlaying = true, nowMs = 1050L))

        assertFalse(mgr.onTabClosedOrNavigated("other-tab"))
        assertTrue(mgr.isActive())

        assertTrue(mgr.onTabClosedOrNavigated("tab-1"))
        assertEquals(PipSessionManager.PipState.IDLE, mgr.current().state)
        assertNull(mgr.current().owner)
    }
}
