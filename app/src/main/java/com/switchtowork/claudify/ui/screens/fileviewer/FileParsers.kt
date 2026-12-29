package com.switchtowork.claudify.ui.screens.fileviewer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * Parsers for the text-ish formats the viewer gives a dedicated look to: CSV/TSV, SRT/VTT,
 * iCalendar, vCard, .torrent (bencode), pretty JSON and a hex dump for anything binary.
 */

// ── CSV / TSV ───────────────────────────────────────────────────────────────

internal fun parseCsv(text: String, delimiter: Char = ','): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            inQuotes && c == '"' -> {
                if (i + 1 < text.length && text[i + 1] == '"') {
                    field.append('"')
                    i++
                } else {
                    inQuotes = false
                }
            }
            c == '"' && field.isEmpty() -> inQuotes = true
            c == delimiter -> {
                row.add(field.toString())
                field.setLength(0)
            }
            c == '\r' -> Unit
            c == '\n' -> {
                row.add(field.toString())
                field.setLength(0)
                rows.add(row)
                row = mutableListOf()
            }
            else -> field.append(c)
        }
        i++
    }
    if (field.isNotEmpty() || row.isNotEmpty()) {
        row.add(field.toString())
        rows.add(row)
    }
    return rows.filter { r -> r.any { it.isNotBlank() } }
}

/** The parsed rows as aligned monospace text: first row is the header. */
internal fun csvToText(rows: List<List<String>>, maxRows: Int = 400): String {
    if (rows.isEmpty()) return ""
    val cols = rows.maxOf { it.size }.coerceAtMost(12)
    val widths = IntArray(cols) { c -> rows.take(60).maxOfOrNull { r -> (r.getOrNull(c) ?: "").length }?.coerceIn(1, 28) ?: 1 }
    return rows.take(maxRows).joinToString("\n") { r ->
        (0 until cols).joinToString(" │ ") { c ->
            (r.getOrNull(c) ?: "").replace("\n", " ").take(widths[c]).padEnd(widths[c])
        }
    }
}

// ── Subtitles ───────────────────────────────────────────────────────────────

internal data class SubtitleCue(val time: String, val text: String)

internal fun parseSubtitles(text: String): List<SubtitleCue> =
    text.replace("\r", "")
        .split(Regex("\\n\\s*\\n"))
        .mapNotNull { block ->
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) return@mapNotNull null
            val timeLine = lines.firstOrNull { it.contains("-->") }
            val time = timeLine?.let { line -> line.split("-->").joinToString(" → ") { it.trim() } } ?: ""
            val body = lines.filter { it != timeLine && !it.matches(Regex("\\d+")) }.joinToString("\n")
            if (body.isBlank()) null else SubtitleCue(time, body)
        }

// ── iCalendar ───────────────────────────────────────────────────────────────

internal data class CalendarEvent(
    val title: String,
    val start: String,
    val end: String?,
    val location: String?,
    val description: String?,
)

/** "20261230T090000Z" or "20261230" → "30 Dec 2026, 9:00 am" (as close as the value allows). */
internal fun formatIcsDate(raw: String): String {
    val value = raw.trim().removeSuffix("Z")
    return runCatching {
        val date = value.substring(0, 8)
        val datePart = "${date.substring(6, 8)}/${date.substring(4, 6)}/${date.substring(0, 4)}"
        if (value.length >= 13) {
            val time = value.substring(9, 13)
            "$datePart ${time.substring(0, 2)}:${time.substring(2, 4)}"
        } else {
            datePart
        }
    }.getOrDefault(raw)
}

internal fun parseIcs(text: String): List<CalendarEvent> {
    val unfolded = StringBuilder()
    text.replace("\r\n", "\n").lines().forEach { line ->
        if (line.startsWith(" ") || line.startsWith("\t")) unfolded.append(line.trim()) else unfolded.append('\n').append(line)
    }
    val events = mutableListOf<CalendarEvent>()
    var inEvent = false
    var title = ""
    var start = ""
    var end: String? = null
    var location: String? = null
    var description: String? = null
    unfolded.toString().split('\n').forEach { raw ->
        val line = raw.trim()
        when {
            line == "BEGIN:VEVENT" -> {
                inEvent = true
                title = ""
                start = ""
                end = null
                location = null
                description = null
            }
            line == "END:VEVENT" -> {
                if (inEvent) events += CalendarEvent(title.ifBlank { "Untitled event" }, start, end, location, description)
                inEvent = false
            }
            inEvent && line.contains(':') -> {
                val key = line.substringBefore(':').substringBefore(';')
                val value = line.substringAfter(':')
                when (key) {
                    "SUMMARY" -> title = value
                    "DTSTART" -> start = value
                    "DTEND" -> end = value
                    "LOCATION" -> location = value
                    "DESCRIPTION" -> description = value
                }
            }
        }
    }
    return events
}

