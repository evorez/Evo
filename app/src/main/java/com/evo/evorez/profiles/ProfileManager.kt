package com.evo.evorez.profiles

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.util.Log
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.IconCompat
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.evo.evorez.FastDownloadEngine
import com.evo.evorez.LauncherActivity
import com.evo.evorez.PrefsManager
import com.evo.evorez.TabSessionStore
import com.evo.evorez.browser.SiteShortcutHelper
import com.evo.evorez.data.db.BrowserDatabase
import com.evo.evorez.security.PasswordVault
import com.evo.evorez.ui.FontManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom

object ProfileManager {

    const val LOG_TAG = "EvoProfile"
    const val DEFAULT_PROFILE_ID = "default"
    const val DEFAULT_PROFILE_NAME = "Default"
    const val DEFAULT_COLOR_HEX = "#0A66C2"
    const val ACTION_OPEN_PROFILE = "com.evo.evorez.ACTION_OPEN_PROFILE"
    const val EXTRA_PROFILE_ID = "extra_profile_id"
    private const val PREFS_FILE = "evo_profiles_v1"
    private const val KEY_PROFILES_JSON = "profiles_json"
    private const val KEY_ACTIVE_ID = "active_profile_id"
    private const val KEY_PENDING_WEBVIEW_DELETES = "pending_webview_profile_deletes"
    private val ID_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789".toCharArray()
    private val rng = SecureRandom()

    val PALETTE_HEX = listOf(
        "#0A66C2",
        "#1E8E3E",
        "#C25E00",
        "#8E24AA",
        "#D91B48",
        "#007C91",
        "#FFD60A",
        "#5E5CE6"
    )

    val PRESET_EMOJIS = listOf(
        "",
        "💼",
        "🏠",
        "🎮",
        "📚",
        "🛒",
        "🧪",
        "🎨",
        "⚡"
    )

    data class BrowserProfile(
        val id: String,
        val name: String,
        val emoji: String = "",
        val colorHex: String = DEFAULT_COLOR_HEX,
        val createdAt: Long = 0L
    ) {
        val isDefault: Boolean
            get() = id == DEFAULT_PROFILE_ID

        val webViewProfileName: String
            get() = if (isDefault) Profile.DEFAULT_PROFILE_NAME else "p_$id"

        val colorInt: Int
            get() = try {
                Color.parseColor(colorHex)
            } catch (_: Exception) {
                Color.parseColor(DEFAULT_COLOR_HEX)
            }

        val avatarGlyph: String
            get() {
                val trimmedEmoji = emoji.trim()
                if (trimmedEmoji.isNotEmpty()) {
                    val cp = trimmedEmoji.codePointAt(0)
                    return String(Character.toChars(cp))
                }
                val ch = name.trim().firstOrNull()?.uppercaseChar() ?: 'E'
                return ch.toString()
            }
    }

