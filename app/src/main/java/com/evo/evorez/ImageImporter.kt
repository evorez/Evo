package com.evo.evorez

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shared off-main-thread image importer for Start Page avatar (512px circle PNG)
 * and Start Page wallpaper (1440px max-edge JPEG/PNG).
 */
object ImageImporter {

    private const val AVATAR_MAX_EDGE = 512
    private const val WALLPAPER_MAX_EDGE = 1440
    private const val AVATAR_PREFIX = "home_profile_avatar"
    private const val WALLPAPER_PREFIX = "homepage_wallpaper"

    enum class FailureReason {
        UNSUPPORTED_FORMAT,
        TOO_LARGE,
        UNREADABLE_FILE,
        WRITE_FAILED
    }

    sealed class ImportResult {
        data class Success(val filePath: String, val version: Long) : ImportResult()
        data class Failure(
            val reason: FailureReason,
            val message: String,
            val error: Throwable? = null
        ) : ImportResult()
    }

    suspend fun importAvatar(
        context: Context,
        uri: Uri,
        previousPath: String? = null
    ): ImportResult = withContext(Dispatchers.IO + NonCancellable) {
        importInternal(
            context = context.applicationContext,
            uri = uri,
            maxEdge = AVATAR_MAX_EDGE,
            isAvatar = true,
            previousPath = previousPath
        )
    }

    suspend fun importWallpaper(
        context: Context,
        uri: Uri,
        previousPath: String? = null
    ): ImportResult = withContext(Dispatchers.IO + NonCancellable) {
        importInternal(
            context = context.applicationContext,
            uri = uri,
            maxEdge = WALLPAPER_MAX_EDGE,
            isAvatar = false,
            previousPath = previousPath
        )
    }

    fun deleteStoredAvatarFiles(context: Context, currentPath: String? = null) {
        deleteMatchingFiles(context.filesDir, AVATAR_PREFIX, currentPath)
    }

    fun deleteStoredWallpaperFiles(context: Context, currentPath: String? = null) {
        deleteMatchingFiles(context.filesDir, WALLPAPER_PREFIX, currentPath)
    }

