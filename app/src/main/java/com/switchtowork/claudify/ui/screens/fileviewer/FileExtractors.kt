package com.switchtowork.claudify.ui.screens.fileviewer

import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * Text and structure pulled out of the formats that are really ZIP/XML or tar in disguise:
 * Office Open XML (docx, xlsx, pptx), OpenDocument (odt, ods, odp), EPUB, RTF, tar and gzip.
 * Everything is best-effort plain text — enough to read the file in the app.
 */

internal const val MAX_DOC_CHARS = 300_000
private const val MAX_TAR_TEXT = 300_000L

/** Every file in a ZIP, by name (directories skipped). */
internal fun zipEntries(bytes: ByteArray): Map<String, ByteArray> {
    val out = LinkedHashMap<String, ByteArray>()
    runCatching {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) out[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }
    }
    return out
}

internal fun decodeEntities(text: String): String =
    text
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")

/** HTML/XHTML to readable text: block ends become newlines, tags and entities go. */
internal fun htmlToText(html: String): String {
    var text = html.replace(Regex("(?is)<(script|style|head)[^>]*>.*?</\\1>"), " ")
    text = text.replace(Regex("(?i)<(br|/p|/div|/h[1-6]|/li|/tr|/section|/article|/blockquote)[^>]*>"), "\n")
    text = text.replace(Regex("<[^>]+>"), " ")
    text = decodeEntities(text)
    return text
        .lines()
        .joinToString("\n") { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}

private fun clamp(text: String): String? = text.trim().take(MAX_DOC_CHARS).ifBlank { null }

// ── Word ────────────────────────────────────────────────────────────────────

/** .docx: the paragraphs of word/document.xml, tabs and breaks kept. */
internal fun docxText(bytes: ByteArray): String? {
    val xml = zipEntries(bytes)["word/document.xml"]?.toString(Charsets.UTF_8) ?: return null
    val out = StringBuilder()
    val token = Regex("<w:t[^>]*>([^<]*)</w:t>|</w:p>|<w:tab/>|<w:br/>|<w:cr/>")
    token.findAll(xml).forEach { match ->
        when (match.value) {
            "</w:p>" -> out.append('\n')
            "<w:tab/>" -> out.append('\t')
            "<w:br/>", "<w:cr/>" -> out.append('\n')
            else -> out.append(decodeEntities(match.groupValues[1]))
        }
    }
    return clamp(out.toString())
}

/** .odt / .ods / .odp: the paragraphs and headings of content.xml. */
internal fun odfText(bytes: ByteArray): String? {
    val xml = zipEntries(bytes)["content.xml"]?.toString(Charsets.UTF_8) ?: return null
    val out = StringBuilder()
    Regex("<text:(p|h)[^>]*>(.*?)</text:\\1>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { match ->
        out.append(htmlToText(match.groupValues[2])).append('\n')
    }
    return clamp(out.toString())
}

/** .rtf: control words stripped, \par and \tab honoured. */
internal fun rtfText(bytes: ByteArray): String? {
    var text = bytes.toString(Charsets.ISO_8859_1)
    text = text.replace(Regex("\\\\'([0-9a-fA-F]{2})")) { it.groupValues[1].toInt(16).toChar().toString() }
    text = text.replace("\\par", "\n").replace("\\line", "\n").replace("\\tab", "\t")
    text = text.replace(Regex("\\\\[a-zA-Z]+-?\\d* ?"), "")
    text = text.replace(Regex("[{}]"), "")
    return clamp(text)
}

// ── Excel ───────────────────────────────────────────────────────────────────

/** .xlsx: every sheet's rows, cells joined with " | " — shared strings resolved. */
internal fun xlsxText(bytes: ByteArray): String? {
    val entries = zipEntries(bytes)
    val shared = mutableListOf<String>()
    entries["xl/sharedStrings.xml"]?.toString(Charsets.UTF_8)?.let { xml ->
        Regex("<si>(.*?)</si>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { item ->
            shared +=
                Regex("<t[^>]*>([^<]*)</t>").findAll(item.groupValues[1]).joinToString("") { decodeEntities(it.groupValues[1]) }
        }
    }
    val sheets =
        entries.keys
            .filter { it.matches(Regex("xl/worksheets/sheet\\d+\\.xml")) }
            .sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    val out = StringBuilder()
    sheets.forEachIndexed { index, name ->
        val xml = entries[name]?.toString(Charsets.UTF_8) ?: return@forEachIndexed
        out.append("— Sheet ${index + 1} —\n")
        Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { row ->
            val cells =
                Regex("<c([^>]*)>(.*?)</c>", RegexOption.DOT_MATCHES_ALL).findAll(row.groupValues[1]).map { cell ->
                    val attrs = cell.groupValues[1]
                    val inner = cell.groupValues[2]
                    val type = Regex("t=\"(\\w+)\"").find(attrs)?.groupValues?.getOrNull(1)
                    val value = Regex("<v>([^<]*)</v>").find(inner)?.groupValues?.getOrNull(1)
                    when {
                        type == "s" -> shared.getOrNull(value?.toIntOrNull() ?: -1).orEmpty()
                        type == "inlineStr" ->
                            Regex("<t[^>]*>([^<]*)</t>").findAll(inner).joinToString("") { decodeEntities(it.groupValues[1]) }
                        type == "b" -> if (value == "1") "TRUE" else "FALSE"
                        else -> value?.let(::decodeEntities).orEmpty()
                    }
                }.toList()
            if (cells.any { it.isNotBlank() }) out.append(cells.joinToString(" | ")).append('\n')
        }
        out.append('\n')
    }
    return clamp(out.toString())
}

// ── PowerPoint ──────────────────────────────────────────────────────────────

/** .pptx: each slide's text, slide by slide. */
internal fun pptxText(bytes: ByteArray): String? {
    val entries = zipEntries(bytes)
    val slides =
        entries.keys
            .filter { it.matches(Regex("ppt/slides/slide\\d+\\.xml")) }
            .sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    if (slides.isEmpty()) return null
    val out = StringBuilder()
    slides.forEachIndexed { index, name ->
        val xml = entries[name]?.toString(Charsets.UTF_8) ?: return@forEachIndexed
        out.append("— Slide ${index + 1} —\n")
        Regex("<a:t>([^<]*)</a:t>").findAll(xml).forEach { out.append(decodeEntities(it.groupValues[1])).append('\n') }
        out.append('\n')
    }
    return clamp(out.toString())
}

// ── EPUB ────────────────────────────────────────────────────────────────────

/** .epub: every XHTML page as text, in file order. */
internal fun epubText(bytes: ByteArray): String? {
    val pages =
        zipEntries(bytes)
            .filterKeys { it.endsWith(".xhtml", true) || it.endsWith(".html", true) || it.endsWith(".htm", true) }
            .toSortedMap()
    if (pages.isEmpty()) return null
    val out = StringBuilder()
    pages.forEach { (name, data) ->
        val text = htmlToText(data.toString(Charsets.UTF_8))
        if (text.isNotBlank()) {
            out.append("— ").append(name.substringAfterLast('/')).append(" —\n").append(text).append("\n\n")
        }
    }
    return clamp(out.toString())
}

// ── tar and gzip ────────────────────────────────────────────────────────────

/** A plain tar: 512-byte headers, name at 0, octal size at 124, data padded to 512. */
internal fun readTar(bytes: ByteArray): List<ZipEntryInfo> {
    val out = mutableListOf<ZipEntryInfo>()
    var offset = 0
    while (offset + 512 <= bytes.size) {
        val name = String(bytes, offset, 100, Charsets.UTF_8).trimEnd('\u0000', ' ')
        if (name.isEmpty()) break
        val sizeField = String(bytes, offset + 124, 12, Charsets.US_ASCII).trim('\u0000', ' ').trim()
        val size = sizeField.toLongOrNull(8) ?: 0L
        val isDir = name.endsWith("/")
        val dataStart = offset + 512
        var text: String? = null
        if (!isDir && size in 1..MAX_TAR_TEXT && dataStart + size.toInt() <= bytes.size) {
            if (looksLikeTextName(name)) text = bytes.copyOfRange(dataStart, dataStart + size.toInt()).toString(Charsets.UTF_8)
        }
        out += ZipEntryInfo(name, size, text, isDir)
        offset = dataStart + (((size + 511) / 512) * 512).toInt()
    }
    return out
}

internal fun gunzip(bytes: ByteArray): ByteArray? =
    runCatching { GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() } }.getOrNull()

