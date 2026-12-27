package com.switchtowork.claudify.data.update

/** One line of a changelog: an optional bold lead-in and the rest of the sentence. */
data class ReleaseNoteItem(
    val bold: String?,
    val text: String,
)

data class ReleaseNoteSection(
    val title: String,
    val items: List<ReleaseNoteItem>,
)

/** A parsed changelog: "# 1.0.0", "DATE: 2026-12-27", "## Section" and "- **Lead.** rest" lines. */
data class ReleaseNote(
    val title: String,
    val date: String? = null,
    val sections: List<ReleaseNoteSection> = emptyList(),
)

fun parseReleaseNotes(markdown: String): ReleaseNote {
    var title = ""
    var date: String? = null
    val sections = mutableListOf<ReleaseNoteSection>()
    var sectionTitle: String? = null
    val items = mutableListOf<ReleaseNoteItem>()

    fun flush() {
        val current = sectionTitle
        if (current != null && items.isNotEmpty()) sections += ReleaseNoteSection(current, items.toList())
        items.clear()
    }

    markdown.lineSequence().forEach { raw ->
        val line = raw.trim()
        when {
            line.startsWith("## ") -> {
                flush()
                sectionTitle = line.removePrefix("## ").trim()
            }
            line.startsWith("# ") -> title = line.removePrefix("# ").trim()
            line.startsWith("DATE:") -> date = line.removePrefix("DATE:").trim()
            line.startsWith("- ") -> items += parseItem(line.removePrefix("- ").trim())
        }
    }
    flush()
    return ReleaseNote(title = title, date = date, sections = sections)
}

private fun parseItem(body: String): ReleaseNoteItem {
    if (body.startsWith("**")) {
        val end = body.indexOf("**", 2)
        if (end > 2) {
            val bold = body.substring(2, end).trimEnd('.', ':')
            val rest = body.substring(end + 2).trimStart(' ', '.', ':', '—', '-')
            return ReleaseNoteItem(bold = bold, text = rest)
        }
    }
    return ReleaseNoteItem(bold = null, text = body)
}
