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

/**
 * Reads a picked document into something the completion body can carry: images as base64 (uploaded
 * first), text files inline. Anything else is described in words so Claude still knows it exists.
 */
fun readAttachment(context: Context, uri: Uri): PendingAttachment? =
    runCatching {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val name = displayName(resolver, uri)
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val extension = name.substringAfterLast('.', "").lowercase()
        when {
            mime.startsWith("image/") ->
                PendingAttachment(
                    name = name,
                    mime = mime,
                    size = bytes.size,
                    base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
                )
            mime.startsWith("text/") || extension in textExtensions ->
                PendingAttachment(
                    name = name,
                    mime = if (mime.startsWith("text/")) mime else "text/plain",
                    size = bytes.size,
                    text = bytes.toString(Charsets.UTF_8).take(MAX_TEXT),
                )
            else ->
                PendingAttachment(
                    name = name,
                    mime = mime,
                    size = bytes.size,
                    text = "(binary file, ${bytes.size} bytes — its contents are not text)",
                )
        }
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