/** The entries of a tar, a tar.gz or a plain .gz (as one "content" entry). */
internal fun archiveEntries(bytes: ByteArray): List<ZipEntryInfo> {
    val tar = readTar(bytes)
    if (tar.isNotEmpty()) return tar
    val unzipped = gunzip(bytes) ?: return emptyList()
    val innerTar = readTar(unzipped)
    if (innerTar.isNotEmpty()) return innerTar
    val text =
        runCatching {
            val decoded = unzipped.toString(Charsets.UTF_8)
            if (decoded.all { it == '\n' || it == '\r' || it == '\t' || it >= ' ' }) decoded.take(MAX_DOC_CHARS) else null
        }.getOrNull()
    return listOf(ZipEntryInfo("content", unzipped.size.toLong(), text, false))
}

/** True when the file name looks like plain text (used for tar entries and ZIP entries). */
internal fun looksLikeTextName(name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext in textExtensions || ext in setOf("md", "markdown", "html", "htm", "svg", "json", "xml", "csv", "tsv")
}

// ── legacy Office (.doc, .xls, .ppt) ────────────────────────────────────────

/**
 * Old binary Office files are OLE2 containers with no readable structure to parse here. What they
 * do carry is plain text — as UTF-16LE or 8-bit runs — so this pulls the readable runs out and
 * joins them. Good enough to read the gist of a .doc/.xls/.ppt in the app.
 */
