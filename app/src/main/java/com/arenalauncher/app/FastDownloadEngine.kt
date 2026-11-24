package com.arenalauncher.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object FastDownloadEngine {

    enum class Status {
        PROBING,
        DOWNLOADING,
        PAUSED,
        COMPLETED,
        FAILED,
        CANCELED
    }

    data class DownloadItem(
        val id: String,
        val url: String,
        val fileName: String,
        val mimeType: String,
        val userAgent: String,
        val totalBytes: Long = -1L,
        val downloadedBytes: Long = 0L,
        val speedBytesPerSec: Long = 0L,
        val threadsUsed: Int = 1,
        val status: Status = Status.PROBING,
        val contentUri: String = "",
        val errorMessage: String = "",
        val createdAt: Long = System.currentTimeMillis()
    )

    private class ActiveControl {
        val paused = AtomicBoolean(false)
        val canceled = AtomicBoolean(false)
        @Volatile var future: Future<*>? = null
    }

    private const val MAX_CONCURRENT_DOWNLOADS = 4
    private const val MAX_SEGMENTS_PER_FILE = 6
    private const val MIN_SIZE_FOR_SEGMENTATION = 256L * 1024L
    private const val BUFFER_SIZE = 64 * 1024

    private val fileExecutor = Executors.newFixedThreadPool(MAX_CONCURRENT_DOWNLOADS)
    private val segmentExecutor = Executors.newFixedThreadPool(MAX_CONCURRENT_DOWNLOADS * MAX_SEGMENTS_PER_FILE)
    private val itemsMap = ConcurrentHashMap<String, DownloadItem>()
    private val controlsMap = ConcurrentHashMap<String, ActiveControl>()
    private val listeners = ConcurrentHashMap.newKeySet<() -> Unit>()
    @Volatile private var loadedFromPrefs = false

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

    fun clearHistory(context: Context) {
        ensureLoaded(context)
        val keysToRemove = itemsMap.values
            .filter { it.status == Status.COMPLETED || it.status == Status.FAILED || it.status == Status.CANCELED }
            .map { it.id }
        keysToRemove.forEach { itemsMap.remove(it) }
        persist(context)
        notifyListeners()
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
        val item = DownloadItem(
            id = id,
            url = url,
            fileName = fileName,
            mimeType = mimeType,
            userAgent = userAgent,
            status = Status.PROBING
        )
        itemsMap[id] = item
        persist(context)
        notifyListeners()
        startWorker(context.applicationContext, id)
        return item
    }

    fun pause(context: Context, id: String) {
        controlsMap[id]?.paused?.set(true)
        val cur = itemsMap[id] ?: return
        if (cur.status == Status.DOWNLOADING || cur.status == Status.PROBING) {
            itemsMap[id] = cur.copy(status = Status.PAUSED, speedBytesPerSec = 0L)
            persist(context)
            notifyListeners()
        }
    }

    fun resume(context: Context, id: String) {
        val cur = itemsMap[id] ?: return
        if (cur.status == Status.PAUSED || cur.status == Status.FAILED) {
            itemsMap[id] = cur.copy(status = Status.PROBING, errorMessage = "")
            persist(context)
            notifyListeners()
            startWorker(context.applicationContext, id)
        }
    }

    fun cancel(context: Context, id: String) {
        controlsMap[id]?.canceled?.set(true)
        controlsMap[id]?.future?.cancel(true)
        val cur = itemsMap[id] ?: return
        itemsMap[id] = cur.copy(status = Status.CANCELED, speedBytesPerSec = 0L)
        tempFileFor(context, id).delete()
        persist(context)
        notifyListeners()
    }

    private fun tempFileFor(context: Context, id: String): File {
        val dir = File(context.cacheDir, "fast_downloads")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$id.part")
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
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 25_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Accept-Encoding", "identity")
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
        return (URL(currentUrl).openConnection() as HttpURLConnection)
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

        try {
            val probe = probeUrl(initial.url, initial.userAgent)
            val total = probe.totalBytes
            val useMultiThread = probe.supportsRanges && total >= MIN_SIZE_FOR_SEGMENTATION
            val threadCount = if (useMultiThread) {
                when {
                    total >= 25L * 1024L * 1024L -> MAX_SEGMENTS_PER_FILE
                    total >= 4L * 1024L * 1024L -> 4
                    else -> 3
                }
            } else {
                1
            }

            itemsMap[id] = initial.copy(
                totalBytes = total,
                threadsUsed = threadCount,
                status = Status.DOWNLOADING
            )
            notifyListeners()

            val downloadedCounter = AtomicLong(0L)
            val progressStop = AtomicBoolean(false)

            val monitorThread = Thread {
                var lastBytes = 0L
                var lastTime = System.currentTimeMillis()
                while (!progressStop.get()) {
                    try {
                        Thread.sleep(280L)
                    } catch (_: InterruptedException) {
                        break
                    }
                    val now = System.currentTimeMillis()
                    val curBytes = downloadedCounter.get()
                    val dt = (now - lastTime).coerceAtLeast(1L)
                    val speed = ((curBytes - lastBytes).coerceAtLeast(0L) * 1000L) / dt
                    lastBytes = curBytes
                    lastTime = now

                    val cur = itemsMap[id]
                    if (cur != null && cur.status == Status.DOWNLOADING) {
                        itemsMap[id] = cur.copy(
                            downloadedBytes = curBytes,
                            speedBytesPerSec = speed
                        )
                        notifyListeners()
                    }
                }
            }
            monitorThread.start()

            try {
                if (useMultiThread) {
                    RandomAccessFile(tempFile, "rw").use { raf ->
                        raf.setLength(total)
                    }
                    val chunkSize = total / threadCount
                    val futures = mutableListOf<Future<*>>()
                    val segError = AtomicBoolean(false)

                    for (partIdx in 0 until threadCount) {
                        val start = partIdx * chunkSize
                        val end = if (partIdx == threadCount - 1) total - 1 else (start + chunkSize - 1)
                        futures.add(segmentExecutor.submit {
                            try {
                                downloadRangeSegment(
                                    url = probe.finalUrl,
                                    userAgent = initial.userAgent,
                                    destFile = tempFile,
                                    startByte = start,
                                    endByte = end,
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
                    if (segError.get() && !control.paused.get() && !control.canceled.get()) {
                        throw RuntimeException("Parallel segment transfer failed")
                    }
                } else {
                    downloadSingleStream(
                        url = probe.finalUrl,
                        userAgent = initial.userAgent,
                        destFile = tempFile,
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
                return
            }
            if (control.paused.get()) {
                val cur = itemsMap[id] ?: return
                itemsMap[id] = cur.copy(status = Status.PAUSED, speedBytesPerSec = 0L)
                persist(context)
                notifyListeners()
                return
            }

            val savedUri = saveTempToDownloads(context, tempFile, initial.fileName, initial.mimeType)
            tempFile.delete()

            val finalSize = total.takeIf { it > 0L } ?: downloadedCounter.get()
            val cur = itemsMap[id] ?: initial
            itemsMap[id] = cur.copy(
                totalBytes = finalSize,
                downloadedBytes = finalSize,
                speedBytesPerSec = 0L,
                status = Status.COMPLETED,
                contentUri = savedUri.toString()
            )
            persist(context)
            notifyListeners()
        } catch (e: Exception) {
            if (control.canceled.get() || control.paused.get()) return
            val cur = itemsMap[id] ?: initial
            itemsMap[id] = cur.copy(
                status = Status.FAILED,
                speedBytesPerSec = 0L,
                errorMessage = e.message ?: "Download error"
            )
            persist(context)
            notifyListeners()
        } finally {
            controlsMap.remove(id)
        }
    }

    private fun downloadRangeSegment(
        url: String,
        userAgent: String,
        destFile: File,
        startByte: Long,
        endByte: Long,
        counter: AtomicLong,
        control: ActiveControl
    ) {
        val conn = openConnection(url, userAgent, "bytes=$startByte-$endByte")
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw RuntimeException("HTTP $code")
            }
            val buffer = ByteArray(BUFFER_SIZE)
            RandomAccessFile(destFile, "rw").use { raf ->
                raf.seek(startByte)
                conn.inputStream.use { input ->
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        if (control.canceled.get() || control.paused.get()) return
                        raf.write(buffer, 0, read)
                        counter.addAndGet(read.toLong())
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadSingleStream(
        url: String,
        userAgent: String,
        destFile: File,
        counter: AtomicLong,
        control: ActiveControl
    ) {
        val conn = openConnection(url, userAgent, null)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw RuntimeException("HTTP $code")
            }
            val buffer = ByteArray(BUFFER_SIZE)
            FileOutputStream(destFile, false).use { out ->
                conn.inputStream.use { input ->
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

    private fun saveTempToDownloads(
        context: Context,
        tempFile: File,
        fileName: String,
        mimeType: String
    ): Uri {
        val safeName = fileName.ifBlank { "download_${System.currentTimeMillis()}" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw RuntimeException("MediaStore insert failed")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(tempFile).use { input ->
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
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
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
            FileInputStream(tempFile).use { input ->
                FileOutputStream(target).use { out ->
                    input.copyTo(out, BUFFER_SIZE)
                }
            }
            return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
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
                        itemsMap[id] = DownloadItem(
                            id = id,
                            url = url,
                            fileName = name,
                            mimeType = obj.optString("mime", "application/octet-stream"),
                            userAgent = obj.optString("ua", ""),
                            totalBytes = obj.optLong("total", -1L),
                            downloadedBytes = obj.optLong("downloaded", 0L),
                            threadsUsed = obj.optInt("threads", 1),
                            status = parsedStatus,
                            contentUri = obj.optString("uri", ""),
                            createdAt = obj.optLong("ts", System.currentTimeMillis())
                        )
                    }
                } catch (_: Exception) {
                    // Ignore malformed history.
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
            .take(30)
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
