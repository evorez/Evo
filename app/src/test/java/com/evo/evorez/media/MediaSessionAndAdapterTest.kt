package com.evo.evorez.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun websiteAdapterClassifiesHostsAndAvoidsVisibilityOrFixedHacks() {
        assertEquals(
            WebsiteMediaAdapter.SiteProfile.YOUTUBE_MOBILE,
            WebsiteMediaAdapter.classifyHost("m.youtube.com")
        )
        assertEquals(
            WebsiteMediaAdapter.SiteProfile.YOUTUBE_DESKTOP,
            WebsiteMediaAdapter.classifyHost("www.youtube.com")
        )
        assertEquals(
            WebsiteMediaAdapter.SiteProfile.VIMEO,
            WebsiteMediaAdapter.classifyHost("player.vimeo.com")
        )
        assertEquals(
            WebsiteMediaAdapter.SiteProfile.DIRECT_MEDIA,
            WebsiteMediaAdapter.classifyHost("cdn.example.org", "https://cdn.example.org/video.mp4?token=1")
        )

        val ytScript = WebsiteMediaAdapter.buildClearDisablePipScript(WebsiteMediaAdapter.SiteProfile.YOUTUBE_MOBILE)
        assertNotNull(ytScript)
        assertTrue(ytScript!!.contains("disablePictureInPicture"))
        assertFalse(ytScript.contains("setInterval"))
        assertFalse(ytScript.contains("visibilityState"))

        assertNull(WebsiteMediaAdapter.buildClearDisablePipScript(WebsiteMediaAdapter.SiteProfile.GENERIC_HTML5))

        assertTrue(WebsiteMediaAdapter.INLINE_PIP_ISOLATION_CSS.contains("position: absolute"))
        assertFalse(WebsiteMediaAdapter.INLINE_PIP_ISOLATION_CSS.contains("position: fixed"))
    }
}
