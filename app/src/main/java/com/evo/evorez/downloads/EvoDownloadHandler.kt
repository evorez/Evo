package com.evo.evorez.downloads

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebView
import android.widget.Toast
import com.evo.evorez.FastDownloadEngine
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

object EvoDownloadHandler {

    private const val BLOB_CHUNK_BYTES = 512 * 1024 // 512KB binary -> ~683KB Base64 (safe under 1MB Binder limit)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newCachedThreadPool()

    fun attachBlobBridge(
        context: Context,
        webView: WebView,
        onDownloadStarted: (downloadId: String?, fileName: String) -> Unit
    ): BlobDownloadBridge {
        val bridge = BlobDownloadBridge(context.applicationContext, onDownloadStarted)
        webView.addJavascriptInterface(bridge, "__evoBlobBridge")
        return bridge
    }

    fun handleDownload(
        context: Context,
        webView: WebView?,
        url: String?,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        onDownloadStarted: (downloadId: String?, fileName: String) -> Unit
    ) {
        val rawUrl = url?.trim().orEmpty()
        if (rawUrl.isEmpty()) return

        val resolvedMime = normalizeMimeType(rawUrl, mimeType)
        val fileName = resolveFileName(rawUrl, contentDisposition, resolvedMime)

        when {
            rawUrl.startsWith("blob:", ignoreCase = true) -> {
                if (webView == null) {
                    showToast(context, "Unable to capture blob stream")
                    return
                }
                injectBlobStreamScript(webView, rawUrl, fileName, resolvedMime)
            }
            rawUrl.startsWith("data:", ignoreCase = true) -> {
                handleDataUriDownload(context.applicationContext, rawUrl, fileName, resolvedMime, onDownloadStarted)
            }
            rawUrl.startsWith("tg:", ignoreCase = true) ||
                rawUrl.startsWith("intent:", ignoreCase = true) -> {
                handleExternalScheme(context, webView, rawUrl)
            }
            rawUrl.startsWith("http://", ignoreCase = true) ||
                rawUrl.startsWith("https://", ignoreCase = true) -> {
                val ua = userAgent?.takeIf { it.isNotBlank() } ?: "Mozilla/5.0"
                try {
                    val item = FastDownloadEngine.enqueue(
                        context = context,
                        url = rawUrl,
                        fileName = fileName,
                        mimeType = resolvedMime,
                        userAgent = ua
                    )
                    onDownloadStarted(item.id, item.fileName)
                } catch (_: Exception) {
                    enqueueSystemDownloadManager(context, rawUrl, ua, fileName, resolvedMime, onDownloadStarted)
                }
            }
            else -> {
                handleExternalScheme(context, webView, rawUrl)
            }
        }
    }

