package com.evo.evorez.downloads
import com.evo.evorez.ui.EvoToast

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
import android.webkit.WebView
import android.widget.Toast
import com.evo.evorez.FastDownloadEngine
import com.evo.evorez.PrefsManager
import com.evo.evorez.R
import com.evo.evorez.net.SecureDnsEngine
import com.evo.evorez.profiles.ProfileManager
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

object EvoDownloadHandler {

    data class PendingDownloadRequest(
        val url: String,
        val fileName: String,
        val mimeType: String,
        val userAgent: String,
        val referer: String,
        val isIncognito: Boolean,
        val profileId: String,
        val cookieSnapshot: String
    )

    private const val BLOB_CHUNK_BYTES = 512 * 1024 // 512KB binary -> ~683KB Base64 (safe under 1MB Binder limit)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newCachedThreadPool()
    private val rememberedBlobNames = ConcurrentHashMap<String, String>()

    fun attachBlobBridge(
        context: Context,
        webView: WebView,
        isIncognitoProvider: () -> Boolean = { false },
        profileIdProvider: () -> String = { ProfileManager.getActiveProfileId(context) },
        onDownloadStarted: (downloadId: String?, fileName: String) -> Unit
    ): BlobDownloadBridge {
        val bridge = BlobDownloadBridge(context.applicationContext, isIncognitoProvider, profileIdProvider, onDownloadStarted)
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
        isIncognito: Boolean = false,
        profileId: String = ProfileManager.getActiveProfileId(context),
        onExternalScheme: ((rawUrl: String) -> Boolean)? = null,
        onDuplicatePrompt: ((DownloadFilenameResolver.DuplicateMatch, PendingDownloadRequest) -> Unit)? = null,
        onDownloadStarted: (downloadId: String?, fileName: String) -> Unit
    ) {
        val cleanProfileId = ProfileManager.sanitizeProfileId(profileId)
        val rawUrl = url?.trim().orEmpty()
        if (rawUrl.isEmpty()) return

        val resolvedMime = DownloadFilenameResolver.normalizeMimeType(rawUrl, mimeType)
        var fileName = DownloadFilenameResolver.resolveFileName(rawUrl, contentDisposition, resolvedMime)
        val referer = try {
            webView?.url.orEmpty()
        } catch (_: Exception) {
            ""
        }

        when {
            rawUrl.startsWith("blob:", ignoreCase = true) -> {
                if (webView == null) {
                    showToast(context, "Unable to capture blob stream")
                    return
                }
                val remembered = rememberedBlobNames.remove(rawUrl)
                if (!remembered.isNullOrBlank()) {
                    fileName = DownloadFilenameResolver.ensureNonBinExtension(remembered, resolvedMime)
                }
                injectBlobStreamScript(webView, rawUrl, fileName, resolvedMime)
            }
            rawUrl.startsWith("data:", ignoreCase = true) -> {
                handleDataUriDownload(
                    appContext = context.applicationContext,
                    dataUri = rawUrl,
                    fallbackName = fileName,
                    fallbackMime = resolvedMime,
                    isIncognito = isIncognito,
                    profileId = cleanProfileId,
                    onDownloadStarted = onDownloadStarted
                )
            }
            rawUrl.startsWith("tg:", ignoreCase = true) ||
                rawUrl.startsWith("intent:", ignoreCase = true) -> {
                if (onExternalScheme?.invoke(rawUrl) == true) return
                handleExternalScheme(context, webView, rawUrl)
            }
            rawUrl.startsWith("http://", ignoreCase = true) ||
                rawUrl.startsWith("https://", ignoreCase = true) -> {
                val ua = userAgent?.takeIf { it.isNotBlank() } ?: "Mozilla/5.0"
                val appContext = context.applicationContext
                val cookieSnapshot = try {
                    ProfileManager.getCookieManager(cleanProfileId).getCookie(rawUrl).orEmpty()
                } catch (_: Exception) {
                    ""
                }
                val urlPathName = DownloadFilenameResolver.extractUrlPathFileName(rawUrl)
                val urlPathExt = urlPathName?.substringAfterLast('.', "")
                val needsHeaderPeek = DownloadFilenameResolver.parseContentDispositionFileName(contentDisposition) == null &&
                    (urlPathName == null ||
                        DownloadFilenameResolver.isServerScriptExtension(urlPathExt) ||
                        resolvedMime == "application/octet-stream" ||
                        fileName.startsWith("download_", ignoreCase = true))

                ioExecutor.execute {
                    var finalName = fileName
                    var finalMime = resolvedMime
                    if (needsHeaderPeek) {
                        val peeked = peekHeadersForFilename(appContext, rawUrl, ua, referer, cookieSnapshot)
                        if (peeked != null) {
                            finalMime = DownloadFilenameResolver.normalizeMimeType(
                                peeked.finalUrl,
                                peeked.contentType.ifBlank { resolvedMime }
                            )
                            finalName = DownloadFilenameResolver.refineFileName(
                                currentName = fileName,
                                finalUrl = peeked.finalUrl,
                                contentDisposition = peeked.contentDisposition,
                                contentType = finalMime,
                                magicBytes = peeked.magicBytes
                            )
                        }
                    }

                    val request = PendingDownloadRequest(
                        url = rawUrl,
                        fileName = finalName,
                        mimeType = finalMime,
                        userAgent = ua,
                        referer = referer,
                        isIncognito = isIncognito,
                        profileId = cleanProfileId,
                        cookieSnapshot = cookieSnapshot
                    )
                    dispatchWithDuplicateCheck(appContext, request, onDuplicatePrompt, onDownloadStarted)
                }
            }
            else -> {
                if (onExternalScheme?.invoke(rawUrl) == true) return
                handleExternalScheme(context, webView, rawUrl)
            }
        }
    }

