package com.switchtowork.claudify.ui.components

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.switchtowork.claudify.data.model.PendingAttachment

private val textExtensions =
    setOf(
        "md", "txt", "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "json", "csv", "tsv",
        "xml", "html", "htm", "css", "yml", "yaml", "log", "ini", "toml", "sh", "sql", "c", "cpp", "h",
    )

/** Anything larger is refused before it is read into memory. */
const val MAX_ATTACHMENT_BYTES = 25 * 1024 * 1024

/**
 * Reads a picked document into something the completion body can carry.
 *
 * Text files go inline (claude.ai's `attachments` channel). Everything else — images, PDFs, zips,
 * docs — is kept as raw bytes so it can be uploaded to claude.ai and sent by file_uuid, which is
 * the only way the real file reaches Claude's sandbox. Sending a binary as text is what made a
 * zip arrive "attached but not there".
 */
fun readAttachment(context: Context, uri: Uri): PendingAttachment? =
    runCatching {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val name = displayName(resolver, uri)
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (bytes.size > MAX_ATTACHMENT_BYTES) return null
        val extension = name.substringAfterLast('.', "").lowercase()
        if (mime.startsWith("text/") || extension in textExtensions) {
            PendingAttachment(
                name = name,
                mime = if (mime.startsWith("text/")) mime else "text/plain",
                size = bytes.size,
                text = bytes.toString(Charsets.UTF_8).take(MAX_TEXT),
            )
        } else {
            PendingAttachment(
                name = name,
                mime = mime,
                size = bytes.size,
                base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
            )
        }
    }.getOrNull()

/** A picked file's raw contents, for uploads that need the real bytes (project knowledge). */
data class PickedFile(val name: String, val mime: String, val bytes: ByteArray)

fun readPickedFile(context: Context, uri: Uri): PickedFile? =
    runCatching {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val name = displayName(resolver, uri)
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (bytes.size > MAX_ATTACHMENT_BYTES) return null
        PickedFile(name = name, mime = mime, bytes = bytes)
    }.getOrNull()

private const val MAX_TEXT = 120_000

private fun displayName(resolver: ContentResolver, uri: Uri): String {
    var name: String? = null
    runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) name = cursor.getString(index)
            }
        }
    }
    return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
}
