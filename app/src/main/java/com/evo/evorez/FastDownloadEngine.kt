package com.evo.evorez

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.MediaStore
import android.util.LruCache
import android.webkit.CookieManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.evo.evorez.data.db.BrowserDatabase
import com.evo.evorez.data.db.DownloadEntity
import com.evo.evorez.downloads.DownloadFilenameResolver
import com.evo.evorez.downloads.DownloadNotificationHelper
import com.evo.evorez.downloads.DownloadPerfLogger
import com.evo.evorez.downloads.DownloadWorker
import com.evo.evorez.net.SecureDnsEngine
import com.evo.evorez.profiles.ProfileManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

object FastDownloadEngine {

    init {
        System.setProperty("http.keepAlive", "true")
        System.setProperty("http.maxConnections", "64")
    }

    enum class Status {
        QUEUED,
        PROBING,
        DOWNLOADING,
        PAUSED,
        COMPLETED,
        FAILED,
        CANCELED
    }

    enum class FileCategory(val label: String) {
        VIDEO("Video"),
        AUDIO("Audio"),
        DOCUMENT("Docs"),
        IMAGE("Images"),
        APK("APK"),
        ARCHIVE("Archive"),
        OTHER("Other")
    }

    data class DownloadItem(
        val id: String,
        val url: String,
        val fileName: String,
        val mimeType: String,
        val userAgent: String,
        val referer: String = "",
        val isIncognito: Boolean = false,
        val profileId: String = ProfileManager.DEFAULT_PROFILE_ID,
        val cookieSnapshot: String = "",
        val etag: String = "",
        val lastModified: String = "",
        val sha256: String = "",
        val category: FileCategory = FileCategory.OTHER,
        val totalBytes: Long = -1L,
        val downloadedBytes: Long = 0L,
        val speedBytesPerSec: Long = 0L,
        val threadsUsed: Int = 1,
        val retryCount: Int = 0,
        val status: Status = Status.QUEUED,
        val contentUri: String = "",
        val errorMessage: String = "",
        val createdAt: Long = System.currentTimeMillis()
    ) {
        /**
         * Estimated seconds remaining, derived from the measured download
         * speed. Null when the speed or total size is unknown — never
         * fabricated.
         */
        val etaSeconds: Long?
            get() = when {
                status != Status.DOWNLOADING -> null
                speedBytesPerSec <= 0L -> null
                totalBytes <= 0L -> null
                downloadedBytes >= totalBytes -> null
                else -> (
                    (totalBytes - downloadedBytes + speedBytesPerSec - 1) / speedBytesPerSec
                    ).coerceAtLeast(1L)
            }
    }

    private data class SegmentState(
        val start: Long,
        @Volatile var current: Long,
        val end: Long
    )

    private class ActiveControl {
        val paused = AtomicBoolean(false)
        val canceled = AtomicBoolean(false)
        @Volatile var future: Future<*>? = null
    }

    private data class HostThrottleState(
        val cappedConnections: Int,
        val updatedAtMs: Long,
        val cleanSuccessStreak: Int = 0
    )

    private class PermanentDownloadException(message: String) : RuntimeException(message)
    private class RangeUnsupportedException(message: String) : RuntimeException(message)
    private class OfflinePauseException(message: String) : RuntimeException(message)

    private const val MAX_POOL_CONCURRENT_FILES = 6
    private const val MAX_FAST_CONNECTIONS = 30
    private const val MIN_SIZE_FOR_SEGMENTATION = 512L * 1024L
    private const val MIN_SEGMENT_BYTES = 256L * 1024L
    private const val BUFFER_SIZE = 256 * 1024
    private const val HOST_CACHE_TTL_MS = 30L * 60L * 1000L
    private const val ORPHAN_PART_TTL_MS = 7L * 24L * 60L * 60L * 1000L

    private val dbScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val schedulerLock = Any()
    private val fileExecutor = Executors.newFixedThreadPool(MAX_POOL_CONCURRENT_FILES)
    private val segmentExecutor = ThreadPoolExecutor(
        8,
        96,
        30L,
        TimeUnit.SECONDS,
        LinkedBlockingQueue()
    ).apply { allowCoreThreadTimeOut(true) }

    private val itemsMap = ConcurrentHashMap<String, DownloadItem>()
    private val controlsMap = ConcurrentHashMap<String, ActiveControl>()
    private val waitingForNetworkIds = ConcurrentHashMap.newKeySet<String>()
    private val listeners = ConcurrentHashMap.newKeySet<() -> Unit>()
    private val hostThrottleCache = LruCache<String, HostThrottleState>(64)

    @Volatile private var loadedFromPrefs = false
    @Volatile private var networkCallbackRegistered = false
    private val startupCleanupScheduled = AtomicBoolean(false)

