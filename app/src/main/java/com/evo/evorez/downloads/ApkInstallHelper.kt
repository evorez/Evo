package com.evo.evorez.downloads

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.evo.evorez.FastDownloadEngine
import com.evo.evorez.PrefsManager
import com.evo.evorez.ui.FontManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Handles explicit user-triggered APK installation strictly for verified completed downloads
 * belonging to Evo's own FastDownloadEngine records via FileProvider content:// URIs.
 */
class ApkInstallHelper(
    private val activity: AppCompatActivity,
    private val prefs: PrefsManager,
    private val unknownSourcesLauncher: ActivityResultLauncher<Intent>,
    private val installerLauncher: ActivityResultLauncher<Intent>
) {

    private var pendingDownloadId: String? = null

    fun requestInstall(downloadId: String) {
        val item = FastDownloadEngine.getItems(activity).firstOrNull { it.id == downloadId }
        if (item == null) {
            Toast.makeText(activity, "Download record not found in Evo", Toast.LENGTH_SHORT).show()
            return
        }
        if (item.status != FastDownloadEngine.Status.COMPLETED) {
            Toast.makeText(activity, "Download is not complete yet", Toast.LENGTH_SHORT).show()
            return
        }
        if (!FastDownloadEngine.isApkDownload(item)) {
            Toast.makeText(activity, "Only APK downloads can be installed here", Toast.LENGTH_SHORT).show()
            return
        }

        if (!prefs.apkInstallWarningAcked) {
            val sizeText = if (item.totalBytes > 0L) {
                Formatter.formatShortFileSize(activity, item.totalBytes)
            } else {
                "Unknown size"
            }
            val builder = MaterialAlertDialogBuilder(activity)
                .setTitle("Install app package?")
                .setMessage(
                    "Only install apps from sources you trust.\n\n" +
                        "File: ${item.fileName}\n" +
                        "Size: $sizeText"
                )
                .setPositiveButton("Continue") { _, _ ->
                    prefs.apkInstallWarningAcked = true
                    checkPermissionAndLaunch(downloadId)
                }
                .setNegativeButton(android.R.string.cancel, null)
            FontManager.showStyled(builder, activity, "ApkInstallHelper.ConfirmInstall")
        } else {
            checkPermissionAndLaunch(downloadId)
        }
    }

    fun onUnknownSourcesSettingsReturned() {
        val id = pendingDownloadId ?: return
        pendingDownloadId = null
        if (activity.packageManager.canRequestPackageInstalls()) {
            launchVerifiedInstaller(id)
        } else {
            Toast.makeText(
                activity,
                "Install permission denied. Enable \"Install unknown apps\" for Evo to install APKs.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun onInstallerResult(resultCode: Int) {
        if (resultCode == Activity.RESULT_CANCELED) {
            Toast.makeText(activity, "Installation cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    private fun checkPermissionAndLaunch(downloadId: String) {
        if (activity.packageManager.canRequestPackageInstalls()) {
            launchVerifiedInstaller(downloadId)
            return
        }

        pendingDownloadId = downloadId
        val permBuilder = MaterialAlertDialogBuilder(activity)
            .setTitle("Allow app installs")
            .setMessage(
                "To install downloaded APK files directly, allow Evo to install unknown apps in system settings."
            )
            .setPositiveButton("Open Settings") { _, _ ->
                try {
                    val settingsIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}")
                    )
                    unknownSourcesLauncher.launch(settingsIntent)
                } catch (_: Exception) {
                    pendingDownloadId = null
                    Toast.makeText(
                        activity,
                        "Unable to open \"Install unknown apps\" settings",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                pendingDownloadId = null
                Toast.makeText(activity, "Install permission required", Toast.LENGTH_SHORT).show()
            }
            .setOnCancelListener {
                pendingDownloadId = null
            }
        FontManager.showStyled(permBuilder, activity, "ApkInstallHelper.UnknownSourcesPermission")
    }

    private fun launchVerifiedInstaller(downloadId: String) {
        activity.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                FastDownloadEngine.prepareVerifiedApkForInstall(activity, downloadId)
            }
            if (activity.isFinishing || activity.isDestroyed) return@launch

            when (result) {
                is FastDownloadEngine.ApkPrepareResult.Error -> {
                    Toast.makeText(activity, result.message, Toast.LENGTH_LONG).show()
                }
                is FastDownloadEngine.ApkPrepareResult.Ready -> {
                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(
                            result.fileProviderUri,
                            "application/vnd.android.package-archive"
                        )
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                        putExtra(Intent.EXTRA_RETURN_RESULT, true)
                    }
                    try {
                        installerLauncher.launch(installIntent)
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(
                            activity,
                            "No system package installer available",
                            Toast.LENGTH_LONG
                        ).show()
                    } catch (_: SecurityException) {
                        Toast.makeText(
                            activity,
                            "System denied package install permission",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }
}