    private fun enqueueSystemDownloadManager(
        context: Context,
        url: String,
        userAgent: String,
        fileName: String,
        mimeType: String,
        onDownloadStarted: (downloadId: String?, fileName: String) -> Unit
    ) {
        try {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                setTitle(fileName)
                addRequestHeader("User-Agent", userAgent)
                CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let { cookies ->
                    addRequestHeader("Cookie", cookies)
                }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Evo/$fileName")
            }
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            onDownloadStarted(null, fileName)
        } catch (_: Exception) {
            showToast(context, "Download failed")
        }
    }

    private fun handleExternalScheme(context: Context, webView: WebView?, rawUrl: String) {
        try {
            val intent = if (rawUrl.startsWith("intent:", ignoreCase = true)) {
                Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl))
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            try {
                val parsed = Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME)
                val fallback = parsed.getStringExtra("browser_fallback_url")
                if (!fallback.isNullOrBlank() && webView != null) {
                    mainHandler.post { webView.loadUrl(fallback) }
                    return
                }
            } catch (_: Exception) {
            }
            showToast(context, "No installed app can open this link")
        } catch (_: Exception) {
            showToast(context, "Unable to open external link")
        }
    }

    private fun handleDataUriDownload(
        appContext: Context,
        dataUri: String,
        fallbackName: String,
        fallbackMime: String,
        onDownloadStarted: (downloadId: String?, fileName: String) -> Unit
    ) {
        ioExecutor.execute {
            var tempFile: File? = null
            var downloadId: String? = null
            try {
                val commaIdx = dataUri.indexOf(',')
                if (commaIdx <= 5) {
                    showToast(appContext, "Invalid data URL")
                    return@execute
                }
                val header = dataUri.substring(5, commaIdx)
                val payload = dataUri.substring(commaIdx + 1)
                val isBase64 = header.contains(";base64", ignoreCase = true)
                val parsedMime = header.substringBefore(';').trim().takeIf { it.contains('/') } ?: fallbackMime
                val finalName = ensureExtension(fallbackName, parsedMime)

                val bytes = if (isBase64) {
                    Base64.decode(payload.replace("\\s".toRegex(), ""), Base64.DEFAULT)
                } else {
                    URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
                }

                val item = FastDownloadEngine.beginExternalDownload(
                    context = appContext,
                    url = dataUri.take(256),
                    fileName = finalName,
                    mimeType = parsedMime,
                    totalBytes = bytes.size.toLong(),
                    userAgent = "Evo-DataUri"
                )
                downloadId = item.id
                mainHandler.post { onDownloadStarted(item.id, finalName) }

                val dir = File(appContext.cacheDir, "blob_dl").apply { mkdirs() }
                tempFile = File(dir, "${item.id}.part")
                FileOutputStream(tempFile).use { it.write(bytes) }
                FastDownloadEngine.completeExternalDownload(appContext, item.id, tempFile)
                showToast(appContext, "Saved $finalName to Downloads/Evo")
            } catch (e: Exception) {
                downloadId?.let {
                    FastDownloadEngine.failExternalDownload(appContext, it, e.message ?: "Data decode failed")
                }
                showToast(appContext, "Failed to save data download")
            } finally {
                tempFile?.delete()
            }
        }
    }

    private fun injectBlobStreamScript(
        webView: WebView,
        blobUrl: String,
        fileName: String,
        mimeType: String
    ) {
        val streamId = UUID.randomUUID().toString()
        val js = """
            (function() {
                var bridge = window.__evoBlobBridge;
                if (!bridge) return;
                var blobUrl = ${JSONObject.quote(blobUrl)};
                var streamId = ${JSONObject.quote(streamId)};
                var initialName = ${JSONObject.quote(fileName)};
                var initialMime = ${JSONObject.quote(mimeType)};
                var CHUNK = $BLOB_CHUNK_BYTES;

                function readBlobChunk(slice) {
                    return new Promise(function(resolve, reject) {
                        var reader = new FileReader();
                        reader.onloadend = function() {
                            if (reader.error) { reject(reader.error); return; }
                            var res = reader.result || '';
                            var idx = res.indexOf(',');
                            resolve(idx >= 0 ? res.slice(idx + 1) : res);
                        };
                        reader.onerror = function() { reject(reader.error || new Error('FileReader error')); };
                        reader.readAsDataURL(slice);
                    });
                }

                function fetchBlob(url) {
                    return fetch(url).then(function(r) {
                        if (!r.ok) throw new Error('HTTP ' + r.status);
                        return r.blob();
                    }).catch(function() {
                        return new Promise(function(resolve, reject) {
                            var xhr = new XMLHttpRequest();
                            xhr.open('GET', url, true);
                            xhr.responseType = 'blob';
                            xhr.onload = function() {
                                if (xhr.response) resolve(xhr.response);
                                else reject(new Error('XHR blob empty'));
                            };
                            xhr.onerror = function() { reject(new Error('XHR blob error')); };
                            xhr.send();
                        });
                    });
                }

                fetchBlob(blobUrl).then(async function(blob) {
                    var total = blob.size || 0;
                    var mime = (blob.type && blob.type.length > 0) ? blob.type : initialMime;
                    if (!bridge.beginBlobDownload(streamId, initialName, mime, total)) return;
                    var offset = 0;
                    while (offset < total) {
                        var end = Math.min(offset + CHUNK, total);
                        var b64 = await readBlobChunk(blob.slice(offset, end));
                        if (!bridge.appendBlobChunk(streamId, b64)) {
                            throw new Error('Chunk write aborted');
                        }
                        offset = end;
                    }
                    bridge.finishBlobDownload(streamId);
                }).catch(function(err) {
                    bridge.failBlobDownload(streamId, String(err && err.message ? err.message : err));
                });
            })();
        """.trimIndent()

        mainHandler.post {
            webView.evaluateJavascript(js, null)
        }
    }

    private fun normalizeMimeType(url: String, mimeType: String?): String {
        val cleaned = mimeType?.substringBefore(';')?.trim()
        if (!cleaned.isNullOrBlank() && !cleaned.equals("application/unknown", ignoreCase = true)) {
            return cleaned
        }
        if (url.startsWith("data:", ignoreCase = true)) {
            val headerMime = url.substringAfter("data:", "").substringBefore(',').substringBefore(';').trim()
            if (headerMime.contains('/')) return headerMime
        }
        return "application/octet-stream"
    }

    private fun resolveFileName(url: String, contentDisposition: String?, mimeType: String): String {
        val guessed = if (url.startsWith("blob:", ignoreCase = true) || url.startsWith("data:", ignoreCase = true)) {
            val dispName = parseContentDispositionFileName(contentDisposition)
            dispName ?: "download_${System.currentTimeMillis()}"
        } else {
            URLUtil.guessFileName(url, contentDisposition, mimeType)
        }
        return ensureExtension(guessed, mimeType)
    }

    private fun parseContentDispositionFileName(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null
        val utf8Match = Regex("""filename\*\s*=\s*(?:UTF-8''|utf-8'')?([^;]+)""").find(disposition)
        if (utf8Match != null) {
            return try {
                URLDecoder.decode(utf8Match.groupValues[1].trim().trim('"'), "UTF-8")
                    .substringAfterLast('/')
                    .takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            }
        }
        val plainMatch = Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE).find(disposition)
        return plainMatch?.groupValues?.getOrNull(1)?.trim()?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    private fun ensureExtension(name: String, mimeType: String): String {
        val safe = name.replace(Regex("""[\\/:*?"<>|]"""), "_").ifBlank { "download_${System.currentTimeMillis()}" }
        val ext = safe.substringAfterLast('.', "")
        if (ext.isNotEmpty() && ext.length <= 6 && !ext.equals("bin", ignoreCase = true)) {
            return safe
        }
        val mapped = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType.lowercase(Locale.US))
        return if (!mapped.isNullOrBlank()) {
            val base = if (ext.equals("bin", ignoreCase = true)) safe.substringBeforeLast('.') else safe
            "$base.$mapped"
        } else {
            safe
        }
    }

    private fun showToast(context: Context, msg: String) {
        mainHandler.post {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    class BlobDownloadBridge(
        private val appContext: Context,
        private val onDownloadStarted: (downloadId: String?, fileName: String) -> Unit
    ) {
        private class StreamSession(
            val downloadId: String,
            val fileName: String,
            val totalBytes: Long,
            val tempFile: File,
            val out: BufferedOutputStream,
            var writtenBytes: Long = 0L,
            var lastProgressNotifyMs: Long = 0L
        )

        private val sessions = ConcurrentHashMap<String, StreamSession>()

        @JavascriptInterface
        fun beginBlobDownload(streamId: String, fileName: String, mimeType: String, totalBytes: Long): Boolean {
            return try {
                val safeMime = mimeType.substringBefore(';').trim().ifBlank { "application/octet-stream" }
                val finalName = ensureExtension(fileName, safeMime)
                val item = FastDownloadEngine.beginExternalDownload(
                    context = appContext,
                    url = "blob://telegram-stream/$streamId",
                    fileName = finalName,
                    mimeType = safeMime,
                    totalBytes = totalBytes,
                    userAgent = "Evo-Blob"
                )
                val dir = File(appContext.cacheDir, "blob_dl").apply { mkdirs() }
                val tempFile = File(dir, "${item.id}.part")
                val out = BufferedOutputStream(FileOutputStream(tempFile), 64 * 1024)
                sessions[streamId] = StreamSession(
                    downloadId = item.id,
                    fileName = finalName,
                    totalBytes = totalBytes,
                    tempFile = tempFile,
                    out = out
                )
                mainHandler.post { onDownloadStarted(item.id, finalName) }
                true
            } catch (_: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun appendBlobChunk(streamId: String, base64Chunk: String): Boolean {
            val session = sessions[streamId] ?: return false
            return synchronized(session) {
                try {
                    val decoded = Base64.decode(base64Chunk, Base64.DEFAULT)
                    session.out.write(decoded)
                    session.writtenBytes += decoded.size
                    val now = System.currentTimeMillis()
                    if (now - session.lastProgressNotifyMs >= 250L) {
                        session.lastProgressNotifyMs = now
                        FastDownloadEngine.updateExternalDownloadProgress(
                            context = appContext,
                            id = session.downloadId,
                            downloadedBytes = session.writtenBytes,
                            totalBytes = session.totalBytes
                        )
                    }
                    true
                } catch (_: Exception) {
                    false
                }
            }
        }

        @JavascriptInterface
        fun finishBlobDownload(streamId: String) {
            val session = sessions.remove(streamId) ?: return
            ioExecutor.execute {
                synchronized(session) {
                    try {
                        session.out.flush()
                        session.out.close()
                        FastDownloadEngine.completeExternalDownload(appContext, session.downloadId, session.tempFile)
                        showToast(appContext, "Saved ${session.fileName} to Downloads/Evo")
                    } catch (e: Exception) {
                        FastDownloadEngine.failExternalDownload(
                            appContext,
                            session.downloadId,
                            e.message ?: "Blob save failed"
                        )
                        showToast(appContext, "Failed to save ${session.fileName}")
                    } finally {
                        session.tempFile.delete()
                    }
                }
            }
        }

        @JavascriptInterface
        fun failBlobDownload(streamId: String, error: String?) {
            val session = sessions.remove(streamId) ?: return
            ioExecutor.execute {
                synchronized(session) {
                    try {
                        session.out.close()
                    } catch (_: Exception) {
                    }
                    session.tempFile.delete()
                    FastDownloadEngine.failExternalDownload(
                        appContext,
                        session.downloadId,
                        error?.takeIf { it.isNotBlank() } ?: "Blob download failed"
                    )
                    showToast(appContext, "Download failed")
                }
            }
        }
    }
}