    private fun deleteMatchingFiles(dir: File, prefix: String, extraPath: String?) {
        try {
            if (!extraPath.isNullOrBlank() && extraPath.startsWith("/")) {
                File(extraPath).delete()
            }
            dir.listFiles()?.forEach { f ->
                if (f.name.startsWith(prefix)) {
                    f.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun importInternal(
        context: Context,
        uri: Uri,
        maxEdge: Int,
        isAvatar: Boolean,
        previousPath: String?
    ): ImportResult {
        var lastError: Throwable? = null
        var lastReason: FailureReason = FailureReason.UNREADABLE_FILE

        for (attempt in 0..3) {
            val attemptEdge = (maxEdge shr attempt).coerceAtLeast(if (isAvatar) 128 else 512)
            var decoded: Bitmap? = null
            try {
                decoded = decodeUriScaledAndOriented(context, uri, attemptEdge, attempt)
            } catch (oom: OutOfMemoryError) {
                lastError = oom
                lastReason = FailureReason.TOO_LARGE
                LocalDebugLog.record(context, if (isAvatar) "ImageImporter.avatar" else "ImageImporter.wall", oom)
                System.gc()
                continue
            } catch (sec: SecurityException) {
                return recordFailure(context, isAvatar, FailureReason.UNREADABLE_FILE, sec)
            } catch (fnf: FileNotFoundException) {
                return recordFailure(context, isAvatar, FailureReason.UNREADABLE_FILE, fnf)
            } catch (io: IOException) {
                lastError = io
                lastReason = FailureReason.UNREADABLE_FILE
                break
            } catch (unsupported: UnsupportedImageException) {
                lastError = unsupported
                lastReason = FailureReason.UNSUPPORTED_FORMAT
                break
            } catch (t: Throwable) {
                lastError = t
                lastReason = FailureReason.UNREADABLE_FILE
                break
            }

            if (decoded == null) {
                lastReason = FailureReason.UNSUPPORTED_FORMAT
                lastError = UnsupportedImageException("Null decoded bitmap")
                break
            }

            var outputBitmap: Bitmap? = null
            try {
                outputBitmap = if (isAvatar) {
                    buildCircularAvatarBitmap(decoded, attemptEdge)
                } else {
                    clampBitmapMaxEdge(decoded, attemptEdge)
                }
                if (outputBitmap !== decoded && !decoded.isRecycled) {
                    decoded.recycle()
                }
                val version = System.currentTimeMillis()
                val prefix = if (isAvatar) AVATAR_PREFIX else WALLPAPER_PREFIX
                val ext = if (isAvatar || outputBitmap.hasAlpha()) "png" else "jpg"
                val outFile = File(context.filesDir, "${prefix}_$version.$ext")
                val tmpFile = File(context.filesDir, "${prefix}_$version.$ext.tmp")
                val format = if (ext == "png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                val quality = if (ext == "png") 100 else 92

                val compressed = tmpFile.outputStream().use { out ->
                    outputBitmap.compress(format, quality, out)
                }
                if (!compressed || tmpFile.length() <= 0L) {
                    tmpFile.delete()
                    return recordFailure(context, isAvatar, FailureReason.WRITE_FAILED, IOException("Empty compressed output"))
                }

                if (outFile.exists()) outFile.delete()
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                }
                if (!outFile.exists() || outFile.length() <= 0L) {
                    return recordFailure(context, isAvatar, FailureReason.WRITE_FAILED, IOException("Target file missing after rename"))
                }

                // Clean up previous/legacy files after atomic swap
                cleanupOldFiles(context.filesDir, prefix, keepName = outFile.name, previousPath = previousPath)
                return ImportResult.Success(outFile.absolutePath, version)
            } catch (oom: OutOfMemoryError) {
                lastError = oom
                lastReason = FailureReason.TOO_LARGE
                LocalDebugLog.record(context, if (isAvatar) "ImageImporter.avatar" else "ImageImporter.wall", oom)
                System.gc()
            } catch (t: Throwable) {
                return recordFailure(context, isAvatar, FailureReason.WRITE_FAILED, t)
            } finally {
                if (outputBitmap != null && !outputBitmap.isRecycled) {
                    outputBitmap.recycle()
                }
                if (!decoded.isRecycled) {
                    decoded.recycle()
                }
            }
        }

        return recordFailure(context, isAvatar, lastReason, lastError)
    }

    private fun cleanupOldFiles(dir: File, prefix: String, keepName: String, previousPath: String?) {
        try {
            if (!previousPath.isNullOrBlank() && previousPath.startsWith("/")) {
                val prev = File(previousPath)
                if (prev.name != keepName) prev.delete()
            }
            dir.listFiles()?.forEach { file ->
                if (file.name.startsWith(prefix) && file.name != keepName) {
                    file.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun recordFailure(
        context: Context,
        isAvatar: Boolean,
        reason: FailureReason,
        error: Throwable?
    ): ImportResult.Failure {
        val tag = if (isAvatar) "ImageImporter.avatar" else "ImageImporter.wall"
        if (error != null) {
            LocalDebugLog.record(context, tag, error)
        } else {
            LocalDebugLog.recordMessage(context, tag, reason.name, "Image import failed")
        }
        val msg = when (reason) {
            FailureReason.UNSUPPORTED_FORMAT -> "Unsupported image format (try JPEG or PNG)"
            FailureReason.TOO_LARGE -> "Image is too large to decode"
            FailureReason.UNREADABLE_FILE -> "Couldn't read selected photo"
            FailureReason.WRITE_FAILED -> "Couldn't save image to app storage"
        }
        return ImportResult.Failure(reason, msg, error)
    }

    private class UnsupportedImageException(message: String, cause: Throwable? = null) :
        Exception(message, cause)

    private fun decodeUriScaledAndOriented(
        context: Context,
        uri: Uri,
        maxEdge: Int,
        attempt: Int
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    if (w <= 0 || h <= 0) {
                        throw UnsupportedImageException("Invalid image dimensions: ${w}x$h")
                    }
                    val curMax = max(w, h)
                    if (curMax > maxEdge) {
                        val scale = maxEdge.toFloat() / curMax.toFloat()
                        val targetW = (w * scale).roundToInt().coerceAtLeast(1)
                        val targetH = (h * scale).roundToInt().coerceAtLeast(1)
                        decoder.setTargetSize(targetW, targetH)
                    }
                }
            } catch (oom: OutOfMemoryError) {
                throw oom
            } catch (sec: SecurityException) {
                throw sec
            } catch (fnf: FileNotFoundException) {
                throw fnf
            } catch (de: ImageDecoder.DecodeException) {
                // Fall back once to ParcelFileDescriptor + BitmapFactory before declaring unsupported
                return decodeViaFileDescriptorOrStream(context, uri, maxEdge, attempt)
                    ?: throw UnsupportedImageException("DecodeException: ${de.error}", de)
            } catch (io: IOException) {
                throw io
            }
        }
        return decodeViaFileDescriptorOrStream(context, uri, maxEdge, attempt)
    }

    private fun decodeViaFileDescriptorOrStream(
        context: Context,
        uri: Uri,
        maxEdge: Int,
        attempt: Int
    ): Bitmap? {
        val resolver = context.contentResolver
        val pfd = try {
            resolver.openFileDescriptor(uri, "r")
        } catch (sec: SecurityException) {
            throw sec
        } catch (fnf: FileNotFoundException) {
            throw fnf
        } catch (_: Exception) {
            null
        }

        if (pfd != null) {
            pfd.use { descriptor ->
                val fd = descriptor.fileDescriptor
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFileDescriptor(fd, null, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    throw UnsupportedImageException("Unsupported or empty image stream")
                }

                var sample = computeSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
                if (attempt > 0) {
                    sample = (sample * (1 shl attempt)).coerceAtLeast(1)
                }

                val orientation = try {
                    ExifInterface(fd).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } catch (_: Exception) {
                    ExifInterface.ORIENTATION_NORMAL
                }

                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = BitmapFactory.decodeFileDescriptor(fd, null, opts)
                    ?: throw UnsupportedImageException("BitmapFactory returned null")
                return applyExifOrientation(decoded, orientation)
            }
        }

        // Stream fallback if provider doesn't expose a FileDescriptor
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsRead = resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
            true
        } ?: throw FileNotFoundException("openInputStream returned null")
        if (!boundsRead || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw UnsupportedImageException("Unsupported image stream")
        }

        var sample = computeSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
        if (attempt > 0) {
            sample = (sample * (1 shl attempt)).coerceAtLeast(1)
        }
        val orientation = try {
            resolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, opts)
        } ?: throw UnsupportedImageException("BitmapFactory decodeStream returned null")

        return applyExifOrientation(decoded, orientation)
    }

    private fun computeSampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var sample = 1
        while ((width / sample) > maxEdge * 2 || (height / sample) > maxEdge * 2) {
            sample *= 2
        }
        return sample
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
        }
        if (matrix.isIdentity) return bitmap
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) {
            bitmap.recycle()
        }
        return rotated
    }

    private fun clampBitmapMaxEdge(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val curMax = max(bitmap.width, bitmap.height)
        if (curMax <= maxEdge) return bitmap
        val scale = maxEdge.toFloat() / curMax.toFloat()
        val w = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    private fun buildCircularAvatarBitmap(source: Bitmap, maxEdge: Int): Bitmap {
        val size = minOf(source.width, source.height).coerceAtLeast(1)
        val cropX = ((source.width - size) / 2).coerceAtLeast(0)
        val cropY = ((source.height - size) / 2).coerceAtLeast(0)
        val square = if (cropX == 0 && cropY == 0 && source.width == size && source.height == size) {
            source
        } else {
            Bitmap.createBitmap(source, cropX, cropY, size, size)
        }

        val outSize = minOf(size, maxEdge).coerceAtLeast(96)
        val scaled = if (size != outSize) {
            Bitmap.createScaledBitmap(square, outSize, outSize, true).also {
                if (it !== square && square !== source) square.recycle()
            }
        } else {
            square
        }

        val circle = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(circle)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = outSize / 2f
        canvas.drawCircle(r, r, r, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(scaled, 0f, 0f, paint)
        if (scaled !== source && !scaled.isRecycled) {
            scaled.recycle()
        }
        return circle
    }
}
