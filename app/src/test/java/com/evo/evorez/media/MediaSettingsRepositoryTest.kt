package com.evo.evorez.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSettingsRepositoryTest {

    private class InMemoryStore : MediaSettingsRepository.Store {
        private val booleans = mutableMapOf<String, Boolean>()
        private val ints = mutableMapOf<String, Int>()
        private val strings = mutableMapOf<String, String?>()
        private val stringSets = mutableMapOf<String, Set<String>>()

        override fun getBoolean(key: String, defaultValue: Boolean): Boolean = booleans[key] ?: defaultValue
        override fun putBoolean(key: String, value: Boolean) { booleans[key] = value }
        override fun getInt(key: String, defaultValue: Int): Int = ints[key] ?: defaultValue
        override fun putInt(key: String, value: Int) { ints[key] = value }
        override fun getString(key: String, defaultValue: String?): String? = strings[key] ?: defaultValue
        override fun putString(key: String, value: String?) { strings[key] = value }
        override fun getStringSet(key: String): Set<String> = stringSets[key] ?: emptySet()
        override fun putStringSet(key: String, values: Set<String>) { stringSets[key] = values }
        override fun remove(keys: Collection<String>) {
            keys.forEach {
                booleans.remove(it)
                ints.remove(it)
                strings.remove(it)
                stringSets.remove(it)
            }
        }
    }

    private fun createRepo(): MediaSettingsRepository {
        val global = InMemoryStore()
        val profile = InMemoryStore()
        return MediaSettingsRepository(global) { profile }
    }

    @Test
    fun recommendedDefaultsMatchSpecification() {
        val repo = createRepo()
        assertTrue(repo.pipEnabled)
        assertTrue(repo.automaticPipEnabled)
        assertTrue(repo.manualPipButtonEnabled)
        assertEquals(MediaSettingsRepository.PipActivationMode.FULLSCREEN_ONLY, repo.pipActivationMode)
        assertEquals(10, repo.seekIntervalSeconds)
        assertEquals(MediaSettingsRepository.PipDismissBehavior.STOP_PLAYBACK, repo.pipDismissBehavior)

        assertFalse(repo.backgroundPlaybackEnabled)
        assertFalse(repo.continueOnScreenLock)
        assertTrue(repo.mediaNotificationsEnabled)
        assertTrue(repo.pauseOnHeadphonesDisconnect)
        assertFalse(repo.resumeAfterAudioInterruption)
        assertFalse(repo.diagnosticsEnabled)
    }

    @Test
    fun seekIntervalClampsToAllowedValues() {
        val repo = createRepo()
        repo.seekIntervalSeconds = 7
        assertEquals(5, repo.seekIntervalSeconds)

        repo.seekIntervalSeconds = 12
        assertEquals(10, repo.seekIntervalSeconds)

        repo.seekIntervalSeconds = 26
        assertEquals(30, repo.seekIntervalSeconds)
    }

    @Test
    fun dependentEffectiveFlagsRespectParentSettings() {
        val repo = createRepo()
        assertTrue(repo.isAutomaticPipEffective())
        assertTrue(repo.isManualPipButtonEffective())
        assertFalse(repo.isContinueOnScreenLockEffective())

        repo.pipActivationMode = MediaSettingsRepository.PipActivationMode.MANUAL_ONLY
        assertFalse(repo.isAutomaticPipEffective())

        repo.pipActivationMode = MediaSettingsRepository.PipActivationMode.ANY_ELIGIBLE_VIDEO
        assertEquals(MediaSettingsRepository.PipActivationMode.FULLSCREEN_ONLY, repo.pipActivationMode)

        repo.pipActivationMode = MediaSettingsRepository.PipActivationMode.FULLSCREEN_ONLY
        repo.pipEnabled = false
        assertFalse(repo.isAutomaticPipEffective())
        assertFalse(repo.isManualPipButtonEffective())

        repo.continueOnScreenLock = true
        assertFalse(repo.isContinueOnScreenLockEffective())
        repo.backgroundPlaybackEnabled = true
        assertTrue(repo.isContinueOnScreenLockEffective())
    }

    @Test
    fun perSitePoliciesNormalizeHostsAndOverrideGlobalDefaults() {
        val repo = createRepo()
        assertTrue(repo.isPipAllowedForHost("https://www.YouTube.com/watch?v=123"))
        assertFalse(repo.isBackgroundPlaybackAllowedForHost("youtube.com"))

        repo.setSitePipPolicy("www.youtube.com", MediaSettingsRepository.SiteMediaPolicy.BLOCK)
        repo.setSiteBackgroundPolicy("https://music.youtube.com/watch", MediaSettingsRepository.SiteMediaPolicy.ALLOW)

        assertFalse(repo.isPipAllowedForHost("youtube.com"))
        assertTrue(repo.isBackgroundPlaybackAllowedForHost("music.youtube.com"))
        assertEquals(1, repo.getAllSitePipOverrides().size)
        assertEquals(1, repo.getAllSiteBackgroundOverrides().size)

        repo.resetWebsiteMediaPreferences()
        assertTrue(repo.getAllSitePipOverrides().isEmpty())
        assertTrue(repo.getAllSiteBackgroundOverrides().isEmpty())
        assertTrue(repo.isPipAllowedForHost("youtube.com"))
        assertFalse(repo.isBackgroundPlaybackAllowedForHost("music.youtube.com"))
    }

    @Test
    fun resetAllRestoresGlobalsAndSiteOverrides() {
        val repo = createRepo()
        repo.pipEnabled = false
        repo.seekIntervalSeconds = 30
        repo.backgroundPlaybackEnabled = true
        repo.diagnosticsEnabled = true
        repo.setSitePipPolicy("vimeo.com", MediaSettingsRepository.SiteMediaPolicy.BLOCK)

        repo.resetAllMediaSettings()

        assertTrue(repo.pipEnabled)
        assertEquals(10, repo.seekIntervalSeconds)
        assertFalse(repo.backgroundPlaybackEnabled)
        assertFalse(repo.diagnosticsEnabled)
        assertTrue(repo.getAllSitePipOverrides().isEmpty())
    }
}