    fun enqueueConfirmed(
        context: Context,
        request: PendingDownloadRequest,
        overrideFileName: String? = null,
        onDownloadStarted: (downloadId: String?, fileName: String) -> Unit
    ) {
        val chosenName = overrideFileName?.takeIf { it.isNotBlank() } ?: request.fileName
        try {
            val item = FastDownloadEngine.enqueue(
                context = context,
                url = request.url,
                fileName = chosenName,
                mimeType = request.mimeType,
                userAgent = request.userAgent,
                referer = request.referer,
                isIncognito = request.isIncognito,
                profileId = request.profileId,
                cookieSnapshot = request.cookieSnapshot
            )
            mainHandler.post { onDownloadStarted(item.id, item.fileName) }
        } catch (_: Exception) {
            if (request.isIncognito) {
                showToast(context, context.getString(R.string.incognito_download_failed))
                return
            }
            mainHandler.post {
                enqueueSystemDownloadManager(
                    context = context,
                    url = request.url,
                    userAgent = request.userAgent,
                    fileName = chosenName,
                    mimeType = request.mimeType,
                    profileId = request.profileId,
                    onDownloadStarted = onDownloadStarted
                )
            }
        }
    }

    fun buildRenamedCandidate(context: Context, fileName: String): String {
        val items = FastDownloadEngine.getAllItems(context)
        return DownloadFilenameResolver.buildNextAvailableFileName(context, fileName, items, items)
    }

    private fun dispatchWithDuplicateCheck(
        appContext: Context,
        request: PendingDownloadRequest,
        onDuplicatePrompt: ((DownloadFilenameResolver.DuplicateMatch, PendingDownloadRequest) -> Unit)?,
        onDownloadStarted: (downloadId: String?, fileName: String) -> Unit
    ) {
        val prefs = PrefsManager(appContext)
        val items = FastDownloadEngine.getAllItems(appContext)
        val dup = DownloadFilenameResolver.findDuplicateCandidate(appContext, request.fileName, items, items)
        if (dup == null) {
            enqueueConfirmed(appContext, request, null, onDownloadStarted)
            return
        }

        when (prefs.downloadDuplicateAction) {
            PrefsManager.DuplicateDownloadAction.SKIP -> {
                showToast(appContext, "Skipped existing ${dup.fileName}")
            }
            PrefsManager.DuplicateDownloadAction.AUTO_RENAME -> {
                val unique = DownloadFilenameResolver.buildNextAvailableFileName(appContext, request.fileName, items, items)
                enqueueConfirmed(appContext, request, unique, onDownloadStarted)
            }
            PrefsManager.DuplicateDownloadAction.ASK -> {
                if (onDuplicatePrompt != null) {
                    mainHandler.post { onDuplicatePrompt(dup, request) }
                } else {
                    val unique = DownloadFilenameResolver.buildNextAvailableFileName(appContext, request.fileName, items, items)
                    enqueueConfirmed(appContext, request, unique, onDownloadStarted)
                }
            }
        }
    }

    private data class HeaderPeek(
        val finalUrl: String,
        val contentDisposition: String,
        val contentType: String,
        val magicBytes: ByteArray?
    )

