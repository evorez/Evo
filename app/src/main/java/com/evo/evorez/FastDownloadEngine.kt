package com.evo.evorez

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.evo.evorez.data.db.BrowserDatabase
import com.evo.evorez.data.db.DownloadEntity
import com.evo.evorez.downloads.DownloadNotificationHelper
import com.evo.evorez.downloads.DownloadWorker
import com.evo.evorez.net.SecureDnsEngine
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
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object FastDownloadEngine {

    init {
        System.setProperty("http.keepAlive", "true")
        System.setProperty("http.maxConnections", "32")
    }

    enum class Status {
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
        val category: FileCategory = FileCategory.OTHER,
        val totalBytes: Long = -1L,
        val downloadedBytes: Long = 0L,
        val speedBytesPerSec: Long = 0L,
        val threadsUsed: Int = 1,
        val retryCount: Int = 0,
        val status: Status = Status.PROBING,
        val contentUri: String = "",
        val errorMessage: String = "",
        val createdAt: Long = System.currentTimeMillis()
    )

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

    private const val MAX_CONCURRENT_DOWNLOADS = 6
    private const val MAX_SEGMENTS_PER_FILE = 8
    private const val MIN_SIZE_FOR_SEGMENTATION = 512L * 1024L
    private const val BUFFER_SIZE = 256 * 1024
    private const val MAX_AUTO_RETRIES = 2

    private val dbScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fileExecutor = Executors.newFixedThreadPool(MAX_CONCURRENT_DOWNLOADS)
    private val segmentExecutor = Executors.newFixedThreadPool(MAX_CONCURRENT_DOWNLOADS * MAX_SEGMENTS_PER_FILE)
    private val itemsMap = ConcurrentHashMap<String, DownloadItem>()
    private val controlsMap = ConcurrentHashMap<String, ActiveControl>()
    private val listeners = ConcurrentHashMap.newKeySet<() -> Unit>()
    @Volatile private var loadedFromPrefs = false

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

    fun getItems(context: Context): List<DownloadItem> {
        ensureLoaded(context)
        return itemsMap.values.sortedByDescending { it.createdAt }
    }

    /**
     * 1. Clear Download History Only:
     * Removes finished database & history records WITHOUT deleting physical files.
     */
    fun clearHistoryOnly(context: Context) {
        ensureLoaded(context)
        val keysToRemove = itemsMap.values
            .filter { it.status == Status.COMPLETED || it.status == Status.FAILED || it.status == Status.CANCELED }
            .map { it.id }
        keysToRemove.forEach { id ->
            itemsMap.remove(id)
            stagedApkFileFor(context, id).delete()
            deleteRecordFromRoom(context, id)
        }
        persist(context)
        notifyListeners()
    }

    /**
     * 3. Remove From History:
     * Removes an individual record while preserving its downloaded file on storage.
     */
    fun removeFromHistoryOnly(context: Context, id: String) {
        ensureLoaded(context)
        itemsMap.remove(id)
        stagedApkFileFor(context, id).delete()
        deleteRecordFromRoom(context, id)
        persist(context)
        notifyListeners()
    }

    /**
     * 2. Delete Downloaded File:
     * Deletes the actual physical downloaded file from storage and removes its record.
     */
    fun deleteDownloadedFileAndRecord(context: Context, id: String): Boolean {
        ensureLoaded(context)
        val item = itemsMap[id] ?: return false
        val deleted = deletePhysicalFile(context, item.contentUri)
        tempFileFor(context, id).delete()
        metaFileFor(context, id).delete()
        stagedApkFileFor(context, id).delete()
        itemsMap.remove(id)
        deleteRecordFromRoom(context, id)
        persist(context)
        notifyListeners()
        return deleted
    }

    /**
     * Batch delete physical files for selected completed download IDs.
     */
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
        tempFileFor(context, id).delete()
        metaFileFor(context, id).delete()
        itemsMap.remove(id)
        deleteRecordFromRoom(context, id)
        DownloadNotificationHelper.cancelNotification(context, id)
        persist(context)
        notifyListeners()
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
        userAgent: String
    ): DownloadItem {
        ensureLoaded(context)
        val id = "dl_${System.currentTimeMillis()}_${(1000..9999).random()}"
        val category = detectCategory(fileName, mimeType)
        val item = DownloadItem(
            id = id,
            url = url,
            fileName = fileName,
            mimeType = mimeType,
            userAgent = userAgent,
            category = category,
            status = Status.PROBING
        )
        itemsMap[id] = item
        persist(context)
        syncToRoom(context, item)
        notifyListeners()
        DownloadNotificationHelper.updateProgress(context.applicationContext, item)
        DownloadWorker.track(context.applicationContext, id)
        startWorker(context.applicationContext, id)
        return item
    }

    fun pause(context: Context, id: String) {
        controlsMap[id]?.paused?.set(true)
        val cur = itemsMap[id] ?: return
        if (cur.status == Status.DOWNLOADING || cur.status == Status.PROBING) {
            val updated = cur.copy(status = Status.PAUSED, speedBytesPerSec = 0L)
            itemsMap[id] = updated
            persist(context)
            syncToRoom(context, updated)
            DownloadNotificationHelper.cancelNotification(context, id)
            notifyListeners()
        }
    }

    fun resume(context: Context, id: String) {
        val cur = itemsMap[id] ?: return
        if (cur.status == Status.PAUSED || cur.status == Status.FAILED) {
            val updated = cur.copy(status = Status.PROBING, errorMessage = "", retryCount = 0)
            itemsMap[id] = updated
            persist(context)
            syncToRoom(context, updated)
            notifyListeners()
            DownloadWorker.track(context.applicationContext, id)
            startWorker(context.applicationContext, id)
        }
    }

    fun cancel(context: Context, id: String) {
        controlsMap[id]?.canceled?.set(true)
        controlsMap[id]?.future?.cancel(true)
        val cur = itemsMap[id] ?: return
        val updated = cur.copy(status = Status.CANCELED, speedBytesPerSec = 0L)
        itemsMap[id] = updated
        tempFileFor(context, id).delete()
        metaFileFor(context, id).delete()
        persist(context)
        syncToRoom(context, updated)
        DownloadNotificationHelper.cancelNotification(context, id)
        notifyListeners()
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

    private fun saveSegmentsMeta(metaFile: File, totalBytes: Long, segments: List<SegmentState>) {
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
                put("segments", arr)
            }
            metaFile.writeText(root.toString())
        } catch (_: Exception) {
        }
    }

    private fun loadSegmentsMeta(metaFile: File, expectedTotal: Long): List<SegmentState>? {
        if (!metaFile.exists()) return null
        return try {
            val root = JSONObject(metaFile.readText())
            if (root.optLong("total", -1L) != expectedTotal) return null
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
            runDownload(context, id, control)
        }
    }

    private data class ProbeResult(
        val finalUrl: String,
        val totalBytes: Long,
        val supportsRanges: Boolean
    )

    private fun openConnection(url: String, userAgent: String, rangeHeader: String? = null): HttpURLConnection {
        var currentUrl = url
        var redirects = 0
        while (redirects < 6) {
            val conn = SecureDnsEngine.openConnection(currentUrl).apply {
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 20_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Connection", "keep-alive")
                val cookies = try {
                    CookieManager.getInstance().getCookie(currentUrl)
                } catch (_: Exception) {
                    null
                }
                if (!cookies.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookies)
                }
                if (rangeHeader != null) {
                    setRequestProperty("Range", rangeHeader)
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
        return SecureDnsEngine.openConnection(currentUrl)
    }

    private fun probeUrl(url: String, userAgent: String): ProbeResult {
        var conn: HttpURLConnection? = null
        try {
            conn = openConnection(url, userAgent, "bytes=0-0")
            val finalUrl = conn.url.toString()
            val code = conn.responseCode
            val acceptRanges = conn.getHeaderField("Accept-Ranges").orEmpty()
            val contentRange = conn.getHeaderField("Content-Range").orEmpty()
            var totalBytes = -1L
            var supportsRanges = code == 206 || acceptRanges.equals("bytes", ignoreCase = true)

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
            if (totalBytes <= 0L) {
                conn.disconnect()
                conn = openConnection(finalUrl, userAgent, null)
                val cl = conn.contentLengthLong
                if (cl > 0L) totalBytes = cl
                supportsRanges = conn.getHeaderField("Accept-Ranges").equals("bytes", ignoreCase = true)
            }
            return ProbeResult(finalUrl, totalBytes, supportsRanges)
        } finally {
            conn?.disconnect()
        }
    }

    private fun runDownload(context: Context, id: String, control: ActiveControl) {
        val initial = itemsMap[id] ?: return
        val tempFile = tempFileFor(context, id)
        val metaFile = metaFileFor(context, id)

        try {
            val probe = probeUrl(initial.url, initial.userAgent)
            val total = probe.totalBytes
            val useMultiThread = probe.supportsRanges && total >= MIN_SIZE_FOR_SEGMENTATION
            val threadCount = if (useMultiThread) {
                when {
                    total >= 8L * 1024L * 1024L -> MAX_SEGMENTS_PER_FILE
                    total >= 2L * 1024L * 1024L -> 6
                    else -> 4
                }
            } else {
                1
            }

            val segments: List<SegmentState>? = if (useMultiThread) {
                val existing = if (tempFile.exists() && tempFile.length() == total) {
                    loadSegmentsMeta(metaFile, total)
                } else {
                    null
                }
                existing ?: run {
                    RandomAccessFile(tempFile, "rw").use { it.setLength(total) }
                    val chunkSize = total / threadCount
                    (0 until threadCount).map { partIdx ->
                        val start = partIdx * chunkSize
                        val end = if (partIdx == threadCount - 1) total - 1 else (start + chunkSize - 1)
                        SegmentState(start = start, current = start, end = end)
                    }
                }
            } else {
                null
            }

            val alreadyDone = segments?.sumOf { (it.current - it.start).coerceAtLeast(0L) } ?: 0L

            itemsMap[id] = initial.copy(
                totalBytes = total,
                downloadedBytes = alreadyDone,
                threadsUsed = segments?.size ?: 1,
                status = Status.DOWNLOADING
            )
            notifyListeners()

            val downloadedCounter = AtomicLong(alreadyDone)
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
                        saveSegmentsMeta(metaFile, total, segments)
                    }

                    val cur = itemsMap[id]
                    if (cur != null && cur.status == Status.DOWNLOADING) {
                        val updated = cur.copy(
                            downloadedBytes = curBytes,
                            speedBytesPerSec = speed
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

            try {
                if (segments != null) {
                    val futures = mutableListOf<Future<*>>()
                    val segError = AtomicBoolean(false)

                    for (seg in segments) {
                        if (seg.current > seg.end) continue
                        futures.add(segmentExecutor.submit {
                            try {
                                downloadRangeSegmentResumable(
                                    url = probe.finalUrl,
                                    userAgent = initial.userAgent,
                                    destFile = tempFile,
                                    seg = seg,
                                    counter = downloadedCounter,
                                    control = control
                                )
                            } catch (_: Exception) {
                                segError.set(true)
                            }
                        })
                    }

                    futures.forEach { f ->
                        try {
                            f.get()
                        } catch (_: Exception) {
                            segError.set(true)
                        }
                    }
                    saveSegmentsMeta(metaFile, total, segments)
                    if (segError.get() && !control.paused.get() && !control.canceled.get()) {
                        throw RuntimeException("Parallel segment transfer failed")
                    }
                } else {
                    downloadSingleStream(
                        url = probe.finalUrl,
                        userAgent = initial.userAgent,
                        destFile = tempFile,
                        supportsRangeResume = probe.supportsRanges,
                        counter = downloadedCounter,
                        control = control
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
                notifyListeners()
                return
            }

            val savedUri = saveTempToDownloads(context, tempFile, initial.fileName, initial.mimeType)
            tempFile.delete()
            metaFile.delete()

            val finalSize = total.takeIf { it > 0L } ?: downloadedCounter.get()
            val cur = itemsMap[id] ?: initial
            val completedItem = cur.copy(
                totalBytes = finalSize,
                downloadedBytes = finalSize,
                speedBytesPerSec = 0L,
                status = Status.COMPLETED,
                contentUri = savedUri.toString()
            )
            itemsMap[id] = completedItem
            persist(context)
            syncToRoom(context, completedItem)
            DownloadNotificationHelper.showCompleted(context, completedItem)
            notifyListeners()
        } catch (e: Exception) {
            if (control.canceled.get() || control.paused.get()) return
            val cur = itemsMap[id] ?: initial
            if (cur.retryCount < MAX_AUTO_RETRIES) {
                val retrying = cur.copy(
                    retryCount = cur.retryCount + 1,
                    status = Status.PROBING,
                    speedBytesPerSec = 0L,
                    errorMessage = "Retrying (${cur.retryCount + 1}/$MAX_AUTO_RETRIES)…"
                )
                itemsMap[id] = retrying
                notifyListeners()
                try {
                    Thread.sleep(1000L)
                } catch (_: InterruptedException) {
                    return
                }
                if (!control.canceled.get() && !control.paused.get()) {
                    runDownload(context, id, control)
                    return
                }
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
        } finally {
            controlsMap.remove(id)
        }
    }

    private fun downloadRangeSegmentResumable(
        url: String,
        userAgent: String,
        destFile: File,
        seg: SegmentState,
        counter: AtomicLong,
        control: ActiveControl
    ) {
        var segRetries = 0
        while (seg.current <= seg.end && !control.canceled.get() && !control.paused.get()) {
            val conn = openConnection(url, userAgent, "bytes=${seg.current}-${seg.end}")
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw RuntimeException("HTTP $code")
                }
                val buffer = ByteArray(BUFFER_SIZE)
                RandomAccessFile(destFile, "rw").use { raf ->
                    raf.seek(seg.current)
                    BufferedInputStream(conn.inputStream, BUFFER_SIZE).use { input ->
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            if (control.canceled.get() || control.paused.get()) return
                            raf.write(buffer, 0, read)
                            seg.current += read.toLong()
                            counter.addAndGet(read.toLong())
                        }
                    }
                }
                break
            } catch (e: Exception) {
                segRetries++
                if (segRetries >= 3 || control.canceled.get() || control.paused.get()) {
                    throw e
                }
                try {
                    Thread.sleep(600L)
                } catch (_: InterruptedException) {
                    return
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun downloadSingleStream(
        url: String,
        userAgent: String,
        destFile: File,
        supportsRangeResume: Boolean,
        counter: AtomicLong,
        control: ActiveControl
    ) {
        val existingOffset = if (supportsRangeResume && destFile.exists()) destFile.length() else 0L
        if (existingOffset > 0L) {
            counter.set(existingOffset)
        }
        val rangeHdr = if (existingOffset > 0L) "bytes=$existingOffset-" else null
        val conn = openConnection(url, userAgent, rangeHdr)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw RuntimeException("HTTP $code")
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

    /**
     * Validates that [downloadId] belongs to Evo's own completed download records,
     * still exists in storage, stages it inside Evo's FileProvider directory,
     * verifies the APK archive header, and returns a FileProvider content:// URI.
     */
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

    /**
     * Registers an update APK downloaded by EvoUpdateChecker into Evo's download records
     * and saves it to Downloads so ApkInstallHelper can run the verified install flow.
     */
    fun registerCompletedUpdateApk(
        context: Context,
        url: String,
        fileName: String,
        sourceTempFile: File
    ): DownloadItem {
        ensureLoaded(context)
        val mime = "application/vnd.android.package-archive"
        val savedUri = saveTempToDownloads(context, sourceTempFile, fileName, mime)
        val size = sourceTempFile.length()
        val id = "dl_upd_${System.currentTimeMillis()}_${(100..999).random()}"
        val item = DownloadItem(
            id = id,
            url = url,
            fileName = fileName,
            mimeType = mime,
            userAgent = "Evo-Updater",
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
        userAgent: String = "Evo-Blob"
    ): DownloadItem {
        ensureLoaded(context)
        val id = "dl_ext_${System.currentTimeMillis()}_${(1000..9999).random()}"
        val item = DownloadItem(
            id = id,
            url = url,
            fileName = fileName,
            mimeType = mimeType,
            userAgent = userAgent,
            category = detectCategory(fileName, mimeType),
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
        val savedUri = saveTempToDownloads(
            context = context,
            tempFile = sourceTempFile,
            fileName = prev.fileName,
            mimeType = prev.mimeType,
            subDir = "Evo"
        )
        val size = sourceTempFile.length().coerceAtLeast(prev.downloadedBytes)
        val updated = prev.copy(
            totalBytes = size,
            downloadedBytes = size,
            status = Status.COMPLETED,
            contentUri = savedUri.toString(),
            errorMessage = ""
        )
        itemsMap[id] = updated
        persist(context)
        syncToRoom(context, updated)
        notifyListeners()
        DownloadNotificationHelper.updateProgress(context.applicationContext, updated)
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
        DownloadNotificationHelper.updateProgress(context.applicationContext, updated)
    }

    private fun saveTempToDownloads(
        context: Context,
        tempFile: File,
        fileName: String,
        mimeType: String,
        subDir: String? = null
    ): Uri {
        val safeName = fileName.ifBlank { "download_${System.currentTimeMillis()}" }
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
                        input.copyTo(out, BUFFER_SIZE)
                    }
                } ?: throw RuntimeException("Failed to open output stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return uri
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
                target = File(
                    downloadsDir,
                    if (ext.isNotEmpty()) "${base}_${System.currentTimeMillis()}.$ext" else "${base}_${System.currentTimeMillis()}"
                )
            }
            BufferedInputStream(FileInputStream(tempFile), BUFFER_SIZE).use { input ->
                FileOutputStream(target).use { out ->
                    input.copyTo(out, BUFFER_SIZE)
                }
            }
            return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        }
    }

    private fun syncToRoom(context: Context, item: DownloadItem) {
        dbScope.launch {
            try {
                BrowserDatabase.getInstance(context).browserDao().upsertDownload(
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

    private fun deleteRecordFromRoom(context: Context, id: String) {
        dbScope.launch {
            try {
                BrowserDatabase.getInstance(context).browserDao().deleteDownloadById(id)
            } catch (_: Exception) {
            }
        }
    }

    private fun ensureLoaded(context: Context) {
        if (loadedFromPrefs) return
        synchronized(this) {
            if (loadedFromPrefs) return
            val prefs = PrefsManager(context)
            val raw = prefs.browserDownloadsJson
            if (raw.isNotBlank()) {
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
                            if (s == Status.DOWNLOADING || s == Status.PROBING) Status.PAUSED else s
                        } catch (_: Exception) {
                            Status.COMPLETED
                        }
                        val mime = obj.optString("mime", "application/octet-stream")
                        itemsMap[id] = DownloadItem(
                            id = id,
                            url = url,
                            fileName = name,
                            mimeType = mime,
                            userAgent = obj.optString("ua", ""),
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
            loadedFromPrefs = true
        }
    }

    private fun persist(context: Context) {
        val prefs = PrefsManager(context)
        val arr = JSONArray()
        itemsMap.values
            .sortedByDescending { it.createdAt }
            .take(40)
            .forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("url", item.url)
                        put("name", item.fileName)
                        put("mime", item.mimeType)
                        put("ua", item.userAgent)
                        put("total", item.totalBytes)
                        put("downloaded", item.downloadedBytes)
                        put("threads", item.threadsUsed)
                        put("status", item.status.name)
                        put("uri", item.contentUri)
                        put("ts", item.createdAt)
                    }
                )
            }
        prefs.browserDownloadsJson = arr.toString()
    }
}
