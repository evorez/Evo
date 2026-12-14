package com.evo.evorez.downloads
import com.evo.evorez.R
import com.evo.evorez.ui.EvoToast

import android.content.Context
import android.os.Build
import android.text.format.Formatter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.evo.evorez.FastDownloadEngine
import com.evo.evorez.net.SecureDnsEngine
import com.evo.evorez.ui.FontManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/**
 * Checks GitHub Releases (evorez/SECRET) for newer Evo APKs, verifies SHA-256 when published,
 * downloads into Evo's verified download records, and invokes ApkInstallHelper.
 */
object EvoUpdateChecker {

    private const val LATEST_RELEASE_API = "https://api.github.com/repos/evorez/SECRET/releases/latest"

    data class ReleaseInfo(
        val tagName: String,
        val cleanVersion: String,
        val versionCodeHint: Long?,
        val apkName: String,
        val apkUrl: String,
        val apkSizeBytes: Long,
        val expectedSha256: String?,
        val releaseNotes: String
    )

    fun cleanVersionName(context: Context): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            (info.versionName ?: "0.0.0").replace("-debug", "", ignoreCase = true).trim()
        } catch (_: Exception) {
            "2.4.11"
        }
    }

    fun currentVersionLabel(context: Context): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val vName = (info.versionName ?: "0.0.0").replace("-debug", "", ignoreCase = true).trim()
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            "v$vName ($vCode)"
        } catch (_: Exception) {
            "Unknown"
        }
    }

    fun checkAndPrompt(activity: AppCompatActivity, apkInstallHelper: ApkInstallHelper) {
        EvoToast.show(activity,R.string.checking_for_evo_updates, Toast.LENGTH_SHORT)
        activity.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { fetchLatestRelease() }
            if (activity.isFinishing || activity.isDestroyed) return@launch

            result.onFailure { err ->
                EvoToast.show(
                    activity,activity.getString(R.string.update_check_failed_err_message_network_error, err.message ?: "Network error"),
                    Toast.LENGTH_LONG
                )
            }

            result.onSuccess { release ->
                if (!isNewerThanInstalled(activity, release)) {
                    val upToDateBuilder = MaterialAlertDialogBuilder(activity)
                        .setTitle("Evo is up to date")
                        .setMessage(
                            "Installed: ${currentVersionLabel(activity)}\n" +
                                "Latest release: ${release.tagName}"
                        )
                        .setPositiveButton(android.R.string.ok, null)
                    FontManager.showStyled(upToDateBuilder, activity, "EvoUpdateChecker.UpToDate")
                    return@onSuccess
                }

                val sizeText = if (release.apkSizeBytes > 0L) {
                    Formatter.formatShortFileSize(activity, release.apkSizeBytes)
                } else {
                    "Unknown size"
                }
                val shaLine = if (release.expectedSha256 != null) {
                    "\nSHA-256: published (will verify)"
                } else {
                    "\nSHA-256: not published by release"
                }
                val notesPreview = release.releaseNotes.trim().take(360)
                    .let { if (it.isNotEmpty()) "\n\n$it" else "" }

                val updateBuilder = MaterialAlertDialogBuilder(activity)
                    .setTitle("Update available: ${release.tagName}")
                    .setMessage(
                        "Current: ${currentVersionLabel(activity)}\n" +
                            "Package: ${release.apkName} ($sizeText)$shaLine\n\n" +
                            "Note: Android only installs updates signed with the same key as your installed Evo build." +
                            notesPreview
                    )
                    .setPositiveButton("Download & Install") { _, _ ->
                        downloadAndInstall(activity, release, apkInstallHelper)
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                FontManager.showStyled(updateBuilder, activity, "EvoUpdateChecker.UpdateAvailable")
            }
        }
    }

    private fun downloadAndInstall(
        activity: AppCompatActivity,
        release: ReleaseInfo,
        apkInstallHelper: ApkInstallHelper
    ) {
        EvoToast.show(activity,activity.getString(R.string.downloading_release_apkname, release.apkName), Toast.LENGTH_SHORT)
        activity.lifecycleScope.launch {
            val prep = withContext(Dispatchers.IO) {
                downloadAndVerify(activity, release)
            }
            if (activity.isFinishing || activity.isDestroyed) return@launch

            prep.onFailure { err ->
                EvoToast.show(
                    activity,activity.getString(R.string.update_download_failed_err_message_error, err.message ?: "Error"),
                    Toast.LENGTH_LONG
                )
            }
            prep.onSuccess { item ->
                apkInstallHelper.requestInstall(item.id)
            }
        }
    }

    private fun fetchLatestRelease(): Result<ReleaseInfo> {
        return try {
            val conn = SecureDnsEngine.openConnection(LATEST_RELEASE_API).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Evo-Browser")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    return Result.failure(RuntimeException("GitHub API HTTP $code"))
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "")
                val notes = json.optString("body", "")
                val cleanVersion = tag.removePrefix("v").removePrefix("V").trim()
                val versionCodeMatch = Regex("""versionCode\s*[:=]?\s*(\d+)""", RegexOption.IGNORE_CASE)
                    .find(notes)
                val versionCodeHint = versionCodeMatch?.groupValues?.getOrNull(1)?.toLongOrNull()

                val assets = json.optJSONArray("assets")
                    ?: return Result.failure(RuntimeException("No release assets found"))
                var apkName = ""
                var apkUrl = ""
                var apkSize = -1L
                var shaFromDigest: String? = null
                var shaAssetUrl: String? = null

                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    val url = asset.optString("browser_download_url", "")
                    if (name.endsWith(".apk", ignoreCase = true) && apkUrl.isBlank()) {
                        apkName = name
                        apkUrl = url
                        apkSize = asset.optLong("size", -1L)
                        val digestRaw = asset.optString("digest", "")
                        if (digestRaw.startsWith("sha256:", ignoreCase = true)) {
                            shaFromDigest = digestRaw.substringAfter(":").trim().lowercase(Locale.US)
                        }
                    } else if ((name.endsWith(".sha256", ignoreCase = true) ||
                            name.equals("SHA256SUMS", ignoreCase = true)) && shaAssetUrl == null
                    ) {
                        shaAssetUrl = url
                    }
                }

                if (apkUrl.isBlank()) {
                    return Result.failure(RuntimeException("No APK asset in latest release"))
                }

                val expectedSha = shaFromDigest
                    ?: shaAssetUrl?.let { fetchSha256Text(it) }
                    ?: Regex("""\b([a-fA-F0-9]{64})\b""").find(notes)?.groupValues?.getOrNull(1)?.lowercase(Locale.US)

                Result.success(
                    ReleaseInfo(
                        tagName = tag,
                        cleanVersion = cleanVersion,
                        versionCodeHint = versionCodeHint,
                        apkName = apkName,
                        apkUrl = apkUrl,
                        apkSizeBytes = apkSize,
                        expectedSha256 = expectedSha,
                        releaseNotes = notes
                    )
                )
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fetchSha256Text(url: String): String? {
        return try {
            val conn = SecureDnsEngine.openConnection(url).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "Evo-Browser")
            }
            try {
                if (conn.responseCode !in 200..299) return null
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                Regex("""\b([a-fA-F0-9]{64})\b""").find(text)?.groupValues?.getOrNull(1)?.lowercase(Locale.US)
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun downloadAndVerify(context: Context, release: ReleaseInfo): Result<FastDownloadEngine.DownloadItem> {
        val tempFile = File(context.cacheDir, "evo_update_${System.currentTimeMillis()}.apk")
        return try {
            val conn = SecureDnsEngine.openConnection(release.apkUrl, context).apply {
                instanceFollowRedirects = true
                connectTimeout = 10000
                readTimeout = 20000
                setRequestProperty("User-Agent", "Evo-Browser")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    return Result.failure(RuntimeException("HTTP $code"))
                }
                val digest = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(64 * 1024)
                BufferedInputStream(conn.inputStream).use { input ->
                    FileOutputStream(tempFile).use { out ->
                        var read: Int
                        while (input.read(buf).also { read = it } != -1) {
                            out.write(buf, 0, read)
                            digest.update(buf, 0, read)
                        }
                    }
                }
                if (release.expectedSha256 != null) {
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actual.equals(release.expectedSha256, ignoreCase = true)) {
                        tempFile.delete()
                        return Result.failure(RuntimeException("SHA-256 checksum mismatch"))
                    }
                }
                val item = FastDownloadEngine.registerCompletedUpdateApk(
                    context = context,
                    url = release.apkUrl,
                    fileName = release.apkName,
                    sourceTempFile = tempFile
                )
                Result.success(item)
            } finally {
                conn.disconnect()
                tempFile.delete()
            }
        } catch (e: Exception) {
            tempFile.delete()
            Result.failure(e)
        }
    }

    private fun isNewerThanInstalled(context: Context, release: ReleaseInfo): Boolean {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val installedName = (info.versionName ?: "0.0.0")
                .replace("-debug", "", ignoreCase = true)
                .trim()
            val cmp = compareSemVer(release.cleanVersion, installedName)
            if (cmp != 0) return cmp > 0

            val installedCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            val remoteCode = release.versionCodeHint ?: return false
            remoteCode > installedCode
        } catch (_: Exception) {
            false
        }
    }

    private fun compareSemVer(a: String, b: String): Int {
        val pa = a.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val pb = b.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
