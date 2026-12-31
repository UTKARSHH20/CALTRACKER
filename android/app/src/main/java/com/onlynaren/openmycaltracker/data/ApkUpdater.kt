package com.onlynaren.openmycaltracker.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

/**
 * The in-app update: download the APK the app already knows how to find, then hand the file to the
 * system installer.
 *
 * Before this, "Download" opened the APK URL in a browser, which meant a browser download, a
 * notification, a tap on that notification and a tab left behind - three steps, and an
 * unknown-sources prompt he had to go and find himself. The file now lands in the app's own
 * external files directory, which needs no storage permission, and goes straight to the installer
 * through [FileProvider].
 *
 * What this cannot remove: Android still asks for permission to install from this app the first
 * time, and still shows its own installer sheet with Install and Cancel. Those two are the system's
 * to show, not the app's to skip.
 */
object ApkUpdater {
    const val UPDATE_FILE_NAME = "caltracker-update.apk"
    const val APK_MIME = "application/vnd.android.package-archive"

    fun updateFile(context: Context): File =
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), UPDATE_FILE_NAME)

    /**
     * Starts the download. Returns the DownloadManager id, or null when the request was refused
     * (no download manager, or the request was rejected outright).
     */
    fun enqueue(context: Context, url: String): Long? {
        val target = updateFile(context)
        target.parentFile?.mkdirs()
        // A half-written file from an interrupted download would make the installer read a
        // truncated APK, so it always starts clean.
        target.delete()
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle("CALTRACKER update")
            .setDescription("Downloading the new version")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, UPDATE_FILE_NAME)
            .setMimeType(APK_MIME)
        return runCatching {
            (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
        }.getOrNull()
    }

    /** 0..1, or null while the size is still unknown. */
    fun progress(context: Context, downloadId: Long): Pair<Float?, Boolean> {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            ?: return null to false
        val cursor = runCatching {
            manager.query(DownloadManager.Query().setFilterById(downloadId))
        }.getOrNull() ?: return null to false
        cursor.use {
            if (!it.moveToFirst()) return null to false
            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = status == DownloadManager.STATUS_SUCCESSFUL
            val failed = status == DownloadManager.STATUS_FAILED
            val soFar = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val fraction = if (total > 0) (soFar.toFloat() / total).coerceIn(0f, 1f) else null
            return if (done || failed) null to !failed else fraction to true
        }
    }

    fun canInstall(context: Context): Boolean =
        runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    /** The system screen where he allows this app to install packages. */
    fun openInstallPermission(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun install(context: Context, file: File): Boolean {
        if (!file.exists() || file.length() == 0L) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, APK_MIME)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Whether a release asset is newer than the installed build. The minute of slack absorbs the
     * gap between the workflow uploading the asset and the phone recording its own install time.
     */
    fun isNewer(assetEpochMs: Long, lastUpdateMs: Long): Boolean = assetEpochMs > lastUpdateMs + 60_000L
}
