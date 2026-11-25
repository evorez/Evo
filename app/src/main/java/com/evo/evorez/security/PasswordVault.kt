package com.evo.evorez.security

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.util.Locale
import java.util.UUID

/**
 * Android Keystore-backed encrypted credential store for Evo's built-in Password Manager.
 * Passwords are stored exclusively inside AES-256-GCM EncryptedSharedPreferences and are
 * never logged or persisted in plaintext.
 */
object PasswordVault {

    private const val PREFS_FILE_NAME = "evo_password_vault_v1"
    private const val KEY_CREDENTIALS_JSON = "credentials_json"
    private const val KEY_NEVER_DOMAINS = "never_domains"

    data class SavedCredential(
        val id: String,
        val domain: String,
        val originUrl: String,
        val username: String,
        val password: String,
        val createdAt: Long,
        val updatedAt: Long
    )

    enum class SaveOutcome {
        ADDED,
        UPDATED,
        ALREADY_EXISTS,
        INVALID
    }

    @Volatile
    private var cachedPrefs: SharedPreferences? = null
    private val vaultLock = Any()

    private fun getEncryptedPrefs(context: Context): SharedPreferences? {
        cachedPrefs?.let { return it }
        synchronized(vaultLock) {
            cachedPrefs?.let { return it }
            val appCtx = context.applicationContext
            return try {
                createEncryptedPrefs(appCtx).also { cachedPrefs = it }
            } catch (_: GeneralSecurityException) {
                // Only reset unreadable encrypted keystore blob if MasterKey was invalidated.
                runCatching {
                    appCtx.deleteSharedPreferences(PREFS_FILE_NAME)
                }
                runCatching {
                    createEncryptedPrefs(appCtx).also { cachedPrefs = it }
                }.getOrNull()
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun createEncryptedPrefs(appCtx: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(appCtx)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appCtx,
            PREFS_FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun normalizeDomain(rawUrlOrHost: String?): String {
        val raw = rawUrlOrHost?.trim()?.lowercase(Locale.US).orEmpty()
        if (raw.isEmpty()) return ""
        val host = if (raw.contains("://")) {
            try {
                Uri.parse(raw).host?.lowercase(Locale.US).orEmpty()
            } catch (_: Exception) {
                ""
            }
        } else {
            raw.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        }
        return host.trimEnd('.').removePrefix("www.")
    }

    fun isWebHttpUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return try {
            val uri = Uri.parse(url)
            val scheme = uri.scheme?.lowercase(Locale.US)
            (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    private fun domainsMatch(savedDomain: String, activeHost: String): Boolean {
        val a = normalizeDomain(savedDomain)
        val b = normalizeDomain(activeHost)
        if (a.isEmpty() || b.isEmpty()) return false
        return a == b || a.endsWith(".$b") || b.endsWith(".$a")
    }

    fun getAllCredentials(context: Context): List<SavedCredential> {
        synchronized(vaultLock) {
            return readListLocked(context).sortedByDescending { it.updatedAt }
        }
    }

    fun getCredentialsForHost(context: Context, urlOrHost: String?): List<SavedCredential> {
        val host = normalizeDomain(urlOrHost)
        if (host.isEmpty()) return emptyList()
        synchronized(vaultLock) {
            return readListLocked(context)
                .filter { domainsMatch(it.domain, host) }
                .sortedWith(
                    compareByDescending<SavedCredential> { it.domain == host }
                        .thenByDescending { it.updatedAt }
                )
        }
    }

    fun saveOrUpdateCredential(
        context: Context,
        pageUrl: String,
        username: String,
        password: String
    ): SaveOutcome {
        if (!isWebHttpUrl(pageUrl) || password.isEmpty()) return SaveOutcome.INVALID
        val domain = normalizeDomain(pageUrl)
        if (domain.isEmpty()) return SaveOutcome.INVALID
        val cleanUser = username.trim()
        val now = System.currentTimeMillis()
        synchronized(vaultLock) {
            val list = readListLocked(context).toMutableList()
            val idx = list.indexOfFirst {
                domainsMatch(it.domain, domain) && it.username.equals(cleanUser, ignoreCase = true)
            }
            if (idx >= 0) {
                val existing = list[idx]
                if (existing.password == password && existing.username == cleanUser) {
                    return SaveOutcome.ALREADY_EXISTS
                }
                list[idx] = existing.copy(
                    domain = domain,
                    originUrl = pageUrl,
                    username = cleanUser,
                    password = password,
                    updatedAt = now
                )
                writeListLocked(context, list)
                return SaveOutcome.UPDATED
            }
            list.add(
                SavedCredential(
                    id = UUID.randomUUID().toString(),
                    domain = domain,
                    originUrl = pageUrl,
                    username = cleanUser,
                    password = password,
                    createdAt = now,
                    updatedAt = now
                )
            )
            writeListLocked(context, list)
            return SaveOutcome.ADDED
        }
    }

    fun hasExactCredential(
        context: Context,
        urlOrHost: String?,
        username: String,
        password: String
    ): Boolean {
        val domain = normalizeDomain(urlOrHost)
        if (domain.isEmpty() || password.isEmpty()) return false
        val cleanUser = username.trim()
        synchronized(vaultLock) {
            return readListLocked(context).any {
                domainsMatch(it.domain, domain) &&
                    it.username.equals(cleanUser, ignoreCase = true) &&
                    it.password == password
            }
        }
    }

    fun deleteCredential(context: Context, id: String) {
        synchronized(vaultLock) {
            val updated = readListLocked(context).filterNot { it.id == id }
            writeListLocked(context, updated)
        }
    }

    fun deleteAllCredentials(context: Context) {
        synchronized(vaultLock) {
            writeListLocked(context, emptyList())
        }
    }

    fun isDomainNeverSaved(context: Context, urlOrHost: String?): Boolean {
        val domain = normalizeDomain(urlOrHost)
        if (domain.isEmpty()) return false
        synchronized(vaultLock) {
            return getNeverSavedDomainsLocked(context).any { domainsMatch(it, domain) }
        }
    }

    fun markDomainNeverSaved(context: Context, urlOrHost: String?) {
        val domain = normalizeDomain(urlOrHost)
        if (domain.isEmpty()) return
        synchronized(vaultLock) {
            val prefs = getEncryptedPrefs(context) ?: return
            val updated = getNeverSavedDomainsLocked(context).toMutableSet()
            updated.add(domain)
            prefs.edit().putStringSet(KEY_NEVER_DOMAINS, updated).apply()
        }
    }

    fun getNeverSavedDomains(context: Context): Set<String> {
        synchronized(vaultLock) {
            return getNeverSavedDomainsLocked(context).toSortedSet()
        }
    }

    fun removeNeverSavedDomain(context: Context, domain: String) {
        val clean = normalizeDomain(domain)
        if (clean.isEmpty()) return
        synchronized(vaultLock) {
            val prefs = getEncryptedPrefs(context) ?: return
            val updated = getNeverSavedDomainsLocked(context).toMutableSet()
            updated.remove(clean)
            prefs.edit().putStringSet(KEY_NEVER_DOMAINS, updated).apply()
        }
    }

    fun clearNeverSavedDomains(context: Context) {
        synchronized(vaultLock) {
            val prefs = getEncryptedPrefs(context) ?: return
            prefs.edit().remove(KEY_NEVER_DOMAINS).apply()
        }
    }

    private fun getNeverSavedDomainsLocked(context: Context): Set<String> {
        val prefs = getEncryptedPrefs(context) ?: return emptySet()
        return prefs.getStringSet(KEY_NEVER_DOMAINS, emptySet())
            ?.mapNotNull { normalizeDomain(it).takeIf { d -> d.isNotEmpty() } }
            ?.toSet()
            ?: emptySet()
    }

    private fun readListLocked(context: Context): List<SavedCredential> {
        val prefs = getEncryptedPrefs(context) ?: return emptyList()
        val raw = prefs.getString(KEY_CREDENTIALS_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<SavedCredential>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val domain = obj.optString("domain").takeIf { it.isNotBlank() } ?: continue
                val password = obj.optString("password")
                if (password.isEmpty()) continue
                out.add(
                    SavedCredential(
                        id = id,
                        domain = domain,
                        originUrl = obj.optString("originUrl", "https://$domain"),
                        username = obj.optString("username", ""),
                        password = password,
                        createdAt = obj.optLong("createdAt", 0L),
                        updatedAt = obj.optLong("updatedAt", 0L)
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeListLocked(context: Context, list: List<SavedCredential>) {
        val prefs = getEncryptedPrefs(context) ?: return
        val arr = JSONArray()
        for (item in list) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("domain", item.domain)
                    put("originUrl", item.originUrl)
                    put("username", item.username)
                    put("password", item.password)
                    put("createdAt", item.createdAt)
                    put("updatedAt", item.updatedAt)
                }
            )
        }
        prefs.edit().putString(KEY_CREDENTIALS_JSON, arr.toString()).apply()
    }
}
