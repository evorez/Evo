package com.evo.evorez.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSessionAndAdapterTest {

    @Test
    fun liveStreamOmitsSeekActionsWhileSeekableMediaIncludesThem() {
        val vodMask = MediaSessionContract.computeSupportedActionsMask(isSeekable = true)
        assertTrue((vodMask and MediaSessionContract.ACTION_SEEK_TO) != 0L)
        assertTrue((vodMask and MediaSessionContract.ACTION_REWIND) != 0L)
        assertTrue((vodMask and MediaSessionContract.ACTION_FAST_FORWARD) != 0L)
        assertTrue((vodMask and MediaSessionContract.ACTION_PLAY_PAUSE) != 0L)

        val liveMask = MediaSessionContract.computeSupportedActionsMask(isSeekable = false)
        assertEquals(0L, liveMask and MediaSessionContract.ACTION_SEEK_TO)
        assertEquals(0L, liveMask and MediaSessionContract.ACTION_REWIND)
        assertEquals(0L, liveMask and MediaSessionContract.ACTION_FAST_FORWARD)
        assertTrue((liveMask and MediaSessionContract.ACTION_PLAY_PAUSE) != 0L)
    }

    @Test
    fun incognitoRedactsMetadataAndArtwork() {
        val meta = MediaSessionContract.resolveMetadata(
            isIncognito = true,
            mediaTitle = "Secret Video",
            mediaArtist = "Channel",
            host = "youtube.com",
            durationSec = 120f,
            defaultTitle = "Playing media",
            incognitoTitle = "Private playback",
            incognitoSubtitle = "Incognito tab",
            appName = "Evo"
        )
        assertEquals("Private playback", meta.title)
        assertEquals("Incognito tab", meta.artist)
        assertEquals(-1L, meta.durationMs)
        assertFalse(meta.includeArtwork)
    }
}
