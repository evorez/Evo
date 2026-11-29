package com.evo.evorez

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Parcel
import android.webkit.WebView
import com.evo.evorez.profiles.ProfileManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executors

object TabSessionStore {

    const val CURRENT_VERSION = 2
    const val MAX_RESTORED_TABS = 20
    private const val MAX_TAB_STATE_BYTES = 512 * 1024
    private const val DIR_NAME = "tabs_session"
    private const val SESSION_FILE = "session.json"

    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "EvoTabSessionIO").apply { isDaemon = true }
    }

    data class SavedTabRecord(
        val id: String,
        val isHome: Boolean,
        val url: String,
        val title: String,
        val parentTabId: String?,
        val hasState: Boolean,
        val groupId: String? = null
    )

    data class SavedGroupRecord(
        val id: String,
        val name: String,
        val color: Int,
        val isCollapsed: Boolean,
        val tabIds: List<String>
    )

    data class SavedTabSession(
        val version: Int,
        val activeIndex: Int,
        val tabs: List<SavedTabRecord>,
        val groups: List<SavedGroupRecord> = emptyList()
    )

    data class TabSaveEntry(
        val id: String,
        val isHome: Boolean,
        val url: String,
        val title: String,
        val parentTabId: String?,
        val marshalledState: ByteArray?,
        val keepExistingStateFile: Boolean,
        val groupId: String? = null
    )

    data class TabSaveSnapshot(
        val activeIndex: Int,
        val entries: List<TabSaveEntry>,
        val groups: List<SavedGroupRecord> = emptyList()
    )

    fun sessionDirForProfile(context: Context, profileId: String): File {
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val filesDir = context.applicationContext.filesDir
        return if (clean == ProfileManager.DEFAULT_PROFILE_ID) {
            File(filesDir, DIR_NAME)
        } else {
            File(File(File(filesDir, "profiles"), clean), DIR_NAME)
        }
    }

    private fun sessionDir(context: Context, profileId: String): File {
        return sessionDirForProfile(context, profileId)
    }

    private fun sessionFile(context: Context, profileId: String): File {
        return File(sessionDir(context, profileId), SESSION_FILE)
    }

    private fun stateFile(context: Context, profileId: String, tabId: String): File {
        val safeId = tabId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(sessionDir(context, profileId), "tab_$safeId.state")
    }

    fun sanitizeRestorableUrl(raw: String?): String {
        val candidate = raw?.trim().orEmpty()
        if (candidate.isEmpty()) return ""
        return try {
            val uri = Uri.parse(candidate)
            val scheme = uri.scheme?.lowercase(Locale.US)
            if ((scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()) {
                candidate
            } else {
                ""
            }
        } catch (_: Throwable) {
            ""
        }
    }

    /**
     * Must be called on the main thread while the WebView is still alive.
     * Enforces [MAX_TAB_STATE_BYTES] to avoid oversized state files.
     */
    fun captureWebViewStateBytes(webView: WebView): ByteArray? {
        return try {
            val bundle = Bundle()
            val list = webView.saveState(bundle) ?: return null
            if (list.size == 0 || bundle.isEmpty) return null
            val parcel = Parcel.obtain()
            try {
                bundle.writeToParcel(parcel, 0)
                val bytes = parcel.marshall()
                if (bytes.size in 1..MAX_TAB_STATE_BYTES) bytes else null
            } finally {
                parcel.recycle()
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun readTabStateBundle(
        context: Context,
        tabId: String,
        profileId: String = ProfileManager.getActiveProfileId(context)
    ): Bundle? {
        val file = stateFile(context, profileId, tabId)
        if (!file.exists() || !file.isFile) return null
        val len = file.length()
        if (len <= 0L || len > MAX_TAB_STATE_BYTES) return null
        val bytes = try {
            file.readBytes()
        } catch (_: Throwable) {
            return null
        }
        if (bytes.isEmpty()) return null
        val parcel = Parcel.obtain()
        return try {
            parcel.unmarshall(bytes, 0, bytes.size)
            parcel.setDataPosition(0)
            val bundle = Bundle()
            bundle.readFromParcel(parcel)
            if (bundle.isEmpty) null else bundle
        } catch (_: Throwable) {
            null
        } finally {
            parcel.recycle()
        }
    }

    fun saveSnapshotAsync(
        context: Context,
        snapshot: TabSaveSnapshot,
        profileId: String = ProfileManager.getActiveProfileId(context)
    ) {
        val appCtx = context.applicationContext
        val clean = ProfileManager.sanitizeProfileId(profileId)
        ioExecutor.execute {
            writeSnapshotSync(appCtx, clean, snapshot)
        }
    }

    fun saveSnapshotBlocking(
        context: Context,
        snapshot: TabSaveSnapshot,
        profileId: String
    ) {
        val appCtx = context.applicationContext
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val future = ioExecutor.submit {
            writeSnapshotSync(appCtx, clean, snapshot)
        }
        runCatching { future.get() }
    }

    fun clearSessionAsync(
        context: Context,
        profileId: String = ProfileManager.getActiveProfileId(context)
    ) {
        val appCtx = context.applicationContext
        val clean = ProfileManager.sanitizeProfileId(profileId)
        ioExecutor.execute {
            deleteAllFilesSync(appCtx, clean)
        }
    }

    fun clearSessionBlocking(context: Context, profileId: String) {
        val appCtx = context.applicationContext
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val future = ioExecutor.submit {
            deleteAllFilesSync(appCtx, clean)
        }
        runCatching { future.get() }
    }

    fun loadSession(
        context: Context,
        profileId: String = ProfileManager.getActiveProfileId(context)
    ): SavedTabSession? {
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val file = sessionFile(context, clean)
        if (!file.exists() || !file.isFile) return null
        return try {
            val raw = file.readText(Charsets.UTF_8)
            if (raw.isBlank()) return null
            val root = JSONObject(raw)
            val version = root.optInt("version", -1)
            if (version != 1 && version != CURRENT_VERSION) return null
            val arr = root.optJSONArray("tabs") ?: return null
            val parsed = mutableListOf<SavedTabRecord>()
            val seenIds = HashSet<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                if (id.isEmpty() || !seenIds.add(id)) continue
                val isHomeRaw = obj.optBoolean("isHome", true)
                val safeUrl = if (isHomeRaw) "" else sanitizeRestorableUrl(obj.optString("url"))
                val isHome = isHomeRaw || safeUrl.isEmpty()
                val title = obj.optString("title").trim()
                val parentId = obj.optString("parentTabId").trim().takeIf { it.isNotEmpty() }
                val groupId = if (version >= 2) {
                    obj.optString("groupId").trim().takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                val hasState = !isHome && obj.optBoolean("hasState", false) &&
                    stateFile(context, clean, id).let { it.exists() && it.length() in 1..MAX_TAB_STATE_BYTES }
                parsed.add(
                    SavedTabRecord(
                        id = id,
                        isHome = isHome,
                        url = safeUrl,
                        title = title,
                        parentTabId = parentId,
                        hasState = hasState,
                        groupId = groupId
                    )
                )
            }
            if (parsed.isEmpty()) return null
            var activeIdx = root.optInt("activeIndex", 0).coerceIn(0, parsed.lastIndex)
            val capped = if (parsed.size > MAX_RESTORED_TABS) {
                val endExclusive = maxOf(MAX_RESTORED_TABS, activeIdx + 1).coerceAtMost(parsed.size)
                val start = (endExclusive - MAX_RESTORED_TABS).coerceAtLeast(0)
                activeIdx = (activeIdx - start).coerceIn(0, MAX_RESTORED_TABS - 1)
                parsed.subList(start, endExclusive)
            } else {
                parsed
            }
            val validIds = capped.map { it.id }.toHashSet()
            val parsedGroups = mutableListOf<SavedGroupRecord>()
            val validGroupIds = HashSet<String>()
            if (version >= 2) {
                val groupsArr = root.optJSONArray("groups")
                if (groupsArr != null) {
                    val assignedTabIds = HashSet<String>()
                    for (i in 0 until groupsArr.length()) {
                        val gObj = groupsArr.optJSONObject(i) ?: continue
                        val gId = gObj.optString("id").trim()
                        if (gId.isEmpty() || !validGroupIds.add(gId)) continue
                        val gName = gObj.optString("name").trim().ifEmpty { "Group" }
                        val gColor = gObj.optInt("color", 0xFF0A84FF.toInt())
                        val gCollapsed = gObj.optBoolean("collapsed", false)
                        val tabArr = gObj.optJSONArray("tabIds")
                        val orderedTabIds = mutableListOf<String>()
                        if (tabArr != null) {
                            for (j in 0 until tabArr.length()) {
                                val tId = tabArr.optString(j).trim()
                                if (tId in validIds && assignedTabIds.add(tId)) {
                                    orderedTabIds.add(tId)
                                }
                            }
                        }
                        if (orderedTabIds.isNotEmpty()) {
                            parsedGroups.add(
                                SavedGroupRecord(
                                    id = gId,
                                    name = gName,
                                    color = gColor,
                                    isCollapsed = gCollapsed,
                                    tabIds = orderedTabIds
                                )
                            )
                        } else {
                            validGroupIds.remove(gId)
                        }
                    }
                }
            }
            val cleaned = capped.map { rec ->
                val cleanParent = if (rec.parentTabId != null && rec.parentTabId !in validIds) null else rec.parentTabId
                val cleanGroup = if (rec.groupId != null && rec.groupId in validGroupIds) rec.groupId else null
                rec.copy(parentTabId = cleanParent, groupId = cleanGroup)
            }
            SavedTabSession(
                version = CURRENT_VERSION,
                activeIndex = activeIdx,
                tabs = cleaned,
                groups = parsedGroups
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeSnapshotSync(context: Context, profileId: String, snapshot: TabSaveSnapshot) {
        if (snapshot.entries.isEmpty()) {
            deleteAllFilesSync(context, profileId)
            return
        }
        val dir = sessionDir(context, profileId)
        if (!dir.exists() && !dir.mkdirs()) return

        val cappedEntries = if (snapshot.entries.size > MAX_RESTORED_TABS) {
            val active = snapshot.activeIndex.coerceIn(0, snapshot.entries.lastIndex)
            val endExclusive = maxOf(MAX_RESTORED_TABS, active + 1).coerceAtMost(snapshot.entries.size)
            val start = (endExclusive - MAX_RESTORED_TABS).coerceAtLeast(0)
            snapshot.entries.subList(start, endExclusive) to (active - start).coerceIn(0, MAX_RESTORED_TABS - 1)
        } else {
            snapshot.entries to snapshot.activeIndex.coerceIn(0, snapshot.entries.lastIndex)
        }

        val entries = cappedEntries.first
        val activeIdx = cappedEntries.second
        val keepStateFileNames = HashSet<String>()
        val jsonTabs = JSONArray()

        for (entry in entries) {
            val sFile = stateFile(context, profileId, entry.id)
            var hasState = false
            if (!entry.isHome) {
                if (entry.marshalledState != null) {
                    if (atomicWriteBytes(sFile, entry.marshalledState)) {
                        hasState = true
                        keepStateFileNames.add(sFile.name)
                    }
                } else if (entry.keepExistingStateFile && sFile.exists() && sFile.length() in 1..MAX_TAB_STATE_BYTES) {
                    hasState = true
                    keepStateFileNames.add(sFile.name)
                } else if (sFile.exists()) {
                    runCatching { sFile.delete() }
                }
            } else if (sFile.exists()) {
                runCatching { sFile.delete() }
            }

            jsonTabs.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("isHome", entry.isHome)
                    put("url", entry.url)
                    put("title", entry.title)
                    if (!entry.parentTabId.isNullOrBlank()) {
                        put("parentTabId", entry.parentTabId)
                    }
                    if (!entry.groupId.isNullOrBlank()) {
                        put("groupId", entry.groupId)
                    }
                    put("hasState", hasState)
                }
            )
        }

        val entryIdSet = entries.mapTo(HashSet()) { it.id }
        val jsonGroups = JSONArray()
        for (group in snapshot.groups) {
            val filteredTabIds = group.tabIds.filter { it in entryIdSet }
            if (filteredTabIds.isEmpty()) continue
            jsonGroups.put(
                JSONObject().apply {
                    put("id", group.id)
                    put("name", group.name)
                    put("color", group.color)
                    put("collapsed", group.isCollapsed)
                    put("tabIds", JSONArray(filteredTabIds))
                }
            )
        }

        dir.listFiles()?.forEach { child ->
            if (child.name.startsWith("tab_") && child.name.endsWith(".state") && child.name !in keepStateFileNames) {
                runCatching { child.delete() }
            }
        }

        val root = JSONObject().apply {
            put("version", CURRENT_VERSION)
            put("activeIndex", activeIdx)
            put("tabs", jsonTabs)
            put("groups", jsonGroups)
        }
        atomicWriteBytes(sessionFile(context, profileId), root.toString().toByteArray(Charsets.UTF_8))
    }

    private fun deleteAllFilesSync(context: Context, profileId: String) {
        val dir = sessionDir(context, profileId)
        if (!dir.exists()) return
        dir.listFiles()?.forEach { child ->
            runCatching { child.delete() }
        }
    }

    private fun atomicWriteBytes(target: File, bytes: ByteArray): Boolean {
        val parent = target.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        val tmp = File(parent, "${target.name}.tmp")
        return try {
            FileOutputStream(tmp).use { fos ->
                fos.write(bytes)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (tmp.renameTo(target)) {
                true
            } else {
                if (target.exists()) runCatching { target.delete() }
                if (tmp.renameTo(target)) {
                    true
                } else {
                    tmp.copyTo(target, overwrite = true)
                    runCatching { tmp.delete() }
                    true
                }
            }
        } catch (_: Throwable) {
            runCatching { tmp.delete() }
            false
        }
    }
}
