package com.switchtowork.claudify.ui.components

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Saves bytes into the phone's Downloads folder and returns where they landed.
 *
 * Android 10+ goes through MediaStore (no permission needed); older releases write to the app's own
 * Downloads directory, which also needs no permission.
 */
fun saveToDownloads(context: Context, name: String, mime: String, bytes: ByteArray): String {
    val safeName = sanitizeFileName(name)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values =
            ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Claudify")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
        val uri =
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Android refused to create a download entry.")
        resolver.openOutputStream(uri)?.use { it.write(bytes) }
            ?: throw IllegalStateException("Could not open the download file.")
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return "Downloads/Claudify/$safeName"
    }
    val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
    dir.mkdirs()
    val file = File(dir, safeName)
    file.writeBytes(bytes)
    return file.absolutePath
}

/** Strips characters a file system will not take, and keeps the name short. */
fun sanitizeFileName(raw: String): String {
    val cleaned = raw.trim().map { if (it in "\\/:*?\"<>|\n\r\t") '_' else it }.joinToString("")
    return cleaned.ifBlank { "claudify-file" }.take(120)
}

fun extensionForArtifact(type: String): String =
    when {
        type.contains("html", true) -> "html"
        type.contains("svg", true) -> "svg"
        type.contains("markdown", true) -> "md"
        type.contains("json", true) -> "json"
        type.contains("css", true) -> "css"
        type.contains("javascript", true) -> "js"
        else -> "txt"
    }

fun mimeForExtension(ext: String): String =
    when (ext) {
        "html" -> "text/html"
        "svg" -> "image/svg+xml"
        "md" -> "text/markdown"
        "json" -> "application/json"
        "css" -> "text/css"
        "js" -> "text/javascript"
        else -> "text/plain"
    }