    data class SelfTestResult(
        val passed: Boolean,
        val summary: String
    )

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
    }

    fun isMultiProfileSupported(): Boolean {
        return try {
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        } catch (_: Throwable) {
            false
        }
    }

    fun webViewProfileName(profileId: String): String {
        val clean = sanitizeProfileId(profileId)
        return if (clean == DEFAULT_PROFILE_ID) Profile.DEFAULT_PROFILE_NAME else "p_$clean"
    }

    fun sanitizeProfileId(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == DEFAULT_PROFILE_ID) return DEFAULT_PROFILE_ID
        val valid = trimmed.length == 8 && trimmed.all { it in 'a'..'z' || it in '0'..'9' }
        return if (valid) trimmed else DEFAULT_PROFILE_ID
    }

    fun logSafe(message: String) {
        Log.d(LOG_TAG, message)
    }

    fun getProfiles(context: Context): List<BrowserProfile> {
        val p = prefs(context)
        val raw = p.getString(KEY_PROFILES_JSON, null)
        val list = mutableListOf<BrowserProfile>()
        val seenIds = HashSet<String>()

        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val rawId = obj.optString("id", "")
                    val id = if (rawId == DEFAULT_PROFILE_ID) DEFAULT_PROFILE_ID else sanitizeProfileId(rawId)
                    if (rawId != DEFAULT_PROFILE_ID && id == DEFAULT_PROFILE_ID) continue
                    if (!seenIds.add(id)) continue
                    val defaultName = if (id == DEFAULT_PROFILE_ID) DEFAULT_PROFILE_NAME else "Profile"
                    val name = obj.optString("name", defaultName).trim().ifEmpty { defaultName }
                    val emoji = obj.optString("emoji", "")
                    val colorHex = obj.optString("color", DEFAULT_COLOR_HEX).ifBlank { DEFAULT_COLOR_HEX }
                    val createdAt = obj.optLong("createdAt", 0L)
                    list.add(
                        BrowserProfile(
                            id = id,
                            name = name,
                            emoji = emoji,
                            colorHex = colorHex,
                            createdAt = createdAt
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }

        if (DEFAULT_PROFILE_ID !in seenIds) {
            list.add(
                0,
                BrowserProfile(
                    id = DEFAULT_PROFILE_ID,
                    name = DEFAULT_PROFILE_NAME,
                    emoji = "",
                    colorHex = DEFAULT_COLOR_HEX,
                    createdAt = 0L
                )
            )
        } else {
            val defIdx = list.indexOfFirst { it.id == DEFAULT_PROFILE_ID }
            if (defIdx > 0) {
                val defProfile = list.removeAt(defIdx)
                list.add(0, defProfile)
            }
        }

        if (!isMultiProfileSupported()) {
            return listOf(list.first())
        }
        return list
    }

    private fun saveProfiles(context: Context, list: List<BrowserProfile>, commitSync: Boolean = false) {
        val arr = JSONArray()
        list.forEach { profile ->
            arr.put(
                JSONObject().apply {
                    put("id", profile.id)
                    put("name", profile.name)
                    put("emoji", profile.emoji)
                    put("color", profile.colorHex)
                    put("createdAt", profile.createdAt)
                }
            )
        }
        val editor = prefs(context).edit().putString(KEY_PROFILES_JSON, arr.toString())
        if (commitSync) editor.commit() else editor.apply()
    }

    fun getActiveProfileId(context: Context): String {
        if (!isMultiProfileSupported()) return DEFAULT_PROFILE_ID
        val stored = prefs(context).getString(KEY_ACTIVE_ID, DEFAULT_PROFILE_ID) ?: DEFAULT_PROFILE_ID
        if (stored == DEFAULT_PROFILE_ID) return DEFAULT_PROFILE_ID
        val profiles = getProfiles(context)
        return if (profiles.any { it.id == stored }) stored else DEFAULT_PROFILE_ID
    }

    fun getActiveProfile(context: Context): BrowserProfile {
        val activeId = getActiveProfileId(context)
        val profiles = getProfiles(context)
        return profiles.firstOrNull { it.id == activeId } ?: profiles.first()
    }

    fun getProfileById(context: Context, id: String): BrowserProfile? {
        return getProfiles(context).firstOrNull { it.id == id }
    }

    fun setActiveProfileId(context: Context, profileId: String): Boolean {
        val target = if (!isMultiProfileSupported()) {
            DEFAULT_PROFILE_ID
        } else {
            val profiles = getProfiles(context)
            if (profiles.any { it.id == profileId }) profileId else DEFAULT_PROFILE_ID
        }
        val ok = prefs(context).edit().putString(KEY_ACTIVE_ID, target).commit()
        logSafe("switch activeId=$target persisted=$ok")
        return ok
    }

    fun createProfile(
        context: Context,
        name: String,
        emoji: String = "",
        colorHex: String = DEFAULT_COLOR_HEX
    ): BrowserProfile? {
        if (!isMultiProfileSupported()) {
            logSafe("create blocked: MULTI_PROFILE unsupported")
            return null
        }
        val cleanName = name.trim().take(32).ifEmpty { "Profile" }
        val existing = getProfiles(context).toMutableList()
        val existingIds = existing.map { it.id }.toHashSet()
        var candidateId: String
        do {
            val sb = StringBuilder(8)
            for (i in 0 until 8) {
                sb.append(ID_CHARS[rng.nextInt(ID_CHARS.size)])
            }
            candidateId = sb.toString()
        } while (candidateId in existingIds || candidateId == DEFAULT_PROFILE_ID)

        val safeColor = if (colorHex in PALETTE_HEX) colorHex else DEFAULT_COLOR_HEX
        val created = BrowserProfile(
            id = candidateId,
            name = cleanName,
            emoji = emoji.trim(),
            colorHex = safeColor,
            createdAt = System.currentTimeMillis()
        )
        existing.add(created)
        saveProfiles(context, existing, commitSync = true)
        logSafe("created id=$candidateId count=${existing.size}")
        return created
    }

    fun renameProfile(context: Context, profileId: String, newName: String): Boolean {
        val clean = newName.trim().take(32)
        if (clean.isEmpty()) return false
        val list = getProfiles(context).toMutableList()
        val idx = list.indexOfFirst { it.id == profileId }
        if (idx < 0) return false
        list[idx] = list[idx].copy(name = clean)
        saveProfiles(context, list, commitSync = true)
        logSafe("renamed id=$profileId")
        return true
    }

    fun updateProfileAppearance(
        context: Context,
        profileId: String,
        emoji: String,
        colorHex: String
    ): Boolean {
        val list = getProfiles(context).toMutableList()
        val idx = list.indexOfFirst { it.id == profileId }
        if (idx < 0) return false
        val safeColor = if (colorHex in PALETTE_HEX) colorHex else list[idx].colorHex
        list[idx] = list[idx].copy(emoji = emoji.trim(), colorHex = safeColor)
        saveProfiles(context, list, commitSync = true)
        logSafe("updated appearance id=$profileId")
        return true
    }

    fun prunePendingWebViewProfiles(context: Context) {
        val sp = prefs(context)
        val pending = sp.getStringSet(KEY_PENDING_WEBVIEW_DELETES, null)?.toMutableSet() ?: return
        if (pending.isEmpty()) return
        if (!isMultiProfileSupported()) return
        val remaining = mutableSetOf<String>()
        try {
            val store = ProfileStore.getInstance()
            for (wvName in pending) {
                if (wvName == Profile.DEFAULT_PROFILE_NAME) continue
                try {
                    store.deleteProfile(wvName)
                    logSafe("pruned deferred WebView profile name=$wvName")
                } catch (_: IllegalStateException) {
                    remaining.add(wvName)
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
            return
        }
        sp.edit().putStringSet(KEY_PENDING_WEBVIEW_DELETES, remaining).apply()
    }

    fun deleteProfileDataAndRegistry(context: Context, profileId: String): Boolean {
        val clean = sanitizeProfileId(profileId)
        if (clean == DEFAULT_PROFILE_ID) return false
        val appCtx = context.applicationContext
        val list = getProfiles(appCtx).toMutableList()
        val target = list.firstOrNull { it.id == clean } ?: return false
        val wvName = target.webViewProfileName

        list.removeAll { it.id == clean }
        saveProfiles(appCtx, list, commitSync = true)
        if (getActiveProfileId(appCtx) == clean) {
            setActiveProfileId(appCtx, DEFAULT_PROFILE_ID)
        }

        // Wipe Evo-managed per-profile data immediately.
        runCatching { BrowserDatabase.closeForProfile(clean) }
        runCatching { appCtx.deleteDatabase(BrowserDatabase.dbNameForProfile(clean)) }
        runCatching { PasswordVault.deleteForProfile(appCtx, clean) }
        runCatching { TabSessionStore.clearSessionBlocking(appCtx, clean) }
        runCatching { PrefsManager(appCtx).clearProfileData(clean) }
        runCatching { FastDownloadEngine.removeProfileItemsFromMemory(appCtx, clean) }
        runCatching { File(appCtx.filesDir, "profiles/$clean").deleteRecursively() }
        runCatching { ShortcutManagerCompat.removeDynamicShortcuts(appCtx, listOf("profile_$clean")) }

        // Wipe Chromium WebView profile on disk if unloaded; otherwise wipe cookies/storage & defer disk removal.
        if (isMultiProfileSupported()) {
            var deletedNow = false
            try {
                ProfileStore.getInstance().deleteProfile(wvName)
                deletedNow = true
            } catch (_: IllegalStateException) {
                deletedNow = false
            } catch (_: Throwable) {
                deletedNow = false
            }
            if (!deletedNow) {
                runCatching {
                    val cm = getCookieManager(clean)
                    cm.removeAllCookies { runCatching { cm.flush() } }
                }
                runCatching { getWebStorage(clean).deleteAllData() }
                runCatching { getGeolocationPermissions(clean).clearAll() }
                val sp = prefs(appCtx)
                val pending = (sp.getStringSet(KEY_PENDING_WEBVIEW_DELETES, emptySet()) ?: emptySet()).toMutableSet()
                pending.add(wvName)
                sp.edit().putStringSet(KEY_PENDING_WEBVIEW_DELETES, pending).commit()
            }
            logSafe("deleted id=$clean webViewDeletedNow=$deletedNow")
        } else {
            logSafe("deleted id=$clean multiSupported=false")
        }
        return true
    }

    fun syncDynamicProfileShortcuts(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val appCtx = context.applicationContext
        try {
            val profiles = getProfiles(appCtx)
            if (profiles.size <= 1) {
                ShortcutManagerCompat.setDynamicShortcuts(appCtx, emptyList())
                return
            }
            val maxTotal = ShortcutManagerCompat.getMaxShortcutCountPerActivity(appCtx).coerceAtLeast(3)
            val staticCount = 3
            val maxDynamic = (maxTotal - staticCount).coerceIn(1, 3)
            val targets = profiles.filter { !it.isDefault }.take(maxDynamic)
            val shortcuts = targets.map { profile ->
                val intent = Intent(appCtx, LauncherActivity::class.java).apply {
                    action = ACTION_OPEN_PROFILE
                    putExtra(EXTRA_PROFILE_ID, profile.id)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                val bmp = createAvatarBitmap(appCtx, profile, 128)
                ShortcutInfoCompat.Builder(appCtx, "profile_${profile.id}")
                    .setShortLabel(profile.name.take(24))
                    .setLongLabel("Open ${profile.name}")
                    .setIcon(IconCompat.createWithBitmap(bmp))
                    .setIntent(intent)
                    .build()
            }
            ShortcutManagerCompat.setDynamicShortcuts(appCtx, shortcuts)
        } catch (t: Throwable) {
            logSafe("syncDynamicProfileShortcuts failed err=${t.javaClass.simpleName}")
        }
    }

    fun requestPinProfileShortcut(context: Context, profile: BrowserProfile): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        val intent = Intent(context, LauncherActivity::class.java).apply {
            action = ACTION_OPEN_PROFILE
            putExtra(EXTRA_PROFILE_ID, profile.id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val bmp = createAvatarBitmap(context, profile, 192)
        val shortcut = ShortcutInfoCompat.Builder(context, "pin_profile_${profile.id}")
            .setShortLabel(profile.name.take(24))
            .setLongLabel("Evo · ${profile.name}")
            .setIcon(IconCompat.createWithBitmap(bmp))
            .setIntent(intent)
            .build()
        val cb = SiteShortcutHelper.createPinCallbackSender(context, ("pin_profile_${profile.id}").hashCode())
        return ShortcutManagerCompat.requestPinShortcut(context, shortcut, cb.intentSender)
    }

    fun resolveWebViewProfile(profileId: String): Profile? {
        if (!isMultiProfileSupported()) return null
        val name = webViewProfileName(profileId)
        return try {
            val store = ProfileStore.getInstance()
            if (name == Profile.DEFAULT_PROFILE_NAME) {
                store.getProfile(Profile.DEFAULT_PROFILE_NAME) ?: store.getOrCreateProfile(Profile.DEFAULT_PROFILE_NAME)
            } else {
                store.getOrCreateProfile(name)
            }
        } catch (t: Throwable) {
            logSafe("resolveWebViewProfile failed id=$profileId err=${t.javaClass.simpleName}")
            null
        }
    }

    fun bindWebViewToProfile(webView: WebView, profileId: String): Boolean {
        if (profileId == DEFAULT_PROFILE_ID) return true
        if (!isMultiProfileSupported()) return false
        val name = webViewProfileName(profileId)
        return try {
            WebViewCompat.setProfile(webView, name)
            true
        } catch (e: IllegalStateException) {
            logSafe("setProfile IllegalStateException id=$profileId")
            false
        } catch (e: UnsupportedOperationException) {
            logSafe("setProfile UnsupportedOperationException id=$profileId")
            false
        } catch (t: Throwable) {
            logSafe("setProfile error id=$profileId err=${t.javaClass.simpleName}")
            false
        }
    }

    fun getCookieManager(profileId: String): CookieManager {
        if (isMultiProfileSupported()) {
            resolveWebViewProfile(profileId)?.let { profile ->
                try {
                    return profile.cookieManager
                } catch (_: Throwable) {
                }
            }
        }
        return CookieManager.getInstance()
    }

    fun getWebStorage(profileId: String): WebStorage {
        if (isMultiProfileSupported()) {
            resolveWebViewProfile(profileId)?.let { profile ->
                try {
                    return profile.webStorage
                } catch (_: Throwable) {
                }
            }
        }
        return WebStorage.getInstance()
    }

    fun getGeolocationPermissions(profileId: String): GeolocationPermissions {
        if (isMultiProfileSupported()) {
            resolveWebViewProfile(profileId)?.let { profile ->
                try {
                    return profile.geolocationPermissions
                } catch (_: Throwable) {
                }
            }
        }
        return GeolocationPermissions.getInstance()
    }

    fun contrastForegroundFor(bgColor: Int): Int {
        val whiteContrast = ColorUtils.calculateContrast(Color.WHITE, bgColor)
        val blackContrast = ColorUtils.calculateContrast(Color.BLACK, bgColor)
        return if (whiteContrast >= blackContrast) Color.WHITE else Color.BLACK
    }

    fun createAvatarBitmap(context: Context, profile: BrowserProfile, sizePx: Int): Bitmap {
        val dim = sizePx.coerceAtLeast(24)
        val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bg = profile.colorInt
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bg
        }
        val r = dim / 2f
        canvas.drawCircle(r, r, r, bgPaint)

        val glyph = profile.avatarGlyph
        val isEmoji = profile.emoji.trim().isNotEmpty()
        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = contrastForegroundFor(bg)
            textSize = if (isEmoji) dim * 0.48f else dim * 0.44f
            typeface = FontManager.resolveTypeface(context, PrefsManager(context).appFont, weight = 700)
            textAlign = Paint.Align.CENTER
        }
        val fm = txtPaint.fontMetrics
        val baseline = r - (fm.ascent + fm.descent) / 2f
        canvas.drawText(glyph, r, baseline, txtPaint)
        return bmp
    }

    fun runIsolationSelfTest(context: Context): SelfTestResult {
        val multiSupported = isMultiProfileSupported()
        val idA = "st00000a"
        val idB = "st00000b"

        val dbDefault = BrowserDatabase.dbNameForProfile(DEFAULT_PROFILE_ID)
        val dbA = BrowserDatabase.dbNameForProfile(idA)
        val dbB = BrowserDatabase.dbNameForProfile(idB)
        val dbDistinct = dbDefault != dbA && dbA != dbB && dbDefault == "evo_browser.db"

        val sessDefault = TabSessionStore.sessionDirForProfile(context, DEFAULT_PROFILE_ID).absolutePath
        val sessA = TabSessionStore.sessionDirForProfile(context, idA).absolutePath
        val sessB = TabSessionStore.sessionDirForProfile(context, idB).absolutePath
        val sessDistinct = sessDefault != sessA && sessA != sessB

        val vaultDefault = PasswordVault.prefsNameForProfile(DEFAULT_PROFILE_ID)
        val vaultA = PasswordVault.prefsNameForProfile(idA)
        val vaultB = PasswordVault.prefsNameForProfile(idB)
        val vaultDistinct = vaultDefault != vaultA && vaultA != vaultB

        if (!multiSupported) {
            val summary = "FAIL: WebView MULTI_PROFILE unsupported on this device\n" +
                "DB paths isolated: $dbDistinct\n" +
                "Session dirs isolated: $sessDistinct\n" +
                "Password vaults isolated: $vaultDistinct"
            logSafe("selfTest multiSupported=false db=$dbDistinct sess=$sessDistinct vault=$vaultDistinct")
            return SelfTestResult(false, summary)
        }

        var cookieIsolated = false
        var cookieCheckDetail = "not_run"
        val probeUrl = "https://evo-selftest-${System.currentTimeMillis()}.invalid/"
        val probeNameA = "p_st${System.currentTimeMillis() % 100000}a"
        val probeNameB = "p_st${System.currentTimeMillis() % 100000}b"
        try {
            val store = ProfileStore.getInstance()
            val profA = store.getOrCreateProfile(probeNameA)
            val profB = store.getOrCreateProfile(probeNameB)
            val cmA = profA.cookieManager
            val cmB = profB.cookieManager
            cmA.setAcceptCookie(true)
            cmB.setAcceptCookie(true)
            cmA.setCookie(probeUrl, "evo_probe=valA; Path=/")
            cmA.flush()
            val gotA = cmA.getCookie(probeUrl).orEmpty()
            val gotB = cmB.getCookie(probeUrl).orEmpty()
            cookieIsolated = gotA.contains("evo_probe=valA") && !gotB.contains("evo_probe=valA")
            cookieCheckDetail = "A_has=${gotA.contains("evo_probe=valA")}, B_clean=${!gotB.contains("evo_probe=valA")}"
            // Clean probe cookie from A
            cmA.setCookie(probeUrl, "evo_probe=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/")
            cmA.flush()
        } catch (t: Throwable) {
            cookieCheckDetail = "err=${t.javaClass.simpleName}"
        }

        val passed = multiSupported && cookieIsolated && dbDistinct && sessDistinct && vaultDistinct
        logSafe(
            "selfTest passed=$passed multi=$multiSupported cookie=$cookieIsolated " +
                "db=$dbDistinct sess=$sessDistinct vault=$vaultDistinct"
        )
        val summary = buildString {
            append(if (passed) "PASS" else "FAIL")
            append("\nWebView MULTI_PROFILE: supported")
            append("\nCookie jar A vs B isolated: $cookieIsolated ($cookieCheckDetail)")
            append("\nRoom DB files distinct: $dbDistinct ($dbDefault vs $dbA)")
            append("\nTab session dirs distinct: $sessDistinct")
            append("\nPassword vaults distinct: $vaultDistinct")
        }
        return SelfTestResult(passed, summary)
    }
}