internal fun legacyOfficeText(bytes: ByteArray): String? {
    val utf16 = StringBuilder()
    val utf16Runs = mutableListOf<String>()
    var i = 0
    while (i + 1 < bytes.size) {
        val c = ((bytes[i].toInt() and 0xFF) or ((bytes[i + 1].toInt() and 0xFF) shl 8)).toChar()
        if (c == '\n' || c == '\r' || c == '\t' || c in ' '..'~' || c.code in 0x00A0..0x04FF) {
            utf16.append(c)
        } else {
            if (utf16.length >= 12) utf16Runs += utf16.toString().trim()
            utf16.setLength(0)
        }
        i += 2
    }
    if (utf16.length >= 12) utf16Runs += utf16.toString().trim()

    val latin = StringBuilder()
    val latinRuns = mutableListOf<String>()
    for (b in bytes) {
        val c = (b.toInt() and 0xFF).toChar()
        if (c == '\n' || c == '\r' || c == '\t' || c in ' '..'~') {
            latin.append(c)
        } else {
            if (latin.length >= 16) latinRuns += latin.toString().trim()
            latin.setLength(0)
        }
    }
    if (latin.length >= 16) latinRuns += latin.toString().trim()

    val fromUtf16 = utf16Runs.filter { it.count { ch -> ch.isLetter() } >= 6 }
    val fromLatin = latinRuns.filter { it.count { ch -> ch.isLetter() } >= 8 }
    val picked = if (fromUtf16.sumOf { it.length } >= fromLatin.sumOf { it.length }) fromUtf16 else fromLatin
    return picked.joinToString("\n").take(MAX_DOC_CHARS).trim().ifBlank { null }
}

// ── .eml ────────────────────────────────────────────────────────────────────

internal data class EmailMessage(
    val subject: String?,
    val from: String?,
    val to: String?,
    val date: String?,
    val body: String,
)

/** A plain .eml: unfolded headers up to the first blank line, then the body as text. */
internal fun parseEmail(text: String): EmailMessage {
    val normalized = text.replace("\r\n", "\n")
    val split = normalized.indexOf("\n\n")
    val headerBlock = if (split >= 0) normalized.substring(0, split) else normalized
    var body = if (split >= 0) normalized.substring(split + 2) else ""

    val headers = mutableMapOf<String, String>()
    var lastKey: String? = null
    headerBlock.lines().forEach { line ->
        when {
            line.startsWith(" ") || line.startsWith("\t") -> {
                val key = lastKey
                if (key != null) headers[key] = (headers[key] ?: "") + " " + line.trim()
            }
            line.contains(':') -> {
                val key = line.substringBefore(':').trim().lowercase()
                headers[key] = line.substringAfter(':').trim()
                lastKey = key
            }
        }
    }

    val contentType = headers["content-type"].orEmpty().lowercase()
    if (contentType.contains("text/html") || body.trimStart().startsWith("<")) {
        body = htmlToText(body)
    } else {
        body = decodeEntities(body.replace(Regex("=\\n"), ""))
    }
    return EmailMessage(
        subject = headers["subject"]?.takeIf { it.isNotBlank() },
        from = headers["from"]?.takeIf { it.isNotBlank() },
        to = headers["to"]?.takeIf { it.isNotBlank() },
        date = headers["date"]?.takeIf { it.isNotBlank() },
        body = body.trim(),
    )
}