    private fun peekHeadersForFilename(
        context: Context,
        url: String,
        userAgent: String,
        referer: String,
        cookieSnapshot: String
    ): HeaderPeek? {
        var currentUrl = url
        var redirects = 0
        while (redirects < 6) {
            var conn: HttpURLConnection? = null
            try {
                conn = SecureDnsEngine.openConnection(currentUrl, context).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 7_000
                    readTimeout = 7_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", userAgent)
                    setRequestProperty("Accept", "*/*")
                    setRequestProperty("Range", "bytes=0-63")
                    if (referer.isNotBlank()) setRequestProperty("Referer", referer)
                    if (cookieSnapshot.isNotBlank()) setRequestProperty("Cookie", cookieSnapshot)
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (loc.isNullOrBlank()) return null
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    redirects++
                    continue
                }
                val disp = conn.getHeaderField("Content-Disposition").orEmpty()
                val ctype = conn.getHeaderField("Content-Type").orEmpty()
                val magic = try {
                    val buf = ByteArray(64)
                    val read = conn.inputStream.use { it.read(buf) }
                    if (read > 0) buf.copyOf(read) else null
                } catch (_: Exception) {
                    null
                }
                return HeaderPeek(
                    finalUrl = conn.url.toString(),
                    contentDisposition = disp,
                    contentType = ctype,
                    magicBytes = magic
                )
            } catch (_: Exception) {
                return null
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun enqueueSystemDownloadManager(
        context: Context,
        url: String,
        userAgent: String,
        fileName: String,
        mimeType: String,
        profileId: String = ProfileManager.DEFAULT_PROFILE_ID,
        onDownloadStarted: (downloadId: String?, fileName: String) -> Unit
    ) {
        try {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                setTitle(fileName)
                addRequestHeader("User-Agent", userAgent)
                ProfileManager.getCookieManager(profileId).getCookie(url)?.takeIf { it.isNotBlank() }?.let { cookies ->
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
                Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                }
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                }
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            try {
                val parsed = Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME)
                val fallback = parsed.getStringExtra("browser_fallback_url")
                    ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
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
        isIncognito: Boolean,
        profileId: String,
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

                val bytes = if (isBase64) {
                    Base64.decode(payload.replace("\\s".toRegex(), ""), Base64.DEFAULT)
                } else {
                    URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
                }
                val finalName = DownloadFilenameResolver.ensureNonBinExtension(fallbackName, parsedMime, bytes)

                val item = FastDownloadEngine.beginExternalDownload(
                    context = appContext,
                    url = dataUri.take(256),
                    fileName = finalName,
                    mimeType = parsedMime,
                    totalBytes = bytes.size.toLong(),
                    userAgent = "Evo-DataUri",
                    isIncognito = isIncognito,
                    profileId = profileId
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

    private fun showToast(context: Context, msg: String) {
        mainHandler.post {
            EvoToast.show(context, msg, Toast.LENGTH_SHORT)
        }
    }

    class BlobDownloadBridge(
        private val appContext: Context,
        private val isIncognitoProvider: () -> Boolean,
        private val profileIdProvider: () -> String,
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
        fun rememberBlobFilename(blobUrl: String?, fileName: String?) {
            val u = blobUrl?.trim()?.takeIf { it.startsWith("blob:", ignoreCase = true) } ?: return
            val n = fileName?.trim()?.takeIf { it.isNotEmpty() } ?: return
            if (rememberedBlobNames.size > 64) {
                rememberedBlobNames.clear()
            }
            rememberedBlobNames[u] = n
        }

        @JavascriptInterface
        fun beginBlobDownload(streamId: String, fileName: String, mimeType: String, totalBytes: Long): Boolean {
            return try {
                val safeMime = mimeType.substringBefore(';').trim().ifBlank { "application/octet-stream" }
                val finalName = DownloadFilenameResolver.ensureNonBinExtension(fileName, safeMime)
                val item = FastDownloadEngine.beginExternalDownload(
                    context = appContext,
                    url = "blob://stream/$streamId",
                    fileName = finalName,
                    mimeType = safeMime,
                    totalBytes = totalBytes,
                    userAgent = "Evo-Blob",
                    isIncognito = isIncognitoProvider(),
                    profileId = profileIdProvider()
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
                        val completed = FastDownloadEngine.completeExternalDownload(
                            appContext,
                            session.downloadId,
                            session.tempFile
                        )
                        val savedName = completed?.fileName ?: session.fileName
                        showToast(appContext, "Saved $savedName to Downloads/Evo")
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