// ── vCard ───────────────────────────────────────────────────────────────────

internal data class ContactCard(
    val name: String,
    val phones: List<String>,
    val emails: List<String>,
    val org: String?,
)

internal fun parseVcf(text: String): List<ContactCard> {
    val cards = mutableListOf<ContactCard>()
    var name = ""
    val phones = mutableListOf<String>()
    val emails = mutableListOf<String>()
    var org: String? = null
    text.replace("\r\n", "\n").lines().forEach { raw ->
        val line = raw.trim()
        when {
            line == "BEGIN:VCARD" -> {
                name = ""
                phones.clear()
                emails.clear()
                org = null
            }
            line == "END:VCARD" -> cards += ContactCard(name.ifBlank { "Unnamed contact" }, phones.toList(), emails.toList(), org)
            line.startsWith("FN") && line.contains(':') -> name = line.substringAfter(':')
            line.startsWith("TEL") && line.contains(':') -> phones += line.substringAfter(':')
            line.startsWith("EMAIL") && line.contains(':') -> emails += line.substringAfter(':')
            line.startsWith("ORG") && line.contains(':') -> org = line.substringAfter(':').replace(";", " · ")
        }
    }
    return cards
}

// ── .torrent (bencode) ──────────────────────────────────────────────────────

internal data class TorrentInfo(val name: String, val files: List<Pair<String, Long>>)

internal fun parseTorrent(bytes: ByteArray): TorrentInfo? {
    val text = bytes.toString(Charsets.ISO_8859_1)
    val nameMatch = Regex("4:name(\\d+):").find(text) ?: return null
    val nameLength = nameMatch.groupValues[1].toIntOrNull() ?: return null
    val nameStart = nameMatch.range.last + 1
    val name = text.substring(nameStart, (nameStart + nameLength).coerceAtMost(text.length))
    val files = mutableListOf<Pair<String, Long>>()
    Regex("6:lengthi(\\d+)e").findAll(text).forEach { match ->
        val length = match.groupValues[1].toLongOrNull() ?: 0L
        val after = text.substring(match.range.last + 1, (match.range.last + 500).coerceAtMost(text.length))
        val pathPart = after.substringAfter("4:pathl", "").substringBefore("e")
        val parts =
            Regex("(\\d+):").findAll(pathPart).mapNotNull { part ->
                val n = part.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                val from = part.range.last + 1
                pathPart.substring(from, (from + n).coerceAtMost(pathPart.length))
            }.toList()
        if (parts.isNotEmpty()) files += parts.joinToString("/") to length
    }
    return TorrentInfo(name, files)
}

// ── JSON and hex ────────────────────────────────────────────────────────────

internal fun prettyJson(text: String): String? {
    val element: JsonElement = runCatching { Json { isLenient = true }.parseToJsonElement(text) }.getOrNull() ?: return null
    return runCatching { Json { prettyPrint = true }.encodeToString(JsonElement.serializer(), element) }.getOrNull()
}

/** A classic hex dump: offset, sixteen bytes, ASCII. */
internal fun hexDump(bytes: ByteArray, limit: Int = 8192): String {
    val out = StringBuilder()
    val end = minOf(bytes.size, limit)
    var i = 0
    while (i < end) {
        val chunk = minOf(16, end - i)
        out.append(String.format("%08X  ", i))
        for (j in 0 until 16) out.append(if (j < chunk) String.format("%02X ", bytes[i + j]) else "   ")
        out.append(' ')
        for (j in 0 until chunk) {
            val b = bytes[i + j].toInt() and 0xFF
            out.append(if (b in 32..126) b.toChar() else '.')
        }
        out.append('\n')
        i += 16
    }
    return out.toString()
}
