package com.evo.evorez

import android.content.Context
import com.evo.evorez.profiles.ProfileManager
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Properties
import java.util.UUID
import java.util.concurrent.Executors

/**
 * EVO TIME MACHINE — bounded, fully local session snapshot storage.
 *
 * A snapshot is a point-in-time copy of the live TabSessionStore directory
 * (`session.json` + per-tab `tab_*.state` WebView state files). Restore
 * copies a snapshot back over the live session directory; BrowserActivity
 * then applies it through the existing
 * TabSessionStore.loadSession() / applySavedTabSession() path that startup
 * and profile switching already use — no second session mechanism.
 *
 * Bounds (never serialize unlimited WebView state):
 *  - at most [MAX_SNAPSHOTS] snapshots per profile; oldest evicted on save
 *  - each tab's WebView state is already capped at512KB by TabSessionStore
 *  - at most20 tabs are ever persisted (TabSessionStore.MAX_RESTORED_TABS)
 *  - snapshot ids are sanitized before touching the filesystem
 *
 * Incognito tabs are excluded upstream (BrowserActivity
 * .buildCurrentTabSaveSnapshot filters them out), so private sessions are
 * never written to disk by this store.
 *
 * What a snapshot does NOT preserve (by design, WebView cannot): rendered
 * DOM, logged-in server sessions that rotate tokens, JS/app state, form
 * contents, media state. Restore returns the closest safe equivalent —
 * navigation state when WebView provides it, otherwise URL + title.
 *
 * All work here is synchronous; callers must be on a background thread
 * (BrowserActivity uses Dispatchers.IO, mirroring profile switching).
 * The File-level core is internal so JVM unit tests can drive it with
 * plain temporary directories (no Android runtime, no org.json).
 */
object EvoSnapshotStore {

    const val MAX_SNAPSHOTS = 15
    private const val DIR_NAME = "time_machine"
    private const val META_FILE = "meta.properties"
    private const val SESSION_FILE = "session.json"
    private const val MAX_LABEL_CHARS = 120