    fun detectCategory(fileName: String, mimeType: String): FileCategory {
        val lowerName = fileName.lowercase(Locale.US)
        val lowerMime = mimeType.lowercase(Locale.US)
        return when {
            lowerMime.startsWith("video/") || lowerName.endsWith(".mp4") || lowerName.endsWith(".mkv") ||
                lowerName.endsWith(".webm") || lowerName.endsWith(".mov") || lowerName.endsWith(".avi") -> FileCategory.VIDEO
            lowerMime.startsWith("audio/") || lowerName.endsWith(".mp3") || lowerName.endsWith(".m4a") ||
                lowerName.endsWith(".flac") || lowerName.endsWith(".wav") || lowerName.endsWith(".ogg") -> FileCategory.AUDIO
            lowerMime.startsWith("image/") || lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
                lowerName.endsWith(".png") || lowerName.endsWith(".webp") || lowerName.endsWith(".gif") -> FileCategory.IMAGE
            lowerName.endsWith(".apk") || lowerMime.contains("android.package-archive") -> FileCategory.APK
            lowerName.endsWith(".zip") || lowerName.endsWith(".rar") || lowerName.endsWith(".7z") ||
                lowerName.endsWith(".tar") || lowerName.endsWith(".gz") -> FileCategory.ARCHIVE
            lowerMime.startsWith("text/") || lowerMime.contains("pdf") || lowerMime.contains("document") ||
                lowerName.endsWith(".pdf") || lowerName.endsWith(".doc") || lowerName.endsWith(".docx") ||
                lowerName.endsWith(".txt") || lowerName.endsWith(".epub") || lowerName.endsWith(".xlsx") -> FileCategory.DOCUMENT
            else -> FileCategory.OTHER
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        listeners.forEach { it.invoke() }
    }

    fun getItems(
        context: Context,
        profileId: String = ProfileManager.getActiveProfileId(context)
    ): List<DownloadItem> {
        ensureLoaded(context)
        val clean = ProfileManager.sanitizeProfileId(profileId)
        return itemsMap.values
            .filter { it.profileId == clean }
            .sortedByDescending { it.createdAt }
    }

    fun getAllItems(context: Context): List<DownloadItem> {
        ensureLoaded(context)
        return itemsMap.values.sortedByDescending { it.createdAt }
    }

    fun isWaitingForNetwork(id: String): Boolean = waitingForNetworkIds.contains(id)

    fun getDebugActiveCounts(): Pair<Int, Int> {
        var files = 0
        var conns = 0
        for (item in itemsMap.values) {
            if (item.status == Status.PROBING || item.status == Status.DOWNLOADING) {
                files++
                conns += item.threadsUsed.coerceAtLeast(1)
            }
        }
        return files to conns
    }

    fun notifySettingsChanged(context: Context) {
        scheduleNext(context.applicationContext)
    }

    fun scheduleStartupCacheCleanup(context: Context) {
        if (!startupCleanupScheduled.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        dbScope.launch {
            try {
                ensureLoaded(appContext)
                val loadedIds = itemsMap.keys.toHashSet()
                val cutoffMs = System.currentTimeMillis() - ORPHAN_PART_TTL_MS
                listOf(
                    File(appContext.cacheDir, "fast_downloads"),
                    File(appContext.cacheDir, "blob_dl")
                ).forEach { dir ->
                    if (!dir.exists() || !dir.isDirectory) return@forEach
                    dir.listFiles()?.forEach { file ->
                        if (!file.isFile) return@forEach
                        val name = file.name
                        val id = when {
                            name.endsWith(".meta.tmp") -> name.removeSuffix(".meta.tmp")
                            name.endsWith(".part") -> name.removeSuffix(".part")
                            name.endsWith(".meta") -> name.removeSuffix(".meta")
                            else -> file.nameWithoutExtension
                        }
                        if (id !in loadedIds && file.lastModified() in 1L until cutoffMs) {
                            file.delete()
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun clearIncognitoDownloads(context: Context) {
        ensureLoaded(context)
        val incognitoItems = itemsMap.values.filter { it.isIncognito }.toList()
        if (incognitoItems.isEmpty()) return
        incognitoItems.forEach { item ->
            controlsMap[item.id]?.canceled?.set(true)
            controlsMap[item.id]?.future?.cancel(true)
            waitingForNetworkIds.remove(item.id)
            tempFileFor(context, item.id).delete()
            metaFileFor(context, item.id).delete()
            stagedApkFileFor(context, item.id).delete()
            itemsMap.remove(item.id)
            DownloadNotificationHelper.cancelNotification(context, item.id)
        }
        notifyListeners()
        scheduleNext(context.applicationContext)
    }

    fun clearHistoryOnly(
        context: Context,
        profileId: String = ProfileManager.getActiveProfileId(context)
    ) {
        ensureLoaded(context)
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val keysToRemove = itemsMap.values
            .filter {
                it.profileId == clean &&
                    (it.status == Status.COMPLETED || it.status == Status.FAILED || it.status == Status.CANCELED)
            }
            .map { it.id }
        keysToRemove.forEach { id ->
            itemsMap.remove(id)
            stagedApkFileFor(context, id).delete()
            deleteRecordFromRoom(context, id, clean)
        }
        persist(context)
        notifyListeners()
    }

    fun removeFromHistoryOnly(context: Context, id: String) {
        ensureLoaded(context)
        val removed = itemsMap.remove(id)
        stagedApkFileFor(context, id).delete()
        deleteRecordFromRoom(context, id, removed?.profileId ?: ProfileManager.getActiveProfileId(context))
        persist(context)
        notifyListeners()
    }

    fun deleteDownloadedFileAndRecord(context: Context, id: String): Boolean {
        ensureLoaded(context)
        val item = itemsMap[id] ?: return false
        val deleted = deletePhysicalFile(context, item.contentUri)
        tempFileFor(context, id).delete()
        metaFileFor(context, id).delete()
        stagedApkFileFor(context, id).delete()
        itemsMap.remove(id)
        deleteRecordFromRoom(context, id, item.profileId)
        persist(context)
        notifyListeners()
        return deleted
    }

    fun deleteSelectedFiles(context: Context, ids: Collection<String>): Int {
        var count = 0
        ids.forEach { id ->
            if (deleteDownloadedFileAndRecord(context, id)) count++
        }
        return count
    }

    fun removeCancelledOrPartialTask(context: Context, id: String) {
        controlsMap[id]?.canceled?.set(true)
        controlsMap[id]?.future?.cancel(true)
        waitingForNetworkIds.remove(id)
        tempFileFor(context, id).delete()
        metaFileFor(context, id).delete()
        val removed = itemsMap.remove(id)
        deleteRecordFromRoom(context, id, removed?.profileId ?: ProfileManager.getActiveProfileId(context))
        DownloadNotificationHelper.cancelNotification(context, id)
        persist(context)
        notifyListeners()
        scheduleNext(context.applicationContext)
    }

    private fun deletePhysicalFile(context: Context, contentUriStr: String): Boolean {
        if (contentUriStr.isBlank()) return false
        return try {
            val uri = Uri.parse(contentUriStr)
            when (uri.scheme?.lowercase(Locale.US)) {
                "content" -> context.contentResolver.delete(uri, null, null) > 0
                "file" -> uri.path?.let { File(it).delete() } == true
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun enqueue(
        context: Context,
        url: String,
        fileName: String,
        mimeType: String,
        userAgent: String,
        referer: String = "",
        isIncognito: Boolean = false,
        profileId: String = ProfileManager.getActiveProfileId(context),
        cookieSnapshot: String = ""
    ): DownloadItem {
        ensureLoaded(context)
        val cleanProfileId = ProfileManager.sanitizeProfileId(profileId)
        val appContext = context.applicationContext
        val safeName = DownloadFilenameResolver.sanitizeFileName(fileName)
        val id = "dl_${System.currentTimeMillis()}_${(1000..9999).random()}"
        val category = detectCategory(safeName, mimeType)
        val item = DownloadItem(
            id = id,
            url = url,
            fileName = safeName,
            mimeType = mimeType,
            userAgent = userAgent,
            referer = referer,
            isIncognito = isIncognito,
            profileId = cleanProfileId,
            cookieSnapshot = cookieSnapshot,
            category = category,
            status = Status.QUEUED
        )
        itemsMap[id] = item
        persist(appContext)
        syncToRoom(appContext, item)
        notifyListeners()
        DownloadNotificationHelper.updateProgress(appContext, item)
        DownloadWorker.track(appContext, id)
        scheduleNext(appContext)
        return item
    }

    fun pause(context: Context, id: String) {
        val appContext = context.applicationContext
        waitingForNetworkIds.remove(id)
        controlsMap[id]?.paused?.set(true)
        val cur = itemsMap[id] ?: return
        if (cur.status == Status.DOWNLOADING || cur.status == Status.PROBING || cur.status == Status.QUEUED) {
            val updated = cur.copy(status = Status.PAUSED, speedBytesPerSec = 0L, errorMessage = "")
            itemsMap[id] = updated
            persist(appContext)
            syncToRoom(appContext, updated)
            DownloadNotificationHelper.updateProgress(appContext, updated)
            notifyListeners()
            scheduleNext(appContext)
        }
    }

    fun resume(context: Context, id: String) {
        val appContext = context.applicationContext
        waitingForNetworkIds.remove(id)
        val cur = itemsMap[id] ?: return
        if (cur.status == Status.PAUSED || cur.status == Status.FAILED) {
            val updated = cur.copy(status = Status.QUEUED, errorMessage = "", retryCount = 0)
            itemsMap[id] = updated
            persist(appContext)
            syncToRoom(appContext, updated)
            notifyListeners()
            DownloadNotificationHelper.updateProgress(appContext, updated)
            DownloadWorker.track(appContext, id)
            scheduleNext(appContext)
        }
    }

    fun cancel(context: Context, id: String) {
        val appContext = context.applicationContext
        waitingForNetworkIds.remove(id)
        controlsMap[id]?.canceled?.set(true)
        controlsMap[id]?.future?.cancel(true)
        val cur = itemsMap[id] ?: return
        val updated = cur.copy(status = Status.CANCELED, speedBytesPerSec = 0L, errorMessage = "")
        itemsMap[id] = updated
        tempFileFor(appContext, id).delete()
        metaFileFor(appContext, id).delete()
        persist(appContext)
        syncToRoom(appContext, updated)
        DownloadNotificationHelper.cancelNotification(appContext, id)
        notifyListeners()
        scheduleNext(appContext)
    }

    private fun scheduleNext(context: Context) {
        val appContext = context.applicationContext
        val toStart = mutableListOf<String>()
        synchronized(schedulerLock) {
            val prefs = PrefsManager(appContext)
            val maxSlots = prefs.downloadMaxConcurrent
            val powerSave = isPowerSaveMode(appContext)
            val effectiveMax = if (powerSave && prefs.downloadBatterySaverCap) {
                ((maxSlots + 1) / 2).coerceIn(1, maxSlots)
            } else {
                maxSlots
            }

            val activeCount = itemsMap.values.count {
                it.status == Status.PROBING || it.status == Status.DOWNLOADING
            }
            var freeSlots = (effectiveMax - activeCount).coerceAtLeast(0)
            if (freeSlots == 0) return

            val queued = itemsMap.values
                .filter { it.status == Status.QUEUED }
                .sortedBy { it.createdAt }

            for (candidate in queued) {
                if (freeSlots <= 0) break
                val probing = candidate.copy(status = Status.PROBING, errorMessage = "")
                itemsMap[candidate.id] = probing
                toStart.add(candidate.id)
                freeSlots--
            }
        }
        if (toStart.isNotEmpty()) {
            notifyListeners()
            toStart.forEach { id ->
                startWorker(appContext, id)
            }
        }
    }

    private fun tempFileFor(context: Context, id: String): File {
        val dir = File(context.cacheDir, "fast_downloads")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$id.part")
    }

    private fun metaFileFor(context: Context, id: String): File {
        val dir = File(context.cacheDir, "fast_downloads")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$id.meta")
    }

    private fun saveSegmentsMeta(
        metaFile: File,
        totalBytes: Long,
        etag: String,
        lastModified: String,
        finalUrl: String,
        segments: List<SegmentState>
    ) {
        try {
            val arr = JSONArray()
            segments.forEach { s ->
                arr.put(JSONObject().apply {
                    put("start", s.start)
                    put("cur", s.current)
                    put("end", s.end)
                })
            }
            val root = JSONObject().apply {
                put("total", totalBytes)
                put("etag", etag)
                put("lastModified", lastModified)
                put("finalUrl", finalUrl)
                put("segments", arr)
            }
            val tmp = File(metaFile.parentFile, "${metaFile.name}.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(metaFile)) {
                metaFile.writeText(root.toString())
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun loadSegmentsMeta(
        metaFile: File,
        expectedTotal: Long,
        etag: String,
        lastModified: String
    ): List<SegmentState>? {
        if (!metaFile.exists()) return null
        return try {
            val root = JSONObject(metaFile.readText())
            if (root.optLong("total", -1L) != expectedTotal) return null
            val savedEtag = root.optString("etag", "")
            val savedLastMod = root.optString("lastModified", "")
            if (savedEtag.isNotBlank() && etag.isNotBlank() && savedEtag != etag) return null
            if (savedLastMod.isNotBlank() && lastModified.isNotBlank() && savedLastMod != lastModified) return null
            val arr = root.optJSONArray("segments") ?: return null
            val out = mutableListOf<SegmentState>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                out.add(
                    SegmentState(
                        start = obj.getLong("start"),
                        current = obj.getLong("cur"),
                        end = obj.getLong("end")
                    )
                )
            }
            out.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun startWorker(context: Context, id: String) {
        val control = ActiveControl()
        controlsMap[id] = control
        control.future = fileExecutor.submit {
            try {
                runDownload(context, id, control)
            } finally {
                controlsMap.remove(id)
                scheduleNext(context)
            }
        }
    }

    private data class ProbeResult(
        val finalUrl: String,
        val totalBytes: Long,
        val supportsRanges: Boolean,
        val etag: String,
        val lastModified: String,
        val contentDisposition: String,
        val contentType: String,
        val magicBytes: ByteArray?
    )

    private fun openConnection(
        context: Context,
        url: String,
        userAgent: String,
        referer: String = "",
        cookieSnapshot: String = "",
        rangeHeader: String? = null,
        ifRange: String? = null,
        profileId: String = ProfileManager.DEFAULT_PROFILE_ID
    ): HttpURLConnection {
        var currentUrl = url
        var redirects = 0
        val prefs = PrefsManager(context)
        while (redirects < 6) {
            if (prefs.httpsOnlyMode && currentUrl.startsWith("http://", ignoreCase = true)) {
                currentUrl = currentUrl.replaceFirst("http://", "https://", ignoreCase = true)
            }
            val conn = SecureDnsEngine.openConnection(currentUrl, context).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 25_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", userAgent.ifBlank { "Mozilla/5.0" })
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Connection", "keep-alive")
                if (referer.isNotBlank()) {
                    setRequestProperty("Referer", referer)
                }
                val cookies = cookieSnapshot.ifBlank {
                    try {
                        ProfileManager.getCookieManager(profileId).getCookie(currentUrl).orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                }
                if (cookies.isNotBlank()) {
                    setRequestProperty("Cookie", cookies)
                }
                if (rangeHeader != null) {
                    setRequestProperty("Range", rangeHeader)
                }
                if (!ifRange.isNullOrBlank()) {
                    setRequestProperty("If-Range", ifRange)
                }
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) break
                currentUrl = URL(URL(currentUrl), loc).toString()
                redirects++
            } else {
                return conn
            }
        }
        return SecureDnsEngine.openConnection(currentUrl, context)
    }

    private fun probeUrl(
        context: Context,
        url: String,
        userAgent: String,
        referer: String,
        cookieSnapshot: String,
        profileId: String = ProfileManager.DEFAULT_PROFILE_ID
    ): ProbeResult {
        var conn: HttpURLConnection? = null
        try {
            conn = openConnection(
                context = context,
                url = url,
                userAgent = userAgent,
                referer = referer,
                cookieSnapshot = cookieSnapshot,
                rangeHeader = "bytes=0-63",
                profileId = profileId
            )
            val finalUrl = conn.url.toString()
            val code = conn.responseCode
            if (isPermanentHttpError(code) || code == 403) {
                throw PermanentDownloadException(httpErrorMessage(code))
            }
            if (code >= 400) {
                throw RuntimeException(httpErrorMessage(code))
            }

            val acceptRanges = conn.getHeaderField("Accept-Ranges").orEmpty()
            val contentRange = conn.getHeaderField("Content-Range").orEmpty()
            val etag = conn.getHeaderField("ETag").orEmpty().trim()
            val lastMod = conn.getHeaderField("Last-Modified").orEmpty().trim()
            val disp = conn.getHeaderField("Content-Disposition").orEmpty()
            val ctype = conn.getHeaderField("Content-Type").orEmpty()

            var totalBytes = -1L
            val supportsRanges = code == 206 && contentRange.startsWith("bytes ", ignoreCase = true)

            if (contentRange.contains("/")) {
                val totalPart = contentRange.substringAfter("/").trim()
                totalBytes = totalPart.toLongOrNull() ?: -1L
            }
            if (totalBytes <= 0L) {
                val cl = conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
                if (code == 200 && cl > 0L) {
                    totalBytes = cl
                }
            }

            val magic = try {
                val buf = ByteArray(64)
                val read = conn.inputStream.use { it.read(buf) }
                if (read > 0) buf.copyOf(read) else null
            } catch (_: Exception) {
                null
            }

            return ProbeResult(
                finalUrl = finalUrl,
                totalBytes = totalBytes,
                supportsRanges = supportsRanges || acceptRanges.equals("bytes", ignoreCase = true),
                etag = etag,
                lastModified = lastMod,
                contentDisposition = disp,
                contentType = ctype,
                magicBytes = magic
            )
        } finally {
            conn?.disconnect()
        }
    }

    private fun isPermanentHttpError(code: Int): Boolean {
        return code in setOf(400, 401, 404, 405, 410, 414, 451)
    }

    private fun httpErrorMessage(code: Int): String = when (code) {
        401 -> "Authentication required (401)"
        403 -> "Access denied by server (403)"
        404 -> "File not found (404)"
        410 -> "File no longer available (410)"
        429 -> "Server rate limited (429)"
        in 500..599 -> "Server error ($code)"
        else -> "HTTP $code"
    }

    private fun isPowerSaveMode(context: Context): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        } catch (_: Exception) {
            false
        }
    }

    private fun isNetworkValidated(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            true
        }
    }

    private fun registerNetworkResumeCallback(context: Context) {
        if (networkCallbackRegistered) return
        val appContext = context.applicationContext
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        try {
            networkCallbackRegistered = true
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(req, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    resumeWaitingNetworkDownloads(appContext)
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                        resumeWaitingNetworkDownloads(appContext)
                    }
                }
            })
        } catch (_: Exception) {
            networkCallbackRegistered = false
        }
    }

    private fun resumeWaitingNetworkDownloads(context: Context) {
        if (!isNetworkValidated(context)) return
        val waiting = waitingForNetworkIds.toList()
        if (waiting.isEmpty()) return
        waiting.forEach { id ->
            val item = itemsMap[id]
            if (item != null && item.status == Status.PAUSED) {
                resume(context, id)
            } else {
                waitingForNetworkIds.remove(id)
            }
        }
    }

    private fun resolveHostCap(host: String, requested: Int): Int {
        if (host.isBlank()) return requested
        val state = hostThrottleCache.get(host) ?: return requested
        if (System.currentTimeMillis() - state.updatedAtMs > HOST_CACHE_TTL_MS) {
            hostThrottleCache.remove(host)
            return requested
        }
        return state.cappedConnections.coerceIn(1, requested)
    }

    private fun recordHostThrottle(host: String, newCap: Int) {
        if (host.isBlank()) return
        hostThrottleCache.put(
            host,
            HostThrottleState(
                cappedConnections = newCap.coerceIn(1, MAX_FAST_CONNECTIONS),
                updatedAtMs = System.currentTimeMillis(),
                cleanSuccessStreak = 0
            )
        )
    }

    private fun recordHostCleanSegment(host: String, maxConfigured: Int) {
        if (host.isBlank()) return
        val prev = hostThrottleCache.get(host) ?: return
        val streak = prev.cleanSuccessStreak + 1
        if (streak >= 3 && prev.cappedConnections < maxConfigured) {
            hostThrottleCache.put(
                host,
                HostThrottleState(
                    cappedConnections = (prev.cappedConnections + 1).coerceAtMost(maxConfigured),
                    updatedAtMs = System.currentTimeMillis(),
                    cleanSuccessStreak = 0
                )
            )
        } else {
            hostThrottleCache.put(host, prev.copy(cleanSuccessStreak = streak))
        }
    }

    private fun runDownload(context: Context, id: String, control: ActiveControl) {
        val prefs = PrefsManager(context)
        val tempFile = tempFileFor(context, id)
        val metaFile = metaFileFor(context, id)
        while (!control.canceled.get() && !control.paused.get()) {
            val initial = itemsMap[id] ?: return
            val downloadStartMs = System.currentTimeMillis()
            var probeDurationMs = 0L
            var requestedConnections = 1
            var effectiveConnections = 1
            val adaptiveReductions = AtomicInteger(0)

            try {
                if (!isNetworkValidated(context)) {
                    throw OfflinePauseException("Waiting for network…")
                }

                val tProbeStart = System.currentTimeMillis()
                val probe = probeUrl(
                    context = context,
                    url = initial.url,
                    userAgent = initial.userAgent,
                    referer = initial.referer,
                    cookieSnapshot = initial.cookieSnapshot,
                    profileId = initial.profileId
                )
                probeDurationMs = System.currentTimeMillis() - tProbeStart

            val refinedName = DownloadFilenameResolver.refineFileName(
                currentName = initial.fileName,
                finalUrl = probe.finalUrl,
                contentDisposition = probe.contentDisposition,
                contentType = probe.contentType,
                magicBytes = probe.magicBytes
            )
            val refinedMime = DownloadFilenameResolver.normalizeMimeType(
                probe.finalUrl,
                probe.contentType.ifBlank { initial.mimeType }
            )
            val workingItem = initial.copy(
                fileName = refinedName,
                mimeType = refinedMime,
                category = detectCategory(refinedName, refinedMime),
                etag = probe.etag,
                lastModified = probe.lastModified
            )

            val total = probe.totalBytes
            if (total > 0L) {
                val freeBytes = try {
                    tempFile.parentFile?.let { parent ->
                        StatFs(parent.absolutePath).availableBytes
                    } ?: Long.MAX_VALUE
                } catch (_: Exception) {
                    Long.MAX_VALUE
                }
                val alreadyOnPart = if (tempFile.exists()) tempFile.length() else 0L
                val needed = (total - alreadyOnPart).coerceAtLeast(0L) + (4L * 1024L * 1024L)
                if (freeBytes < needed) {
                    throw PermanentDownloadException("Not enough storage space")
                }
            }

            val host = try {
                Uri.parse(probe.finalUrl).host?.lowercase(Locale.US).orEmpty()
            } catch (_: Exception) {
                ""
            }

            val configuredFastMax = if (prefs.downloadMode == PrefsManager.DownloadMode.FAST) {
                var cap = prefs.downloadFastMaxConnections.coerceIn(1, MAX_FAST_CONNECTIONS)
                if (prefs.downloadBatterySaverCap && isPowerSaveMode(context)) {
                    cap = cap.coerceAtMost(4)
                }
                if (prefs.downloadAdaptiveFallback) {
                    cap = resolveHostCap(host, cap)
                }
                cap
            } else {
                1
            }

            requestedConnections = configuredFastMax
            val canSegment = configuredFastMax > 1 &&
                probe.supportsRanges &&
                total >= MIN_SIZE_FOR_SEGMENTATION

            val maxBySize = if (total > 0L) {
                (total / MIN_SEGMENT_BYTES).toInt().coerceAtLeast(1)
            } else {
                1
            }
            val initialThreadCount = if (canSegment) {
                configuredFastMax.coerceAtMost(maxBySize).coerceAtLeast(1)
            } else {
                1
            }
            effectiveConnections = initialThreadCount

            val segments: List<SegmentState>? = if (initialThreadCount > 1) {
                val existing = if (tempFile.exists() && tempFile.length() == total) {
                    loadSegmentsMeta(metaFile, total, probe.etag, probe.lastModified)
                } else {
                    null
                }
                existing ?: run {
                    RandomAccessFile(tempFile, "rw").use { it.setLength(total) }
                    val partCount = (initialThreadCount * 2).coerceAtMost(maxBySize.coerceAtLeast(initialThreadCount))
                    val chunkSize = total / partCount
                    (0 until partCount).map { partIdx ->
                        val start = partIdx * chunkSize
                        val end = if (partIdx == partCount - 1) total - 1 else (start + chunkSize - 1)
                        SegmentState(start = start, current = start, end = end)
                    }
                }
            } else {
                null
            }

            val alreadyDone = segments?.sumOf { (it.current - it.start).coerceAtLeast(0L) } ?: 0L
            itemsMap[id] = workingItem.copy(
                totalBytes = total,
                downloadedBytes = alreadyDone,
                threadsUsed = initialThreadCount,
                status = Status.DOWNLOADING,
                errorMessage = ""
            )
            notifyListeners()

            val downloadedCounter = AtomicLong(alreadyDone)
            val activeWorkerCap = AtomicInteger(initialThreadCount)
            val progressStop = AtomicBoolean(false)

            val monitorThread = Thread {
                var lastBytes = alreadyDone
                var lastTime = System.currentTimeMillis()
                var lastNotifTime = 0L
                var lastMetaSave = 0L
                while (!progressStop.get()) {
                    try {
                        Thread.sleep(260L)
                    } catch (_: InterruptedException) {
                        break
                    }
                    val now = System.currentTimeMillis()
                    val curBytes = downloadedCounter.get()
                    val dt = (now - lastTime).coerceAtLeast(1L)
                    val speed = ((curBytes - lastBytes).coerceAtLeast(0L) * 1000L) / dt
                    lastBytes = curBytes
                    lastTime = now

                    if (segments != null && now - lastMetaSave >= 1000L) {
                        lastMetaSave = now
                        saveSegmentsMeta(metaFile, total, probe.etag, probe.lastModified, probe.finalUrl, segments)
                    }

                    val cur = itemsMap[id]
                    if (cur != null && cur.status == Status.DOWNLOADING) {
                        val updated = cur.copy(
                            downloadedBytes = curBytes,
                            speedBytesPerSec = speed,
                            threadsUsed = activeWorkerCap.get()
                        )
                        itemsMap[id] = updated
                        notifyListeners()
                        if (now - lastNotifTime >= 700L) {
                            lastNotifTime = now
                            DownloadNotificationHelper.updateProgress(context, updated)
                        }
                    }
                }
            }
            monitorThread.start()

            var fallbackToSingle = false
            try {
                if (segments != null) {
                    val queue = ConcurrentLinkedQueue<SegmentState>()
                    segments.filter { it.current <= it.end }.forEach { queue.add(it) }
                    val rangeUnsupported = AtomicBoolean(false)
                    val fatalError = AtomicBoolean(false)
                    val firstFailure = AtomicReference<Throwable?>(null)
                    val workersRunning = AtomicInteger(0)
                    val oomStepDowns = AtomicInteger(0)
                    val workerFutures = mutableListOf<Future<*>>()
                    val adaptiveEnabled = prefs.downloadAdaptiveFallback

                    fun stepDownConcurrency(reasonCode: Int, forceOnOom: Boolean = false) {
                        if (!adaptiveEnabled && !forceOnOom) return
                        while (true) {
                            val curCap = activeWorkerCap.get()
                            if (curCap <= 1) break
                            val nextCap = (curCap / 2).coerceAtLeast(1)
                            if (activeWorkerCap.compareAndSet(curCap, nextCap)) {
                                adaptiveReductions.incrementAndGet()
                                recordHostThrottle(host, nextCap)
                                itemsMap[id]?.let { curItem ->
                                    itemsMap[id] = curItem.copy(
                                        threadsUsed = nextCap,
                                        errorMessage = if (reasonCode == 429) "Adapting speed (429)…" else ""
                                    )
                                }
                                break
                            }
                        }
                    }

                    val workerCount = initialThreadCount
                    for (slotIdx in 0 until workerCount) {
                        workerFutures.add(segmentExecutor.submit {
                            workersRunning.incrementAndGet()
                            try {
                                while (!control.canceled.get() &&
                                    !control.paused.get() &&
                                    !rangeUnsupported.get() &&
                                    !fatalError.get()
                                ) {
                                    if (slotIdx >= activeWorkerCap.get() && workersRunning.get() > activeWorkerCap.get()) {
                                        break
                                    }
                                    val seg = queue.poll() ?: break
                                    if (seg.current > seg.end) continue
                                    try {
                                        downloadRangeSegmentResumable(
                                            context = context,
                                            url = probe.finalUrl,
                                            userAgent = workingItem.userAgent,
                                            referer = workingItem.referer,
                                            cookieSnapshot = workingItem.cookieSnapshot,
                                            ifRange = probe.etag.ifBlank { probe.lastModified },
                                            destFile = tempFile,
                                            seg = seg,
                                            counter = downloadedCounter,
                                            control = control,
                                            profileId = workingItem.profileId,
                                            onThrottle = { code ->
                                                val alreadySingle = activeWorkerCap.get() <= 1
                                                stepDownConcurrency(code)
                                                alreadySingle
                                            }
                                        )
                                        recordHostCleanSegment(host, prefs.downloadFastMaxConnections)
                                    } catch (rue: RangeUnsupportedException) {
                                        rangeUnsupported.set(true)
                                        firstFailure.compareAndSet(null, rue)
                                        break
                                    } catch (pde: PermanentDownloadException) {
                                        fatalError.set(true)
                                        firstFailure.compareAndSet(null, pde)
                                        break
                                    } catch (oom: OutOfMemoryError) {
                                        val prevCap = activeWorkerCap.get()
                                        stepDownConcurrency(0, forceOnOom = true)
                                        val retryCount = oomStepDowns.incrementAndGet()
                                        if ((prevCap > 1 || retryCount <= 2) && !control.canceled.get() && !control.paused.get()) {
                                            if (seg.current <= seg.end) {
                                                queue.add(seg)
                                            }
                                            runCatching { System.gc() }
                                            runCatching { Thread.sleep(200L) }
                                            continue
                                        }
                                        fatalError.set(true)
                                        firstFailure.compareAndSet(
                                            null,
                                            PermanentDownloadException("Out of memory during download")
                                        )
                                        break
                                    } catch (e: Exception) {
                                        if (seg.current <= seg.end) {
                                            queue.add(seg)
                                        }
                                        if (!isNetworkValidated(context)) {
                                            fatalError.set(true)
                                            firstFailure.compareAndSet(null, OfflinePauseException("Waiting for network…"))
                                            break
                                        }
                                        stepDownConcurrency(0)
                                        if (activeWorkerCap.get() == 1 && firstFailure.get() == null) {
                                            fatalError.set(true)
                                            firstFailure.compareAndSet(null, e)
                                            break
                                        }
                                    }
                                }
                            } finally {
                                workersRunning.decrementAndGet()
                            }
                        })
                    }

                    workerFutures.forEach { f ->
                        try {
                            f.get()
                        } catch (_: Exception) {
                        }
                    }
                    saveSegmentsMeta(metaFile, total, probe.etag, probe.lastModified, probe.finalUrl, segments)

                    if (rangeUnsupported.get() && !control.paused.get() && !control.canceled.get()) {
                        fallbackToSingle = true
                    } else if (fatalError.get() && !control.paused.get() && !control.canceled.get()) {
                        throw firstFailure.get() ?: RuntimeException("Parallel segment transfer failed")
                    }
                } else {
                    fallbackToSingle = true
                }

                if (fallbackToSingle && !control.paused.get() && !control.canceled.get()) {
                    if (segments != null) {
                        // Server ignored Range during multi-segment; restart cleanly as 1x stream
                        tempFile.delete()
                        metaFile.delete()
                        downloadedCounter.set(0L)
                        effectiveConnections = 1
                        itemsMap[id]?.let { itemsMap[id] = it.copy(threadsUsed = 1, downloadedBytes = 0L) }
                    }
                    downloadSingleStream(
                        context = context,
                        url = probe.finalUrl,
                        userAgent = workingItem.userAgent,
                        referer = workingItem.referer,
                        cookieSnapshot = workingItem.cookieSnapshot,
                        destFile = tempFile,
                        supportsRangeResume = probe.supportsRanges,
                        counter = downloadedCounter,
                        control = control,
                        profileId = workingItem.profileId
                    )
                }
            } finally {
                progressStop.set(true)
                monitorThread.interrupt()
            }

            if (control.canceled.get()) {
                tempFile.delete()
                metaFile.delete()
                return
            }
            if (control.paused.get()) {
                val cur = itemsMap[id] ?: return
                val updated = cur.copy(
                    downloadedBytes = downloadedCounter.get(),
                    status = Status.PAUSED,
                    speedBytesPerSec = 0L
                )
                itemsMap[id] = updated
                persist(context)
                syncToRoom(context, updated)
                DownloadNotificationHelper.updateProgress(context, updated)
                notifyListeners()
                return
            }

            val actualDownloaded = downloadedCounter.get()
            if (total > 0L && actualDownloaded != total) {
                throw RuntimeException("Incomplete transfer ($actualDownloaded / $total bytes)")
            }

            val curBeforeSave = itemsMap[id] ?: workingItem
            val sniffedExt = DownloadFilenameResolver.sniffExtensionFromFile(tempFile, curBeforeSave.mimeType)
            val finalFileName = if (sniffedExt != null && probe.contentDisposition.isBlank()) {
                val cur = curBeforeSave.fileName
                val curExt = cur.substringAfterLast('.', "").lowercase(Locale.US)
                val needsReplace = !cur.contains('.') || curExt == "bin" ||
                    DownloadFilenameResolver.isServerScriptExtension(curExt)
                if (needsReplace) {
                    val stem = if (cur.contains('.')) cur.substringBeforeLast('.') else cur
                    "${stem.ifBlank { "download_${System.currentTimeMillis()}" }}.$sniffedExt"
                } else {
                    cur
                }
            } else {
                curBeforeSave.fileName
            }

            val tempLen = tempFile.length()
            val (savedUri, sha256Hex) = saveTempToDownloads(
                context = context,
                tempFile = tempFile,
                fileName = finalFileName,
                mimeType = curBeforeSave.mimeType
            )
            tempFile.delete()
            metaFile.delete()

            val finalSize = total.takeIf { it > 0L } ?: tempLen.coerceAtLeast(actualDownloaded)
            val completedItem = curBeforeSave.copy(
                fileName = finalFileName,
                category = detectCategory(finalFileName, curBeforeSave.mimeType),
                totalBytes = finalSize,
                downloadedBytes = finalSize,
                speedBytesPerSec = 0L,
                threadsUsed = effectiveConnections,
                sha256 = sha256Hex,
                status = Status.COMPLETED,
                contentUri = savedUri.toString(),
                errorMessage = ""
            )
            itemsMap[id] = completedItem
            persist(context)
            syncToRoom(context, completedItem)
            DownloadNotificationHelper.showCompleted(context, completedItem)
            notifyListeners()

            if (!completedItem.isIncognito) {
                DownloadPerfLogger.record(
                    context,
                    DownloadPerfLogger.Entry(
                        id = id,
                        fileName = completedItem.fileName,
                        mode = prefs.downloadMode.name,
                        requestedConns = requestedConnections,
                        effectiveConns = effectiveConnections,
                        probeMs = probeDurationMs,
                        durationMs = (System.currentTimeMillis() - downloadStartMs).coerceAtLeast(1L),
                        totalBytes = finalSize,
                        adaptiveReductions = adaptiveReductions.get(),
                        retries = completedItem.retryCount,
                        status = "COMPLETED"
                    )
                )
            }
            return
        } catch (ope: OfflinePauseException) {
            if (control.canceled.get() || control.paused.get()) return
            val cur = itemsMap[id] ?: initial
            waitingForNetworkIds.add(id)
            registerNetworkResumeCallback(context)
            val pausedOffline = cur.copy(
                status = Status.PAUSED,
                speedBytesPerSec = 0L,
                errorMessage = ope.message ?: "Waiting for network…"
            )
            itemsMap[id] = pausedOffline
            persist(context)
            syncToRoom(context, pausedOffline)
            DownloadNotificationHelper.updateProgress(context, pausedOffline)
            notifyListeners()
            return
        } catch (pde: PermanentDownloadException) {
            if (control.canceled.get() || control.paused.get()) return
            val cur = itemsMap[id] ?: initial
            val failedItem = cur.copy(
                status = Status.FAILED,
                speedBytesPerSec = 0L,
                errorMessage = pde.message ?: "Download failed"
            )
            itemsMap[id] = failedItem
            persist(context)
            syncToRoom(context, failedItem)
            DownloadNotificationHelper.showFailed(context, failedItem)
            notifyListeners()
            return
        } catch (oom: OutOfMemoryError) {
            if (control.canceled.get() || control.paused.get()) return
            val cur = itemsMap[id] ?: initial
            val failedItem = cur.copy(
                status = Status.FAILED,
                speedBytesPerSec = 0L,
                errorMessage = "Out of memory during download"
            )
            itemsMap[id] = failedItem
            persist(context)
            syncToRoom(context, failedItem)
            DownloadNotificationHelper.showFailed(context, failedItem)
            notifyListeners()
            return
        } catch (e: Exception) {
            if (control.canceled.get() || control.paused.get()) return
            val cur = itemsMap[id] ?: initial
            val maxRetries = prefs.downloadMaxRetries
            val canRetry = maxRetries == PrefsManager.RETRY_INFINITE || cur.retryCount < maxRetries

            if (!isNetworkValidated(context)) {
                waitingForNetworkIds.add(id)
                registerNetworkResumeCallback(context)
                val pausedOffline = cur.copy(
                    status = Status.PAUSED,
                    speedBytesPerSec = 0L,
                    errorMessage = "Waiting for network…"
                )
                itemsMap[id] = pausedOffline
                persist(context)
                syncToRoom(context, pausedOffline)
                DownloadNotificationHelper.updateProgress(context, pausedOffline)
                notifyListeners()
                return
            }

            if (canRetry) {
                val nextAttempt = cur.retryCount + 1
                val retryLabel = if (maxRetries == PrefsManager.RETRY_INFINITE) {
                    "Retrying ($nextAttempt/∞)…"
                } else {
                    "Retrying ($nextAttempt/$maxRetries)…"
                }
                val retrying = cur.copy(
                    retryCount = nextAttempt,
                    status = Status.PROBING,
                    speedBytesPerSec = 0L,
                    errorMessage = retryLabel
                )
                itemsMap[id] = retrying
                notifyListeners()

                val backoffMs = (1000L * (1L shl nextAttempt.coerceAtMost(6))).coerceAtMost(60_000L) +
                    (0..400).random().toLong()
                var slept = 0L
                while (slept < backoffMs) {
                    if (control.canceled.get() || control.paused.get()) return
                    try {
                        Thread.sleep(250L)
                    } catch (_: InterruptedException) {
                        return
                    }
                    slept += 250L
                }
                if (!control.canceled.get() && !control.paused.get()) {
                    continue
                }
                return
            }

            val failedItem = cur.copy(
                status = Status.FAILED,
                speedBytesPerSec = 0L,
                errorMessage = e.message ?: "Download error"
            )
            itemsMap[id] = failedItem
            persist(context)
            syncToRoom(context, failedItem)
            DownloadNotificationHelper.showFailed(context, failedItem)
            notifyListeners()
            return
        }
        }
    }

    private fun downloadRangeSegmentResumable(
        context: Context,
        url: String,
        userAgent: String,
        referer: String,
        cookieSnapshot: String,
        ifRange: String,
        destFile: File,
        seg: SegmentState,
        counter: AtomicLong,
        control: ActiveControl,
        profileId: String = ProfileManager.DEFAULT_PROFILE_ID,
        onThrottle: (Int) -> Boolean
    ) {
        var segRetries = 0
        while (seg.current <= seg.end && !control.canceled.get() && !control.paused.get()) {
            val conn = openConnection(
                context = context,
                url = url,
                userAgent = userAgent,
                referer = referer,
                cookieSnapshot = cookieSnapshot,
                rangeHeader = "bytes=${seg.current}-${seg.end}",
                ifRange = ifRange,
                profileId = profileId
            )
            try {
                val code = conn.responseCode
                if (code == 200) {
                    throw RangeUnsupportedException("Server ignored Range (HTTP 200)")
                }
                if (isPermanentHttpError(code)) {
                    throw PermanentDownloadException(httpErrorMessage(code))
                }
                if (code == 429 || code == 403 || code == 503) {
                    val alreadyAtSingleWorker = onThrottle(code)
                    if (code == 403 && alreadyAtSingleWorker) {
                        throw PermanentDownloadException(httpErrorMessage(code))
                    }
                    val retryAfterSec = conn.getHeaderField("Retry-After")?.toLongOrNull()?.coerceIn(1L, 30L)
                    if (retryAfterSec != null) {
                        Thread.sleep(retryAfterSec * 1000L)
                    }
                    throw RuntimeException(httpErrorMessage(code))
                }
                if (code != 206) {
                    throw RuntimeException(httpErrorMessage(code))
                }

                val buffer = ByteArray(BUFFER_SIZE)
                RandomAccessFile(destFile, "rw").use { raf ->
                    raf.seek(seg.current)
                    BufferedInputStream(conn.inputStream, BUFFER_SIZE).use { input ->
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            if (control.canceled.get() || control.paused.get()) return
                            val remaining = (seg.end - seg.current + 1L).coerceAtLeast(0L)
                            if (remaining == 0L) break
                            val toWrite = read.toLong().coerceAtMost(remaining).toInt()
                            raf.write(buffer, 0, toWrite)
                            seg.current += toWrite.toLong()
                            counter.addAndGet(toWrite.toLong())
                            if (seg.current > seg.end) break
                        }
                    }
                }
                break
            } catch (rue: RangeUnsupportedException) {
                throw rue
            } catch (pde: PermanentDownloadException) {
                throw pde
            } catch (oom: OutOfMemoryError) {
                throw PermanentDownloadException("Out of memory during download")
            } catch (ioe: IOException) {
                if (ioe.message?.contains("ENOSPC", ignoreCase = true) == true ||
                    ioe.message?.contains("No space", ignoreCase = true) == true
                ) {
                    throw PermanentDownloadException("Not enough storage space")
                }
                segRetries++
                if (segRetries >= 3 || control.canceled.get() || control.paused.get()) {
                    throw ioe
                }
                try {
                    Thread.sleep(600L * segRetries)
                } catch (_: InterruptedException) {
                    return
                }
            } catch (e: Exception) {
                segRetries++
                if (segRetries >= 3 || control.canceled.get() || control.paused.get()) {
                    throw e
                }
                try {
                    Thread.sleep(600L * segRetries)
                } catch (_: InterruptedException) {
                    return
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun downloadSingleStream(
        context: Context,
        url: String,
        userAgent: String,
        referer: String,
        cookieSnapshot: String,
        destFile: File,
        supportsRangeResume: Boolean,
        counter: AtomicLong,
        control: ActiveControl,
        profileId: String = ProfileManager.DEFAULT_PROFILE_ID
    ) {
        val existingOffset = if (supportsRangeResume && destFile.exists()) destFile.length() else 0L
        if (existingOffset > 0L) {
            counter.set(existingOffset)
        }
        val rangeHdr = if (existingOffset > 0L) "bytes=$existingOffset-" else null
        val conn = openConnection(
            context = context,
            url = url,
            userAgent = userAgent,
            referer = referer,
            cookieSnapshot = cookieSnapshot,
            rangeHeader = rangeHdr,
            profileId = profileId
        )
        try {
            val code = conn.responseCode
            if (isPermanentHttpError(code) || code == 403) {
                throw PermanentDownloadException(httpErrorMessage(code))
            }
            if (code !in 200..299) {
                throw RuntimeException(httpErrorMessage(code))
            }
            val append = (code == 206 && existingOffset > 0L)
            if (!append) counter.set(0L)
            val buffer = ByteArray(BUFFER_SIZE)
            FileOutputStream(destFile, append).use { out ->
                BufferedInputStream(conn.inputStream, BUFFER_SIZE).use { input ->
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        if (control.canceled.get() || control.paused.get()) return
                        out.write(buffer, 0, read)
                        counter.addAndGet(read.toLong())
                    }
                }
            }
        } catch (ioe: IOException) {
            if (ioe.message?.contains("ENOSPC", ignoreCase = true) == true ||
                ioe.message?.contains("No space", ignoreCase = true) == true
            ) {
                throw PermanentDownloadException("Not enough storage space")
            }
            throw ioe
        } finally {
            conn.disconnect()
        }
    }

    sealed class ApkPrepareResult {
        data class Ready(val item: DownloadItem, val fileProviderUri: Uri, val fileSizeBytes: Long) : ApkPrepareResult()
        data class Error(val message: String) : ApkPrepareResult()
    }

    private fun stagedApkDir(context: Context): File {
        return File(context.filesDir, "apk_downloads").apply {
            if (!exists()) mkdirs()
        }
    }

    private fun stagedApkFileFor(context: Context, id: String): File {
        val safeId = id.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        return File(stagedApkDir(context), "$safeId.apk")
    }

    fun isApkDownload(item: DownloadItem): Boolean {
        return item.category == FileCategory.APK ||
            item.fileName.lowercase(Locale.US).endsWith(".apk")
    }

    fun prepareVerifiedApkForInstall(context: Context, downloadId: String): ApkPrepareResult {
        ensureLoaded(context)
        val item = itemsMap[downloadId]
            ?: return ApkPrepareResult.Error("Download record not found in Evo.")
        if (item.status != Status.COMPLETED) {
            return ApkPrepareResult.Error("Download is not complete yet.")
        }
        if (!isApkDownload(item)) {
            return ApkPrepareResult.Error("Selected file is not an APK package.")
        }
        if (item.contentUri.isBlank()) {
            return ApkPrepareResult.Error("APK file record has no location.")
        }

        val sourceUri = try {
            Uri.parse(item.contentUri)
        } catch (_: Exception) {
            return ApkPrepareResult.Error("Invalid APK location.")
        }

        val stagedFile = stagedApkFileFor(context, item.id)
        try {
            val input = context.contentResolver.openInputStream(sourceUri)
                ?: run {
                    stagedFile.delete()
                    return ApkPrepareResult.Error("APK file was deleted or moved.")
                }
            input.use { stream ->
                FileOutputStream(stagedFile).use { out ->
                    stream.copyTo(out, BUFFER_SIZE)
                }
            }
        } catch (_: Exception) {
            stagedFile.delete()
            return ApkPrepareResult.Error("APK file could not be read (deleted or permission missing).")
        }

        val actualSize = stagedFile.length()
        if (actualSize <= 0L) {
            stagedFile.delete()
            return ApkPrepareResult.Error("Downloaded APK file is empty or incomplete.")
        }
        if (item.totalBytes > 0L && actualSize < item.totalBytes) {
            stagedFile.delete()
            return ApkPrepareResult.Error("APK download is incomplete ($actualSize / ${item.totalBytes} bytes).")
        }

        val pkgInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    stagedFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(stagedFile.absolutePath, 0)
            }
        } catch (_: Exception) {
            null
        }
        if (pkgInfo == null) {
            stagedFile.delete()
            return ApkPrepareResult.Error("APK file appears corrupt or invalid.")
        }

        val providerUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            stagedFile
        )
        return ApkPrepareResult.Ready(item, providerUri, actualSize)
    }

    fun registerCompletedUpdateApk(
        context: Context,
        url: String,
        fileName: String,
        sourceTempFile: File
    ): DownloadItem {
        ensureLoaded(context)
        val mime = "application/vnd.android.package-archive"
        val (savedUri, sha256Hex) = saveTempToDownloads(context, sourceTempFile, fileName, mime)
        val size = sourceTempFile.length()
        val id = "dl_upd_${System.currentTimeMillis()}_${(100..999).random()}"
        val item = DownloadItem(
            id = id,
            url = url,
            fileName = fileName,
            mimeType = mime,
            userAgent = "Evo-Updater",
            sha256 = sha256Hex,
            category = FileCategory.APK,
            totalBytes = size,
            downloadedBytes = size,
            status = Status.COMPLETED,
            contentUri = savedUri.toString()
        )
        itemsMap[id] = item
        persist(context)
        syncToRoom(context, item)
        notifyListeners()
        return item
    }

    fun beginExternalDownload(
        context: Context,
        url: String,
        fileName: String,
        mimeType: String,
        totalBytes: Long = -1L,
        userAgent: String = "Evo-Blob",
        isIncognito: Boolean = false,
        profileId: String = ProfileManager.getActiveProfileId(context)
    ): DownloadItem {
        ensureLoaded(context)
        val cleanProfileId = ProfileManager.sanitizeProfileId(profileId)
        val safeName = DownloadFilenameResolver.sanitizeFileName(fileName)
        val id = "dl_ext_${System.currentTimeMillis()}_${(1000..9999).random()}"
        val item = DownloadItem(
            id = id,
            url = url,
            fileName = safeName,
            mimeType = mimeType,
            userAgent = userAgent,
            isIncognito = isIncognito,
            profileId = cleanProfileId,
            category = detectCategory(safeName, mimeType),
            totalBytes = totalBytes,
            downloadedBytes = 0L,
            status = Status.DOWNLOADING
        )
        itemsMap[id] = item
        persist(context)
        syncToRoom(context, item)
        notifyListeners()
        DownloadNotificationHelper.updateProgress(context.applicationContext, item)
        return item
    }

    fun updateExternalDownloadProgress(
        context: Context,
        id: String,
        downloadedBytes: Long,
        totalBytes: Long
    ) {
        val prev = itemsMap[id] ?: return
        val updated = prev.copy(
            downloadedBytes = downloadedBytes,
            totalBytes = if (totalBytes > 0L) totalBytes else prev.totalBytes,
            status = Status.DOWNLOADING
        )
        itemsMap[id] = updated
        notifyListeners()
        DownloadNotificationHelper.updateProgress(context.applicationContext, updated)
    }

    fun completeExternalDownload(
        context: Context,
        id: String,
        sourceTempFile: File
    ): DownloadItem? {
        val prev = itemsMap[id] ?: return null
        val sniffedExt = DownloadFilenameResolver.sniffExtensionFromFile(sourceTempFile, prev.mimeType)
        val finalName = if (sniffedExt != null &&
            (!prev.fileName.contains('.') || prev.fileName.endsWith(".bin", ignoreCase = true))
        ) {
            "${prev.fileName.substringBeforeLast('.')}.$sniffedExt"
        } else {
            prev.fileName
        }
        val (savedUri, sha256Hex) = saveTempToDownloads(
            context = context,
            tempFile = sourceTempFile,
            fileName = finalName,
            mimeType = prev.mimeType,
            subDir = "Evo"
        )
        val size = sourceTempFile.length().coerceAtLeast(prev.downloadedBytes)
        val updated = prev.copy(
            fileName = finalName,
            category = detectCategory(finalName, prev.mimeType),
            totalBytes = size,
            downloadedBytes = size,
            sha256 = sha256Hex,
            status = Status.COMPLETED,
            contentUri = savedUri.toString(),
            errorMessage = ""
        )
        itemsMap[id] = updated
        persist(context)
        syncToRoom(context, updated)
        notifyListeners()
        DownloadNotificationHelper.showCompleted(context.applicationContext, updated)
        return updated
    }

    fun failExternalDownload(
        context: Context,
        id: String,
        errorMessage: String
    ) {
        val prev = itemsMap[id] ?: return
        val updated = prev.copy(
            status = Status.FAILED,
            errorMessage = errorMessage
        )
        itemsMap[id] = updated
        persist(context)
        syncToRoom(context, updated)
        notifyListeners()
        DownloadNotificationHelper.showFailed(context.applicationContext, updated)
    }

    private fun saveTempToDownloads(
        context: Context,
        tempFile: File,
        fileName: String,
        mimeType: String,
        subDir: String? = null
    ): Pair<Uri, String> {
        val safeName = DownloadFilenameResolver.sanitizeFileName(fileName)
        val digest = MessageDigest.getInstance("SHA-256")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relativePath = if (subDir.isNullOrBlank()) {
                Environment.DIRECTORY_DOWNLOADS
            } else {
                "${Environment.DIRECTORY_DOWNLOADS}/$subDir"
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw RuntimeException("MediaStore insert failed")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    BufferedInputStream(FileInputStream(tempFile), BUFFER_SIZE).use { input ->
                        val buf = ByteArray(BUFFER_SIZE)
                        var read: Int
                        while (input.read(buf).also { read = it } != -1) {
                            digest.update(buf, 0, read)
                            out.write(buf, 0, read)
                        }
                    }
                } ?: throw RuntimeException("Failed to open output stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                val hex = digest.digest().joinToString("") { "%02x".format(it) }
                return uri to hex
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            val hasLegacyStorage = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            val baseDownloadsDir = if (hasLegacyStorage) {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            } else {
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            }
            val downloadsDir = if (subDir.isNullOrBlank()) baseDownloadsDir else File(baseDownloadsDir, subDir)
            if (!downloadsDir.exists()) downloadsDir.mkdirs()
            var target = File(downloadsDir, safeName)
            if (target.exists()) {
                val base = safeName.substringBeforeLast('.', safeName)
                val ext = safeName.substringAfterLast('.', "")
                var idx = 1
                while (target.exists() && idx < 999) {
                    target = File(
                        downloadsDir,
                        if (ext.isNotEmpty()) "$base ($idx).$ext" else "$base ($idx)"
                    )
                    idx++
                }
            }
            BufferedInputStream(FileInputStream(tempFile), BUFFER_SIZE).use { input ->
                FileOutputStream(target).use { out ->
                    val buf = ByteArray(BUFFER_SIZE)
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        digest.update(buf, 0, read)
                        out.write(buf, 0, read)
                    }
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target) to hex
        }
    }

    private fun syncToRoom(context: Context, item: DownloadItem) {
        if (item.isIncognito) return
        dbScope.launch {
            try {
                BrowserDatabase.getInstance(context, item.profileId).browserDao().upsertDownload(
                    DownloadEntity(
                        id = item.id,
                        url = item.url,
                        fileName = item.fileName,
                        mimeType = item.mimeType,
                        category = item.category.name,
                        totalBytes = item.totalBytes,
                        downloadedBytes = item.downloadedBytes,
                        speedBytesPerSec = item.speedBytesPerSec,
                        threadsUsed = item.threadsUsed,
                        status = item.status.name,
                        contentUri = item.contentUri,
                        errorMessage = item.errorMessage,
                        retryCount = item.retryCount,
                        createdAt = item.createdAt
                    )
                )
            } catch (_: Exception) {
            }
        }
    }

    private fun deleteRecordFromRoom(
        context: Context,
        id: String,
        profileId: String = ProfileManager.DEFAULT_PROFILE_ID
    ) {
        dbScope.launch {
            try {
                BrowserDatabase.getInstance(context, profileId).browserDao().deleteDownloadById(id)
            } catch (_: Exception) {
            }
        }
    }

    fun removeProfileItemsFromMemory(context: Context, profileId: String, deleteFiles: Boolean = false) {
        ensureLoaded(context)
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val matching = itemsMap.values.filter { it.profileId == clean }.toList()
        matching.forEach { item ->
            controlsMap[item.id]?.canceled?.set(true)
            controlsMap[item.id]?.future?.cancel(true)
            waitingForNetworkIds.remove(item.id)
            if (deleteFiles && item.contentUri.isNotBlank()) {
                deletePhysicalFile(context, item.contentUri)
            }
            tempFileFor(context, item.id).delete()
            metaFileFor(context, item.id).delete()
            stagedApkFileFor(context, item.id).delete()
            itemsMap.remove(item.id)
            DownloadNotificationHelper.cancelNotification(context, item.id)
        }
        persist(context)
        notifyListeners()
    }

    private fun parseDownloadsJson(
        raw: String,
        fallbackProfileId: String,
        interruptedOut: MutableSet<String>? = null
    ) {
        if (raw.isBlank()) return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val url = obj.optString("url")
                val name = obj.optString("name")
                if (id.isBlank() || name.isBlank()) continue
                val statusStr = obj.optString("status", Status.FAILED.name)
                val parsedStatus = try {
                    val s = Status.valueOf(statusStr)
                    if (s == Status.DOWNLOADING || s == Status.PROBING || s == Status.QUEUED) {
                        // The process died while this item was in flight: park it
                        // as PAUSED and let ensureLoaded() re-queue it (M5).
                        interruptedOut?.add(id)
                        Status.PAUSED
                    } else {
                        s
                    }
                } catch (_: Exception) {
                    Status.COMPLETED
                }
                val mime = obj.optString("mime", "application/octet-stream")
                val pid = ProfileManager.sanitizeProfileId(
                    obj.optString("profileId", fallbackProfileId).ifBlank { fallbackProfileId }
                )
                itemsMap[id] = DownloadItem(
                    id = id,
                    url = url,
                    fileName = name,
                    mimeType = mime,
                    userAgent = obj.optString("ua", ""),
                    referer = obj.optString("ref", ""),
                    profileId = pid,
                    sha256 = obj.optString("sha256", ""),
                    category = detectCategory(name, mime),
                    totalBytes = obj.optLong("total", -1L),
                    downloadedBytes = obj.optLong("downloaded", 0L),
                    threadsUsed = obj.optInt("threads", 1),
                    status = parsedStatus,
                    contentUri = obj.optString("uri", ""),
                    createdAt = obj.optLong("ts", System.currentTimeMillis())
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun ensureLoaded(context: Context) {
        if (loadedFromPrefs) return
        val interrupted = LinkedHashSet<String>()
        synchronized(this) {
            if (loadedFromPrefs) return
            val prefs = PrefsManager(context)
            parseDownloadsJson(
                prefs.getBrowserDownloadsJson(ProfileManager.DEFAULT_PROFILE_ID),
                ProfileManager.DEFAULT_PROFILE_ID,
                interrupted
            )
            for (p in ProfileManager.getProfiles(context)) {
                if (!p.isDefault) {
                    parseDownloadsJson(prefs.getBrowserDownloadsJson(p.id), p.id, interrupted)
                }
            }
            loadedFromPrefs = true
        }
        resumeInterrupted(context.applicationContext, interrupted)
    }

    /**
     * M5 — process-death recovery: downloads that were in flight when the
     * process died (parked as PAUSED by [parseDownloadsJson]) are re-queued
     * and started again with their persisted byte offsets (Range resume).
     * User-paused and failed items are never touched here.
     */
    private fun resumeInterrupted(appContext: Context, interrupted: Set<String>) {
        if (interrupted.isEmpty()) return
        var resumed = false
        for (id in interrupted) {
            val cur = itemsMap[id] ?: continue
            if (cur.status != Status.PAUSED) continue
            val updated = cur.copy(status = Status.QUEUED, errorMessage = "")
            itemsMap[id] = updated
            syncToRoom(appContext, updated)
            DownloadWorker.track(appContext, id)
            resumed = true
        }
        if (!resumed) return
        persist(appContext)
        notifyListeners()
        scheduleNext(appContext)
    }

    private fun persist(context: Context) {
        val prefs = PrefsManager(context)
        val byProfile = itemsMap.values
            .filter { !it.isIncognito }
            .groupBy { ProfileManager.sanitizeProfileId(it.profileId) }
        val profileIds = LinkedHashSet<String>().apply {
            add(ProfileManager.DEFAULT_PROFILE_ID)
            ProfileManager.getProfiles(context).forEach { add(it.id) }
            addAll(byProfile.keys)
        }
        for (pid in profileIds) {
            val list = byProfile[pid].orEmpty()
                .sortedByDescending { it.createdAt }
                .take(80)
            if (list.isEmpty()) {
                prefs.setBrowserDownloadsJson(pid, "")
                continue
            }
            val arr = JSONArray()
            list.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("url", item.url)
                        put("name", item.fileName)
                        put("mime", item.mimeType)
                        put("ua", item.userAgent)
                        put("ref", item.referer)
                        put("profileId", item.profileId)
                        put("sha256", item.sha256)
                        put("total", item.totalBytes)
                        put("downloaded", item.downloadedBytes)
                        put("threads", item.threadsUsed)
                        put("status", item.status.name)
                        put("uri", item.contentUri)
                        put("ts", item.createdAt)
                    }
                )
            }
            prefs.setBrowserDownloadsJson(pid, arr.toString())
        }
    }
}
