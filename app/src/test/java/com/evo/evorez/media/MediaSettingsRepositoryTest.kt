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
        assertEquals(10, repo.seekIntervalSeconds)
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
        assertFalse(repo.isContinueOnScreenLockEffective())

        repo.continueOnScreenLock = true
        assertFalse(repo.isContinueOnScreenLockEffective())
        repo.backgroundPlaybackEnabled = true
        assertTrue(repo.isContinueOnScreenLockEffective())
    }

    @Test
    fun perSitePoliciesNormalizeHostsAndOverrideGlobalDefaults() {
        val repo = createRepo()
        assertFalse(repo.isBackgroundPlaybackAllowedForHost("youtube.com"))

        repo.setSiteBackgroundPolicy("https://music.youtube.com/watch", MediaSettingsRepository.SiteMediaPolicy.ALLOW)

        assertTrue(repo.isBackgroundPlaybackAllowedForHost("music.youtube.com"))
        assertEquals(1, repo.getAllSiteBackgroundOverrides().size)

        repo.resetWebsiteMediaPreferences()
        assertTrue(repo.getAllSiteBackgroundOverrides().isEmpty())
        assertFalse(repo.isBackgroundPlaybackAllowedForHost("music.youtube.com"))
    }

    @Test
    fun resetAllRestoresGlobalsAndSiteOverrides() {
        val repo = createRepo()
        repo.seekIntervalSeconds = 30
        repo.backgroundPlaybackEnabled = true
        repo.continueOnScreenLock = true
        repo.diagnosticsEnabled = true
        repo.setSiteBackgroundPolicy("example.com", MediaSettingsRepository.SiteMediaPolicy.ALLOW)

        repo.resetAllMediaSettings()

        assertEquals(10, repo.seekIntervalSeconds)
        assertFalse(repo.backgroundPlaybackEnabled)
        assertFalse(repo.continueOnScreenLock)
        assertFalse(repo.diagnosticsEnabled)
        assertTrue(repo.getAllSiteBackgroundOverrides().isEmpty())
    }
}