    data class SnapshotMeta(
        val id: String,
        val label: String,
        val createdAtMs: Long,
        val tabCount: Int,
        val activeUrl: String,
        val activeTitle: String
    )

    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "EvoTimeMachineIO").apply { isDaemon = true }
    }

    fun newSnapshotId(): String {
        return System.currentTimeMillis().toString(36) + "-" +
            UUID.randomUUID().toString().take(8).lowercase(java.util.Locale.US)
    }

    fun rootDirForProfile(context: Context, profileId: String): File {
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val filesDir = context.applicationContext.filesDir
        return if (clean == ProfileManager.DEFAULT_PROFILE_ID) {
            File(filesDir, DIR_NAME)
        } else {
            File(File(File(filesDir, "profiles"), clean), DIR_NAME)
        }
    }

    private fun sessionDirForProfile(context: Context, profileId: String): File {
        return TabSessionStore.sessionDirForProfile(context, profileId)
    }

    private fun safeChildDir(root: File, id: String): File? {
        val clean = id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (clean.isEmpty() || clean == "." || clean == "..") return null
        return File(root, clean)
    }

    // ------------------------------------------------------------------
    // Blocking API — background thread required.
    // ------------------------------------------------------------------

    fun saveSnapshotBlocking(
        context: Context,
        profileId: String,
        label: String,
        tabCount: Int,
        activeUrl: String,
        activeTitle: String
    ): SnapshotMeta? {
        val appCtx = context.applicationContext
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val future = ioExecutor.submit<SnapshotMeta?> {
            saveSnapshotSync(
                sessionDir = sessionDirForProfile(appCtx, clean),
                root = rootDirForProfile(appCtx, clean),
                id = newSnapshotId(),
                label = label,
                tabCount = tabCount,
                activeUrl = activeUrl,
                activeTitle = activeTitle
            )
        }
        return runCatching { future.get() }.getOrNull()
    }

    fun listSnapshotsBlocking(context: Context, profileId: String): List<SnapshotMeta> {
        val appCtx = context.applicationContext
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val future = ioExecutor.submit<List<SnapshotMeta>> {
            listSync(rootDirForProfile(appCtx, clean))
        }
        return runCatching { future.get() }.getOrDefault(emptyList())
    }

    fun renameSnapshotBlocking(context: Context, profileId: String, id: String, label: String): Boolean {
        val appCtx = context.applicationContext
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val future = ioExecutor.submit<Boolean> {
            renameSync(rootDirForProfile(appCtx, clean), id, label)
        }
        return runCatching { future.get() }.getOrDefault(false)
    }

    fun deleteSnapshotBlocking(context: Context, profileId: String, id: String): Boolean {
        val appCtx = context.applicationContext
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val future = ioExecutor.submit<Boolean> {
            deleteSync(rootDirForProfile(appCtx, clean), id)
        }
        return runCatching { future.get() }.getOrDefault(false)
    }

    /**
     * Copies the snapshot's session files over the live TabSessionStore
     * directory (deleting the previous live session files first). After this
     * returns true, callers load via TabSessionStore.loadSession() and apply
     * via BrowserActivity.applySavedTabSession().
     */
    fun prepareRestoreBlocking(context: Context, profileId: String, id: String): Boolean {
        val appCtx = context.applicationContext
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val snapDir = safeChildDir(rootDirForProfile(appCtx, clean), id) ?: return false
        val future = ioExecutor.submit<Boolean> {
            prepareRestoreSync(sessionDirForProfile(appCtx, clean), snapDir)
        }
        return runCatching { future.get() }.getOrDefault(false)
    }

    // ------------------------------------------------------------------
    // File core — unit-testable, no Android or org.json dependencies.
    // ------------------------------------------------------------------

    internal fun saveSnapshotSync(
        sessionDir: File,
        root: File,
        id: String,
        label: String,
        tabCount: Int,
        activeUrl: String,
        activeTitle: String,
        createdAtMs: Long = System.currentTimeMillis()
    ): SnapshotMeta? {
        val sessionJson = File(sessionDir, SESSION_FILE)
        if (!sessionJson.isFile || sessionJson.length() <= 0L) return null
        val snapDir = safeChildDir(root, id) ?: return null
        deleteRecursively(snapDir)
        if (!snapDir.mkdirs()) return null

        var copied = 0
        val files = sessionDir.listFiles() ?: emptyArray()
        for (f in files) {
            if (!f.isFile) continue
            if (isSessionPayload(f.name)) {
                runCatching { f.copyTo(File(snapDir, f.name), overwrite = true) }
                    .onSuccess { copied++ }
            }
        }
        if (copied == 0 || !File(snapDir, SESSION_FILE).isFile) {
            deleteRecursively(snapDir)
            return null
        }

        val meta = SnapshotMeta(
            id = snapDir.name,
            label = label.trim().take(MAX_LABEL_CHARS).ifEmpty { "Session" },
            createdAtMs = createdAtMs,
            tabCount = tabCount.coerceAtLeast(0),
            activeUrl = activeUrl,
            activeTitle = activeTitle
        )
        if (!writeMeta(snapDir, meta)) {
            deleteRecursively(snapDir)
            return null
        }
        evictOld(root, MAX_SNAPSHOTS)
        return meta
    }

    internal fun listSync(root: File): List<SnapshotMeta> {
        if (!root.isDirectory) return emptyList()
        val metas = root.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { readMeta(it) }
            ?: return emptyList()
        return metas.sortedWith(
            compareByDescending<SnapshotMeta> { it.createdAtMs }
                .thenByDescending { it.id }
        )
    }

    internal fun renameSync(root: File, id: String, label: String): Boolean {
        val snapDir = safeChildDir(root, id) ?: return false
        val meta = readMeta(snapDir) ?: return false
        val cleaned = label.trim().take(MAX_LABEL_CHARS).ifEmpty { return false }
        return writeMeta(snapDir, meta.copy(label = cleaned))
    }

    internal fun deleteSync(root: File, id: String): Boolean {
        val snapDir = safeChildDir(root, id) ?: return false
        if (!snapDir.isDirectory) return false
        return deleteRecursively(snapDir)
    }

    internal fun prepareRestoreSync(sessionDir: File, snapDir: File): Boolean {
        val srcSession = File(snapDir, SESSION_FILE)
        if (!srcSession.isFile || srcSession.length() <= 0L) return false
        if (!sessionDir.exists() && !sessionDir.mkdirs()) return false

        // Remove only session payload files; anything else in the directory
        // (owned by other EVO subsystems) is left untouched.
        sessionDir.listFiles()?.forEach { f ->
            if (f.isFile && isSessionPayload(f.name)) {
                runCatching { f.delete() }
            }
        }

        var failed = false
        snapDir.listFiles()?.forEach { f ->
            if (f.isFile && isSessionPayload(f.name)) {
                runCatching { f.copyTo(File(sessionDir, f.name), overwrite = true) }
                    .onFailure { failed = true }
            }
        }
        return !failed && File(sessionDir, SESSION_FILE).isFile
    }

    internal fun evictOld(root: File, max: Int): Int {
        if (max <= 0 || !root.isDirectory) return 0
        val dirs = root.listFiles()?.filter { it.isDirectory } ?: return 0
        val ordered = dirs.mapNotNull { dir -> readMeta(dir)?.let { it to dir } }
            .sortedWith(compareBy<Pair<SnapshotMeta, File>> { it.first.createdAtMs }.thenBy { it.first.id })
        var evicted = 0
        for ((_, dir) in ordered) {
            if (ordered.size - evicted <= max) break
            if (deleteRecursively(dir)) evicted++
        }
        return evicted
    }

    internal fun writeMeta(snapDir: File, meta: SnapshotMeta): Boolean {
        return try {
            val props = Properties()
            props.setProperty("label", meta.label)
            props.setProperty("createdAtMs", meta.createdAtMs.toString())
            props.setProperty("tabCount", meta.tabCount.toString())
            props.setProperty("activeUrl", meta.activeUrl)
            props.setProperty("activeTitle", meta.activeTitle)
            val tmp = File(snapDir, "$META_FILE.tmp")
            FileOutputStream(tmp).use { out ->
                props.store(out, "EVO Time Machine snapshot")
                out.flush()
                runCatching { out.fd.sync() }
            }
            val target = File(snapDir, META_FILE)
            if (target.exists()) runCatching { target.delete() }
            tmp.renameTo(target) || tmp.copyTo(target, overwrite = true).let {
                runCatching { tmp.delete() }
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    internal fun readMeta(snapDir: File): SnapshotMeta? {
        val file = File(snapDir, META_FILE)
        if (!file.isFile) return null
        return try {
            val props = Properties()
            FileInputStream(file).use { props.load(it) }
            val label = props.getProperty("label") ?: return null
            val createdAt = props.getProperty("createdAtMs")?.toLongOrNull() ?: return null
            SnapshotMeta(
                id = snapDir.name,
                label = label,
                createdAtMs = createdAt,
                tabCount = props.getProperty("tabCount")?.toIntOrNull() ?: 0,
                activeUrl = props.getProperty("activeUrl").orEmpty(),
                activeTitle = props.getProperty("activeTitle").orEmpty()
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun isSessionPayload(name: String): Boolean {
        return name == SESSION_FILE ||
            (name.startsWith("tab_") && name.endsWith(".state"))
    }

    private fun deleteRecursively(file: File): Boolean {
        if (!file.exists()) return true
        if (file.isDirectory) {
            file.listFiles()?.forEach { child -> deleteRecursively(child) }
        }
        return runCatching { file.delete() }.getOrDefault(false) || !file.exists()
    }
}
