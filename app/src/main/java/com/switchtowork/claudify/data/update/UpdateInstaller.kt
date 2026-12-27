package com.switchtowork.claudify.data.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

/** Downloads a release APK with DownloadManager and hands it to Android's installer. */
class UpdateInstaller(private val context: Context) {
    fun canInstall(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    /** The system screen that lets this app install packages (Android 8+). */
    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Starts the download; returns DownloadManager's id so the completion broadcast can be matched. */
    fun enqueue(release: AppRelease): Long? {
        val url = release.apkUrl ?: return null
        val request =
            DownloadManager
                .Request(Uri.parse(url))
                .setTitle("Claudify ${release.version}")
                .setDescription("Downloading the update")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setMimeType(APK_MIME)
                .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, apkName(release.version))
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return null
        return runCatching { manager.enqueue(request) }.getOrNull()
    }

    fun apkFile(version: String): File? =
        context
            .getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?.let { File(it, apkName(version)) }
            ?.takeIf { it.exists() }

    /** Opens the system installer for the downloaded APK. False when the file is missing. */
    fun install(version: String): Boolean {
        val file = apkFile(version) ?: return false
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            val intent =
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, APK_MIME)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun apkName(version: String) = "claudify-$version.apk"

    private companion object {
        const val APK_MIME = "application/vnd.android.package-archive"
    }
}
