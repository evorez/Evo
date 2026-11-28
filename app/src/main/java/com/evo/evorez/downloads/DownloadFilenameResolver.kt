package com.evo.evorez.downloads

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import com.evo.evorez.FastDownloadEngine
import java.io.File
import java.io.FileInputStream
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.Locale

object DownloadFilenameResolver {

    data class DuplicateMatch(
        val fileName: String,
        val contentUri: String,
        val mimeType: String,
        val downloadId: String?,
        val isActiveInFlight: Boolean
    )

    private val GENERIC_STEMS = setOf("download", "downloadfile", "file", "index", "get", "attachment")
    private val SERVER_SCRIPT_EXTENSIONS = setOf(
        "php", "asp", "aspx", "jsp", "jspx", "cgi", "pl", "py", "do", "action", "cfm", "html", "htm"
    )
    private val EXT_REGEX = Regex("^[A-Za-z0-9]{1,12}$")

    fun isServerScriptExtension(ext: String?): Boolean {
        val norm = ext?.trim()?.lowercase(Locale.US) ?: return false
        return norm in SERVER_SCRIPT_EXTENSIONS
    }

    fun normalizeMimeType(url: String, mimeType: String?): String {
        val cleaned = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US)
        if (!cleaned.isNullOrBlank() && cleaned != "application/unknown" && cleaned != "*/*") {
            return cleaned
        }
        if (url.startsWith("data:", ignoreCase = true)) {
            val headerMime = url.substringAfter("data:", "")
                .substringBefore(',')
                .substringBefore(';')
                .trim()
                .lowercase(Locale.US)
            if (headerMime.contains('/')) return headerMime
        }
        return "application/octet-stream"
    }

    fun parseContentDispositionFileName(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null

        // 1. RFC 5987 filename*=charset'lang'value (takes precedence over filename=)
        val extMatch = Regex(
            """filename\*\s*=\s*"?([^"';]+)'([^"';]*)'([^";]+)"?""",
            RegexOption.IGNORE_CASE
        ).find(disposition)
        if (extMatch != null) {
            val charsetName = extMatch.groupValues[1].trim().ifBlank { "UTF-8" }
            val encodedValue = extMatch.groupValues[3].trim()
            val decoded = try {
                val cs = try {
                    Charset.forName(charsetName)
                } catch (_: Exception) {
                    Charsets.UTF_8
                }
                URLDecoder.decode(encodedValue, cs.name())
            } catch (_: Exception) {
                encodedValue
            }
            val clean = sanitizeRawCandidate(decoded)
            if (!clean.isNullOrBlank()) return clean
        }

        // Also support non-standard filename*=UTF-8''value without matching quotes
        val simpleExtMatch = Regex(
            """filename\*\s*=\s*(?:[A-Za-z0-9\-_]+'')?([^;]+)""",
            RegexOption.IGNORE_CASE
        ).find(disposition)
        if (simpleExtMatch != null) {
            val rawVal = simpleExtMatch.groupValues[1].trim().trim('"')
            val decoded = try {
                URLDecoder.decode(rawVal, "UTF-8")
            } catch (_: Exception) {
                rawVal
            }
            val clean = sanitizeRawCandidate(decoded)
            if (!clean.isNullOrBlank()) return clean
        }

        // 2. Quoted filename="..."
        val quotedMatch = Regex("""filename\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE).find(disposition)
        if (quotedMatch != null) {
            val clean = sanitizeRawCandidate(quotedMatch.groupValues[1])
            if (!clean.isNullOrBlank()) return clean
        }

        // 3. Unquoted filename=...
        val unquotedMatch = Regex("""filename\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE).find(disposition)
        if (unquotedMatch != null) {
            val clean = sanitizeRawCandidate(unquotedMatch.groupValues[1].trim().trim('"'))
            if (!clean.isNullOrBlank()) return clean
        }

        return null
    }

    fun extractUrlPathFileName(url: String): String? {
        if (url.startsWith("blob:", ignoreCase = true) || url.startsWith("data:", ignoreCase = true)) {
            return null
        }
        return try {
            val uri = Uri.parse(url)
            val segments = uri.pathSegments
            val last = segments?.lastOrNull()?.takeIf { it.isNotBlank() } ?: return null
            val decoded = try {
                URLDecoder.decode(last, "UTF-8")
            } catch (_: Exception) {
                last
            }
            val clean = sanitizeRawCandidate(decoded) ?: return null
            val stem = clean.substringBeforeLast('.', clean).lowercase(Locale.US)
            val ext = clean.substringAfterLast('.', "")
            if (ext.isBlank() && stem in GENERIC_STEMS) {
                null
            } else {
                clean
            }
        } catch (_: Exception) {
            null
        }
    }

    fun resolveFileName(url: String, contentDisposition: String?, mimeType: String?): String {
        val normMime = normalizeMimeType(url, mimeType)
        val dispName = parseContentDispositionFileName(contentDisposition)
        if (!dispName.isNullOrBlank()) {
            return ensureNonBinExtension(dispName, normMime, magicBytes = null, fromContentDisposition = true)
        }

        val urlName = extractUrlPathFileName(url)
        if (!urlName.isNullOrBlank()) {
            return ensureNonBinExtension(urlName, normMime, magicBytes = null, fromContentDisposition = false)
        }

        val extFromMime = mapMimeToSafeExtension(normMime)
        val stem = "download_${System.currentTimeMillis()}"
        return if (!extFromMime.isNullOrBlank()) "$stem.$extFromMime" else stem
    }

    fun refineFileName(
        currentName: String,
        finalUrl: String?,
        contentDisposition: String?,
        contentType: String?,
        magicBytes: ByteArray? = null
    ): String {
        val normMime = normalizeMimeType(finalUrl.orEmpty(), contentType)
        val dispName = parseContentDispositionFileName(contentDisposition)
        if (!dispName.isNullOrBlank()) {
            return ensureNonBinExtension(dispName, normMime, magicBytes, fromContentDisposition = true)
        }

        val currentSafe = sanitizeFileName(currentName)
        val currentExt = extractValidExtension(currentSafe)
        val currentIsGeneric = currentSafe.startsWith("download_", ignoreCase = true) ||
            currentSafe.substringBeforeLast('.', currentSafe).lowercase(Locale.US) in GENERIC_STEMS ||
            isServerScriptExtension(currentExt)

        if ((currentExt == null || currentIsGeneric) && !finalUrl.isNullOrBlank()) {
            val finalUrlName = extractUrlPathFileName(finalUrl)
            if (!finalUrlName.isNullOrBlank()) {
                return ensureNonBinExtension(finalUrlName, normMime, magicBytes, fromContentDisposition = false)
            }
        }
        return ensureNonBinExtension(currentSafe, normMime, magicBytes, fromContentDisposition = false)
    }

    fun ensureNonBinExtension(
        name: String,
        mimeType: String,
        magicBytes: ByteArray? = null,
        fromContentDisposition: Boolean = false
    ): String {
        val sanitized = sanitizeFileName(name)
        if (fromContentDisposition) {
            return sanitized
        }

        val rawExt = sanitized.substringAfterLast('.', "")
        val hasBinExt = rawExt.equals("bin", ignoreCase = true)
        val validExt = extractValidExtension(sanitized)
        val isScriptExt = isServerScriptExtension(validExt)

        if (validExt != null && !hasBinExt && !isScriptExt) {
            return sanitized
        }

        val base = if (hasBinExt || isScriptExt) {
            sanitized.substringBeforeLast('.').ifBlank { "download_${System.currentTimeMillis()}" }
        } else {
            sanitized
        }

        val magicExt = sniffExtensionFromBytes(magicBytes, mimeType)
        if (!magicExt.isNullOrBlank()) {
            return "$base.$magicExt"
        }

        val mimeExt = mapMimeToSafeExtension(mimeType)
        if (!mimeExt.isNullOrBlank() && (!isScriptExt || !isServerScriptExtension(mimeExt))) {
            return "$base.$mimeExt"
        }

        // If a server-script extension had no better MIME/magic match, keep the original name.
        if (isScriptExt) {
            return sanitized
        }

        // Otherwise return base without forcing .bin onto unknown payloads.
        return base
    }

    fun mapMimeToSafeExtension(mimeType: String?): String? {
        val norm = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US) ?: return null
        if (norm.isBlank() ||
            norm == "application/octet-stream" ||
            norm == "application/unknown" ||
            norm == "binary/octet-stream"
        ) {
            return null
        }
        val mapped = when (norm) {
            "application/vnd.android.package-archive" -> "apk"
            "application/x-bittorrent" -> "torrent"
            "application/pdf" -> "pdf"
            "application/zip", "application/x-zip-compressed" -> "zip"
            "application/x-rar-compressed", "application/vnd.rar" -> "rar"
            "application/x-7z-compressed" -> "7z"
            "application/gzip", "application/x-gzip" -> "gz"
            "image/webp" -> "webp"
            "video/mp4" -> "mp4"
            "video/x-matroska" -> "mkv"
            "audio/mpeg" -> "mp3"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(norm)
        }
        return mapped?.takeIf { !it.equals("bin", ignoreCase = true) }
    }

    fun sniffExtensionFromFile(file: File, mimeType: String? = null): String? {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        return try {
            val buf = ByteArray(64)
            val read = FileInputStream(file).use { it.read(buf) }
            if (read <= 0) null else sniffExtensionFromBytes(buf.copyOf(read), mimeType)
        } catch (_: Exception) {
            null
        }
    }

    fun sniffExtensionFromBytes(bytes: ByteArray?, mimeType: String? = null): String? {
        if (bytes == null || bytes.size < 4) return null
        fun matchAscii(offset: Int, text: String): Boolean {
            if (bytes.size < offset + text.length) return false
            for (i in text.indices) {
                if (bytes[offset + i] != text[i].code.toByte()) return false
            }
            return true
        }

        return when {
            matchAscii(0, "%PDF-") -> "pdf"
            bytes.size >= 8 &&
                bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> "png"
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "jpg"
            matchAscii(0, "GIF87a") || matchAscii(0, "GIF89a") -> "gif"
            bytes.size >= 12 && matchAscii(0, "RIFF") && matchAscii(8, "WEBP") -> "webp"
            bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte()) -> {
                if (mimeType?.contains("android.package-archive", ignoreCase = true) == true) "apk" else "zip"
            }
            bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte() && bytes[2] == 0x08.toByte() -> "gz"
            matchAscii(0, "Rar!") -> "rar"
            bytes.size >= 6 && bytes[0] == 0x37.toByte() && bytes[1] == 0x7A.toByte() &&
                bytes[2] == 0xBC.toByte() && bytes[3] == 0xAF.toByte() -> "7z"
            bytes.size >= 12 && matchAscii(4, "ftyp") -> {
                if (matchAscii(8, "qt  ")) "mov" else "mp4"
            }
            bytes[0] == 0x1A.toByte() && bytes[1] == 0x45.toByte() &&
                bytes[2] == 0xDF.toByte() && bytes[3] == 0xA3.toByte() -> {
                if (mimeType?.contains("webm", ignoreCase = true) == true) "webm" else "mkv"
            }
            matchAscii(0, "ID3") ||
                (bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xE0) == 0xE0) -> "mp3"
            matchAscii(0, "OggS") -> "ogg"
            matchAscii(0, "fLaC") -> "flac"
            else -> null
        }
    }

    fun sanitizeFileName(raw: String): String {
        val candidate = sanitizeRawCandidate(raw) ?: "download_${System.currentTimeMillis()}"
        if (candidate.length <= 120) return candidate
        val ext = extractValidExtension(candidate)
        return if (ext != null && ext.length + 2 < 120) {
            val stemMax = 120 - ext.length - 1
            val stem = candidate.substringBeforeLast('.').take(stemMax).trimEnd('.')
            "$stem.$ext"
        } else {
            candidate.take(120)
        }
    }

    private fun sanitizeRawCandidate(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var s = raw
            .replace('\\', '/')
            .substringAfterLast('/')
            .trim()
        val sb = StringBuilder(s.length)
        for (ch in s) {
            val code = ch.code
            if (code < 0x20 || code == 0x7F) continue
            if (ch in charArrayOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')) {
                sb.append('_')
            } else {
                sb.append(ch)
            }
        }
        s = sb.toString().trim()
        while (s.contains("..")) {
            s = s.replace("..", ".")
        }
        s = s.trimStart('.').trim()
        if (s.isEmpty() || s == "." || s == "..") return null
        return s
    }

    private fun extractValidExtension(fileName: String): String? {
        val dotIdx = fileName.lastIndexOf('.')
        if (dotIdx <= 0 || dotIdx >= fileName.length - 1) return null
        val ext = fileName.substring(dotIdx + 1)
        return ext.takeIf { EXT_REGEX.matches(it) }
    }

    fun findDuplicateCandidate(
        context: Context,
        fileName: String,
        activeItems: Collection<FastDownloadEngine.DownloadItem>,
        completedItems: Collection<FastDownloadEngine.DownloadItem>
    ): DuplicateMatch? {
        val target = sanitizeFileName(fileName)

        // 1. In-flight download with same filename
        val inFlight = activeItems.firstOrNull { item ->
            item.fileName.equals(target, ignoreCase = true) &&
                (item.status == FastDownloadEngine.Status.PROBING ||
                    item.status == FastDownloadEngine.Status.QUEUED ||
                    item.status == FastDownloadEngine.Status.DOWNLOADING)
        }
        if (inFlight != null) {
            return DuplicateMatch(
                fileName = inFlight.fileName,
                contentUri = inFlight.contentUri,
                mimeType = inFlight.mimeType,
                downloadId = inFlight.id,
                isActiveInFlight = true
            )
        }

        // 2. Completed record in DB/history whose file ACTUALLY still exists on disk
        val dbMatch = completedItems.firstOrNull { item ->
            item.status == FastDownloadEngine.Status.COMPLETED &&
                item.fileName.equals(target, ignoreCase = true)
        }
        if (dbMatch != null && isContentUriReadable(context, dbMatch.contentUri)) {
            return DuplicateMatch(
                fileName = dbMatch.fileName,
                contentUri = dbMatch.contentUri,
                mimeType = dbMatch.mimeType,
                downloadId = dbMatch.id,
                isActiveInFlight = false
            )
        }

        // 3. Direct disk/MediaStore check by filename (handles files outside Evo history or pre-existing files)
        val diskUri = findExistingFileUriOnDisk(context, target)
        if (diskUri != null) {
            return DuplicateMatch(
                fileName = target,
                contentUri = diskUri.toString(),
                mimeType = dbMatch?.mimeType ?: "application/octet-stream",
                downloadId = dbMatch?.id,
                isActiveInFlight = false
            )
        }

        return null
    }

    fun buildNextAvailableFileName(
        context: Context,
        baseName: String,
        activeItems: Collection<FastDownloadEngine.DownloadItem>,
        completedItems: Collection<FastDownloadEngine.DownloadItem>
    ): String {
        val clean = sanitizeFileName(baseName)
        val ext = extractValidExtension(clean)
        val stem = if (ext != null) clean.substringBeforeLast('.') else clean

        for (index in 1..999) {
            val candidate = if (ext != null) "$stem ($index).$ext" else "$stem ($index)"
            val dup = findDuplicateCandidate(context, candidate, activeItems, completedItems)
            if (dup == null) return candidate
        }
        val ts = System.currentTimeMillis()
        return if (ext != null) "$stem ($ts).$ext" else "$stem ($ts)"
    }

    private fun isContentUriReadable(context: Context, uriString: String): Boolean {
        if (uriString.isBlank()) return false
        return try {
            val uri = Uri.parse(uriString)
            when (uri.scheme?.lowercase(Locale.US)) {
                "file" -> uri.path?.let { File(it).let { f -> f.exists() && f.isFile } } == true
                "content" -> {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } == true
                }
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun findExistingFileUriOnDisk(context: Context, fileName: String): Uri? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(MediaStore.Downloads._ID)
            val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.IS_PENDING} = 0"
            try {
                context.contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    arrayOf(fileName),
                    "${MediaStore.Downloads.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val id = cursor.getLong(0)
                        val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                        if (isContentUriReadable(context, uri.toString())) {
                            return uri
                        }
                    }
                }
            } catch (_: Exception) {
            }
            return null
        }

        val hasLegacyStorage = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        val baseDir = if (hasLegacyStorage) {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        } else {
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        }
        val direct = File(baseDir, fileName)
        if (direct.exists() && direct.isFile) return Uri.fromFile(direct)
        val evoSub = File(File(baseDir, "Evo"), fileName)
        if (evoSub.exists() && evoSub.isFile) return Uri.fromFile(evoSub)
        return null
    }
}
