package com.switchtowork.claudify.ui.screens.fileviewer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.switchtowork.claudify.data.model.ChatFile
import com.switchtowork.claudify.data.model.FileViewerStore
import com.switchtowork.claudify.di.AppGraph
import com.switchtowork.claudify.ui.components.ErrorLine
import com.switchtowork.claudify.ui.components.MarkdownText
import com.switchtowork.claudify.ui.components.WebPreview
import com.switchtowork.claudify.ui.components.sanitizeFileName
import com.switchtowork.claudify.ui.components.saveToDownloads
import com.switchtowork.claudify.ui.graphViewModel
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleDivider
import com.switchtowork.claudify.ui.pebble.PebbleNavRow
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePill
import com.switchtowork.claudify.ui.pebble.PebbleRoundButton
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream

/** What kind of file the viewer is showing, from its extension and MIME type. */
enum class FileKind { IMAGE, PDF, TEXT, JSON, MARKDOWN, HTML, SVG, ZIP, DOC, SHEET, TABLE, SLIDES, EPUB, ARCHIVE, FONT, SUBTITLE, CALENDAR, CONTACTS, EMAIL, DATABASE, APK, TORRENT, AUDIO, VIDEO, OTHER }

internal val textExtensions =
    setOf(
        "txt", "csv", "tsv", "json", "xml", "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "css",
        "yml", "yaml", "log", "sh", "sql", "c", "cpp", "h", "rb", "go", "rs", "swift", "toml", "ini",
        "gradle", "properties", "conf", "bat", "ps1", "lua", "php", "pl", "dart", "vue", "svelte",
        "srt", "vtt", "ass", "ssa", "ics", "rst", "tex", "bib", "scss", "less", "graphql", "proto",
        "cmake", "groovy", "cmd", "cfg", "env", "lock", "diff", "patch", "nfo", "asc", "pem", "pub",
        "mht", "mbox", "m3u", "m3u8", "pls", "reg", "lrc", "obj", "mtl", "glsl", "hlsl", "zig", "nim",
        "ex", "exs", "erl", "clj", "hs", "vb", "cs", "asm", "jsonl", "ndjson", "editorconfig", "gitignore",
        "properties", "manifest", "txt",
    )

private val audioExtensions = setOf("mp3", "wav", "ogg", "m4a", "flac", "aac", "opus", "aiff", "aif", "wma", "m4b", "amr", "mid", "midi")
private val videoExtensions = setOf("mp4", "webm", "mkv", "mov", "3gp", "m4v", "ts", "flv", "wmv")

private const val MAX_TEXT_CHARS = 400_000
private const val MAX_ZIP_TEXT_BYTES = 300_000

fun kindOf(file: ChatFile): FileKind {
    val ext = file.name.substringAfterLast('.', "").lowercase()
    val mime = file.mime.orEmpty().lowercase()
    return when {
        mime.startsWith("image/svg") || ext in setOf("svg", "svgz") -> FileKind.SVG
        mime.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "avif") -> FileKind.IMAGE
        mime == "application/pdf" || ext == "pdf" -> FileKind.PDF
        ext in setOf("md", "markdown") -> FileKind.MARKDOWN
        ext in setOf("json", "geojson", "jsonl", "ndjson") -> FileKind.JSON
        ext in setOf("html", "htm", "xhtml") -> FileKind.HTML
        ext in setOf("docx", "doc", "odt", "odg", "rtf") -> FileKind.DOC
        ext in setOf("xlsx", "xlsm", "xls", "ods") -> FileKind.SHEET
        ext in setOf("csv", "tsv") -> FileKind.TABLE
        ext in setOf("pptx", "ppt", "odp") -> FileKind.SLIDES
        ext == "epub" -> FileKind.EPUB
        ext in setOf("ttf", "otf") -> FileKind.FONT
        ext in setOf("srt", "vtt") -> FileKind.SUBTITLE
        ext == "ics" -> FileKind.CALENDAR
        ext == "vcf" -> FileKind.CONTACTS
        ext in setOf("eml", "msg") -> FileKind.EMAIL
        ext in setOf("db", "sqlite", "sqlite3") -> FileKind.DATABASE
        ext == "apk" -> FileKind.APK
        ext == "torrent" -> FileKind.TORRENT
        ext in setOf("zip", "xapk", "apks", "jar", "aar", "whl", "ipa", "apkm", "obb") || mime.contains("zip") -> FileKind.ZIP
        ext in setOf("tar", "gz", "tgz", "bz2", "xz", "7z", "rar") -> FileKind.ARCHIVE
        mime.startsWith("audio/") || ext in audioExtensions -> FileKind.AUDIO
        mime.startsWith("video/") || ext in videoExtensions -> FileKind.VIDEO
        mime.startsWith("text/") || ext in textExtensions -> FileKind.TEXT
        else -> FileKind.OTHER
    }
}

private fun kindLabel(kind: FileKind): String =
    when (kind) {
        FileKind.IMAGE -> "Image"
        FileKind.PDF -> "PDF"
        FileKind.TEXT -> "Text"
        FileKind.MARKDOWN -> "Markdown"
        FileKind.HTML -> "Web page"
        FileKind.SVG -> "SVG image"
        FileKind.JSON -> "JSON"
        FileKind.ZIP -> "Archive"
        FileKind.DOC -> "Document"
        FileKind.SHEET -> "Spreadsheet"
        FileKind.TABLE -> "Table"
        FileKind.SLIDES -> "Slides"
        FileKind.EPUB -> "E-book"
        FileKind.ARCHIVE -> "Archive"
        FileKind.FONT -> "Font"
        FileKind.SUBTITLE -> "Subtitles"
        FileKind.CALENDAR -> "Calendar"
        FileKind.CONTACTS -> "Contacts"
        FileKind.EMAIL -> "Email"
        FileKind.DATABASE -> "Database"
        FileKind.APK -> "Android app"
        FileKind.TORRENT -> "Torrent"
        FileKind.AUDIO -> "Audio"
        FileKind.VIDEO -> "Video"
        FileKind.OTHER -> "Binary file"
    }

data class FileViewerUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val file: ChatFile? = null,
    val bytes: ByteArray? = null,
    val kind: FileKind = FileKind.OTHER,
    val notice: String? = null,
)

class FileViewerViewModel(private val graph: AppGraph) : ViewModel() {
    var state by mutableStateOf(FileViewerUiState())
        private set

    private var loadedKey: String? = null

    fun load(file: ChatFile?, conversationUuid: String?) {
        if (file == null) {
            state = FileViewerUiState(loading = false, error = "No file to open.")
            return
        }
        val key = file.id + "@" + (conversationUuid ?: "")
        if (key == loadedKey) return
        loadedKey = key
        state = FileViewerUiState(loading = true, file = file, kind = kindOf(file))
        // A file the user attached as text (or a pending upload that has not been refreshed yet)
        // already carries its content — no download needed.
        if (!file.downloadable) {
            val text = file.text
            state =
                if (text != null) {
                    state.copy(loading = false, bytes = text.toByteArray(Charsets.UTF_8))
                } else {
                    state.copy(loading = false, error = "This file has no content to open yet.")
                }
            return
        }
        viewModelScope.launch {
            runCatching { graph.chats.downloadFile(conversationUuid, file) }
                .onSuccess { bytes -> state = state.copy(loading = false, bytes = bytes) }
                .onFailure { e -> state = state.copy(loading = false, error = e.message ?: "Could not load this file.") }
        }
    }

    fun retry(conversationUuid: String?) {
        loadedKey = null
        load(state.file, conversationUuid)
    }

    fun download(context: Context) {
        val file = state.file ?: return
        val bytes = state.bytes ?: return
        graph.liveNotify.downloadStart(file.name)
        viewModelScope.launch {
            val where =
                withContext(Dispatchers.IO) {
                    runCatching {
                        saveToDownloads(context.applicationContext, file.name, file.mime ?: "application/octet-stream", bytes)
                    }.getOrNull()
                }
            if (where != null) graph.liveNotify.downloadDone(where) else graph.liveNotify.downloadFailed("Could not save ${file.name}.")
            state = state.copy(notice = where?.let { "Saved to $it" } ?: "Could not save this file.")
        }
    }

    fun share(context: Context, openWith: Boolean) {
        val file = state.file ?: return
        val bytes = state.bytes ?: return
        val ok = shareBytes(context, file.name, file.mime ?: "application/octet-stream", bytes, openWith)
        if (!ok) state = state.copy(notice = "No app on this phone can open that file.")
    }
}

/**
 * The in-app file viewer: whatever Claude hands over in a chat opens here — images, PDFs, text and
 * code, Markdown, HTML and SVG, ZIP archives (entries listed, text entries readable), audio, video —
 * and anything else gets Download / Share / "Open with another app".
 */
@Composable
fun FileViewerScreen(onBack: () -> Unit) {
    val vm = graphViewModel { FileViewerViewModel(it) }
    val context = LocalContext.current
    val file = FileViewerStore.file
    val conversationUuid = FileViewerStore.conversationUuid
    LaunchedEffect(file?.id, conversationUuid) { vm.load(file, conversationUuid) }
    val state = vm.state
    val pal = pebble

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(
                title = state.file?.name ?: "File",
                eyebrow = kindLabel(state.kind),
                onBack = onBack,
                actions = {
                    if (state.bytes != null) {
                        PebbleRoundButton(
                            icon = PebblifyIcons.Download,
                            description = "Download",
                            onClick = { vm.download(context) },
                            size = 40.dp,
                            iconSize = 18.dp,
                        )
                        PebbleRoundButton(
                            icon = PebblifyIcons.Share,
                            description = "Open with another app",
                            onClick = { vm.share(context, openWith = true) },
                            size = 40.dp,
                            iconSize = 18.dp,
                        )
                    }
                },
            )
            state.notice?.let { notice ->
                Text(
                    notice,
                    style = PebbleType.caption,
                    color = pal.muted,
                    modifier = Modifier.padding(horizontal = PebbleDim.gutter, vertical = 2.dp),
                )
            }
            val bytes = state.bytes
            val error = state.error
            when {
                state.loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Loading…", style = PebbleType.body, color = pal.muted)
                    }
                }
                error != null -> {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = PebbleDim.gutter, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ErrorLine(error)
                        PebblePill(text = "Try again", onClick = { vm.retry(conversationUuid) }, icon = PebblifyIcons.Refresh)
                    }
                }
                bytes != null -> {
                    FileBody(
                        kind = state.kind,
                        bytes = bytes,
                        name = state.file?.name ?: "file",
                        context = context,
                        onOpenWith = { vm.share(context, openWith = true) },
                    )
                }
                else -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Nothing to show.", style = PebbleType.body, color = pal.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun FileBody(kind: FileKind, bytes: ByteArray, name: String, context: Context, onOpenWith: () -> Unit) {
    when (kind) {
        FileKind.IMAGE -> ImageViewer(bytes, name)
        FileKind.PDF -> PdfViewer(context, bytes)
        FileKind.MARKDOWN -> {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PebbleDim.gutter)) {
                MarkdownText(bytes.toString(Charsets.UTF_8).take(MAX_TEXT_CHARS))
                Spacer(Modifier.height(24.dp))
            }
        }
        FileKind.HTML -> WebPreview(bytes.toString(Charsets.UTF_8), previewModifier())
        FileKind.SVG -> WebPreview(wrapSvg(bytes.toString(Charsets.UTF_8)), previewModifier())
        FileKind.TEXT -> TextFileViewer(bytes)
        FileKind.JSON -> TextFileViewer((prettyJson(bytes.toString(Charsets.UTF_8)) ?: bytes.toString(Charsets.UTF_8)).toByteArray())
        FileKind.TABLE -> TextFileViewer(csvToText(parseCsv(bytes.toString(Charsets.UTF_8), if (name.endsWith(".tsv", true)) '\t' else ',')).toByteArray())
        FileKind.SUBTITLE -> SubtitleViewer(parseSubtitles(bytes.toString(Charsets.UTF_8)))
        FileKind.CALENDAR -> CalendarViewer(parseIcs(bytes.toString(Charsets.UTF_8)))
        FileKind.CONTACTS -> ContactsViewer(parseVcf(bytes.toString(Charsets.UTF_8)))
        FileKind.EMAIL -> EmailViewer(parseEmail(bytes.toString(Charsets.UTF_8)))
        FileKind.DATABASE -> DatabaseViewer(context, bytes)
        FileKind.APK -> ApkViewer(context, bytes)
        FileKind.TORRENT -> TorrentViewer(parseTorrent(bytes))
        FileKind.ZIP -> ZipViewer(bytes)
        FileKind.DOC -> DocumentText(documentText(bytes, name))
        FileKind.SHEET -> DocumentText(sheetText(bytes, name))
        FileKind.SLIDES -> DocumentText(slidesText(bytes, name))
        FileKind.EPUB -> DocumentText(epubText(bytes))
        FileKind.ARCHIVE -> ArchiveViewer(bytes)
        FileKind.FONT -> FontPreview(context, bytes, name)
        FileKind.AUDIO -> AudioPlayer(context, bytes, name)
        FileKind.VIDEO -> VideoPlayer(context, bytes, name)
        FileKind.OTHER -> HexViewer(bytes, onOpenWith)
    }
}

@Composable
private fun SubtitleViewer(cues: List<SubtitleCue>) {
    val pal = pebble
    if (cues.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No subtitle cues in this file.", style = PebbleType.body, color = pal.muted)
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = PebbleDim.gutter, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(cues) { cue ->
            PebbleCard {
                Column(Modifier.fillMaxWidth().padding(horizontal = PebbleDim.cardPad, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (cue.time.isNotBlank()) Text(cue.time, style = PebbleType.caption, color = pal.accentDeep)
                    Text(cue.text, style = PebbleType.body, color = pal.ink)
                }
            }
        }
    }
}

@Composable
private fun CalendarViewer(events: List<CalendarEvent>) {
    val pal = pebble
    if (events.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No events in this calendar.", style = PebbleType.body, color = pal.muted)
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = PebbleDim.gutter, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(events) { event ->
            PebbleCard {
                Column(Modifier.fillMaxWidth().padding(horizontal = PebbleDim.cardPad, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(event.title, style = PebbleType.row, color = pal.ink)
                    if (event.start.isNotBlank()) {
                        Text(
                            listOfNotNull(formatIcsDate(event.start), event.end?.let { formatIcsDate(it) }).joinToString(" → "),
                            style = PebbleType.caption,
                            color = pal.accentDeep,
                        )
                    }
                    event.location?.takeIf { it.isNotBlank() }?.let { Text(it, style = PebbleType.caption, color = pal.muted) }
                    event.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = PebbleType.body, color = pal.muted) }
                }
            }
        }
    }
}

@Composable
private fun ContactsViewer(cards: List<ContactCard>) {
    val pal = pebble
    if (cards.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No contacts in this file.", style = PebbleType.body, color = pal.muted)
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = PebbleDim.gutter, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(cards) { card ->
            PebbleCard {
                Column(Modifier.fillMaxWidth().padding(horizontal = PebbleDim.cardPad, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(card.name, style = PebbleType.row, color = pal.ink)
                    card.org?.takeIf { it.isNotBlank() }?.let { Text(it, style = PebbleType.caption, color = pal.muted) }
                    card.phones.forEach { Text(it, style = PebbleType.body, color = pal.accentDeep) }
                    card.emails.forEach { Text(it, style = PebbleType.body, color = pal.accentDeep) }
                }
            }
        }
    }
}

private data class DbTable(val name: String, val rowCount: Int, val preview: String)

private fun readDatabase(context: Context, bytes: ByteArray): List<DbTable> {
    val out = mutableListOf<DbTable>()
    runCatching {
        val file = File(context.cacheDir, "viewer-db.sqlite").apply { writeBytes(bytes) }
        val db = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val tables = mutableListOf<String>()
            db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name", null).use { cursor ->
                while (cursor.moveToNext()) tables += cursor.getString(0)
            }
            tables.forEach { table ->
                val rows = mutableListOf<List<String>>()
                runCatching {
                    db.rawQuery("SELECT * FROM \"$table\" LIMIT 40", null).use { cursor ->
                        val columns = cursor.columnNames
                        rows += columns.toList()
                        while (cursor.moveToNext()) rows += columns.indices.map { i -> cursor.getString(i) ?: "NULL" }
                    }
                }
                val text = rows.joinToString("\n") { r -> r.joinToString(" │ ") { it.replace("\n", " ").take(60) } }
                out += DbTable(table, (rows.size - 1).coerceAtLeast(0), text)
            }
        } finally {
            db.close()
        }
    }
    return out
}

@Composable
private fun DatabaseViewer(context: Context, bytes: ByteArray) {
    val pal = pebble
    val tables = remember(bytes) { readDatabase(context, bytes) }
    var selected by remember { mutableStateOf<DbTable?>(null) }
    val current = selected
    if (current != null) {
        Column(Modifier.fillMaxSize().padding(horizontal = PebbleDim.gutter)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PebblePill(text = "All tables", onClick = { selected = null }, icon = PebblifyIcons.ArrowBackIosNew)
                Text(current.name, style = PebbleType.row, color = pal.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            TextFileViewer(current.preview.toByteArray())
        }
        return
    }
    if (tables.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No tables could be read from this database.", style = PebbleType.body, color = pal.muted)
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = PebbleDim.gutter, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(tables) { table ->
            PebbleCard {
                PebbleNavRow(
                    title = table.name,
                    subtitle = if (table.rowCount == 1) "1 row · tap to read" else "${table.rowCount} rows · tap to read",
                    icon = PebblifyIcons.List,
                    chevron = true,
                    onClick = { selected = table },
                )
            }
        }
    }
}

private fun readApk(context: Context, bytes: ByteArray): List<Pair<String, String>> =
    runCatching {
        val file = File(context.cacheDir, "viewer.apk").apply { writeBytes(bytes) }
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(file.absolutePath, 0) ?: return emptyList()
        val app = info.applicationInfo
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        listOf(
            "App" to (app?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() } ?: info.packageName),
            "Package" to info.packageName,
            "Version" to "${info.versionName ?: "—"} ($versionCode)",
            "Min SDK" to (app?.minSdkVersion?.toString() ?: "—"),
            "Target SDK" to (app?.targetSdkVersion?.toString() ?: "—"),
            "Permissions" to (info.requestedPermissions?.size ?: 0).toString(),
        )
    }.getOrDefault(emptyList())

@Composable
private fun ApkViewer(context: Context, bytes: ByteArray) {
    val pal = pebble
    val facts = remember(bytes) { readApk(context, bytes) }
    if (facts.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("This package could not be read.", style = PebbleType.body, color = pal.muted)
        }
        return
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PebbleDim.gutter),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PebbleCard {
            Column(Modifier.fillMaxWidth()) {
                facts.forEachIndexed { index, (label, value) ->
                    if (index > 0) PebbleDivider(startInset = PebbleDim.cardPad)
                    Row(Modifier.fillMaxWidth().padding(horizontal = PebbleDim.cardPad, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = PebbleType.body, color = pal.muted, modifier = Modifier.weight(1f))
                        Text(value, style = PebbleType.row, color = pal.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("This is the installable package — the top-bar Share button hands it to the system installer or another app.", style = PebbleType.caption, color = pal.muted)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun TorrentViewer(info: TorrentInfo?) {
    val pal = pebble
    if (info == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("This torrent file could not be read.", style = PebbleType.body, color = pal.muted)
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = PebbleDim.gutter, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            PebbleCard {
                Column(Modifier.fillMaxWidth().padding(horizontal = PebbleDim.cardPad, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(info.name, style = PebbleType.row, color = pal.ink)
                    Text(
                        if (info.files.isEmpty()) "Single file torrent" else "${info.files.size} files · ${formatSize(info.files.sumOf { it.second })}",
                        style = PebbleType.caption,
                        color = pal.muted,
                    )
                }
            }
        }
        items(info.files) { (path, length) ->
            PebbleCard {
                PebbleNavRow(title = path, subtitle = formatSize(length), icon = PebblifyIcons.AttachFile)
            }
        }
    }
}

/** Anything binary: a hex dump of the first 8 KB, with the way out to another app at the top. */
@Composable
private fun HexViewer(bytes: ByteArray, onOpenWith: () -> Unit) {
    val pal = pebble
    Column(Modifier.fillMaxSize().padding(horizontal = PebbleDim.gutter)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "${bytes.size} bytes · hex dump of the first ${minOf(bytes.size, 8192)}",
                style = PebbleType.caption,
                color = pal.muted,
                modifier = Modifier.weight(1f),
            )
            PebblePill(text = "Open with another app", onClick = onOpenWith, icon = PebblifyIcons.Share)
        }
        Spacer(Modifier.height(8.dp))
        TextFileViewer(hexDump(bytes).toByteArray(Charsets.UTF_8))
    }
}

private fun documentText(bytes: ByteArray, name: String): String? =
    when (name.substringAfterLast('.', "").lowercase()) {
        "docx" -> docxText(bytes)
        "odt", "odg" -> odfText(bytes)
        "rtf" -> rtfText(bytes)
        "doc" -> legacyOfficeText(bytes)
        else -> null
    }

private fun sheetText(bytes: ByteArray, name: String): String? =
    when (name.substringAfterLast('.', "").lowercase()) {
        "xlsx", "xlsm" -> xlsxText(bytes)
        "ods" -> odfText(bytes)
        "xls" -> legacyOfficeText(bytes)
        else -> bytes.toString(Charsets.UTF_8).take(MAX_TEXT_CHARS)
    }

private fun slidesText(bytes: ByteArray, name: String): String? =
    when (name.substringAfterLast('.', "").lowercase()) {
        "pptx" -> pptxText(bytes)
        "odp" -> odfText(bytes)
        "ppt" -> legacyOfficeText(bytes)
        else -> null
    }

@Composable
private fun EmailViewer(mail: EmailMessage) {
    val pal = pebble
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PebbleDim.gutter),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PebbleCard {
            Column(Modifier.fillMaxWidth()) {
                val facts =
                    listOfNotNull(
                        mail.subject?.let { "Subject" to it },
                        mail.from?.let { "From" to it },
                        mail.to?.let { "To" to it },
                        mail.date?.let { "Date" to it },
                    )
                facts.forEachIndexed { index, (label, value) ->
                    if (index > 0) PebbleDivider(startInset = PebbleDim.cardPad)
                    Row(Modifier.fillMaxWidth().padding(horizontal = PebbleDim.cardPad, vertical = 12.dp)) {
                        Text(label, style = PebbleType.body, color = pal.muted, modifier = Modifier.width(64.dp))
                        Text(value, style = PebbleType.body, color = pal.ink, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        if (mail.body.isNotBlank()) {
            MarkdownText(mail.body.take(MAX_TEXT_CHARS))
        } else {
            Text("This message has no readable body.", style = PebbleType.body, color = pal.muted)
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** A document pulled out of docx / xlsx / pptx / odt / epub as readable text. */
@Composable
private fun DocumentText(text: String?) {
    val pal = pebble
    if (text.isNullOrBlank()) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = PebbleDim.gutter),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("This document could not be read in the app", style = PebbleType.sheetTitle, color = pal.ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                "The text of this document could not be pulled out — use Open with another app in the top bar.",
                style = PebbleType.body,
                color = pal.muted,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PebbleDim.gutter)) {
        Text(text, style = PebbleType.body, color = pal.ink)
        Spacer(Modifier.height(24.dp))
    }
}

/** A font file shown in its own face: title, alphabet, digits and punctuation. */
@Composable
private fun FontPreview(context: Context, bytes: ByteArray, name: String) {
    val pal = pebble
    val typeface =
        remember(bytes) {
            runCatching {
                val file = File(context.cacheDir, "viewer-font.ttf").apply { writeBytes(bytes) }
                android.graphics.Typeface.createFromFile(file)
            }.getOrNull()
        }
    if (typeface == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("This font could not be loaded.", style = PebbleType.body, color = pal.muted)
        }
        return
    }
    val family = remember(typeface) { FontFamily(typeface) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PebbleDim.gutter),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(name, style = PebbleType.caption, color = pal.muted)
        Text("The quick brown fox jumps over the lazy dog", style = PebbleType.title, color = pal.ink, fontFamily = family)
        Text("ABCDEFGHIJKLMNOPQRSTUVWXYZ\nabcdefghijklmnopqrstuvwxyz\n0123456789 !?&@#%", style = PebbleType.body, color = pal.ink, fontFamily = family)
        Text("Claudify · font preview", style = PebbleType.sheetTitle, color = pal.ink, fontFamily = family)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ImageViewer(bytes: ByteArray, name: String) {
    val bitmap = remember(bytes) { runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() }
    if (bitmap != null) {
        Box(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(PebbleDim.gutter),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(PebbleDim.tile)),
            )
        }
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("This image could not be decoded.", style = PebbleType.body, color = pebble.muted)
        }
    }
}

/** Holds a PdfRenderer open for as long as the screen is composed. */
private class PdfHolder(context: Context, bytes: ByteArray) {
    private val file = File(context.cacheDir, "claudify-viewer.pdf").apply { writeBytes(bytes) }
    private val descriptor: ParcelFileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(descriptor)
    val count: Int get() = renderer.pageCount

    fun render(index: Int, targetWidth: Int = 1000): androidx.compose.ui.graphics.ImageBitmap? =
        runCatching {
            val page = renderer.openPage(index)
            try {
                val scale = targetWidth.toFloat() / page.width
                val height = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(targetWidth, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap.asImageBitmap()
            } finally {
                page.close()
            }
        }.getOrNull()

    fun close() {
        runCatching { renderer.close() }
        runCatching { descriptor.close() }
    }
}

@Composable
private fun PdfViewer(context: Context, bytes: ByteArray) {
    val holder = remember(bytes) { runCatching { PdfHolder(context, bytes) }.getOrNull() }
    DisposableEffect(holder) { onDispose { holder?.close() } }
    if (holder == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("This PDF could not be opened.", style = PebbleType.body, color = pebble.muted)
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(PebbleDim.gutter),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(holder.count) { index ->
            val page = remember(index) { holder.render(index) }
            if (page != null) {
                Image(
                    bitmap = page,
                    contentDescription = "Page ${index + 1}",
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                )
            }
        }
    }
}

@Composable
private fun TextFileViewer(bytes: ByteArray) {
    val pal = pebble
    val text = remember(bytes) { bytes.toString(Charsets.UTF_8).take(MAX_TEXT_CHARS) }
    Box(
        Modifier
            .fillMaxSize()
            .padding(horizontal = PebbleDim.gutter)
            .clip(RoundedCornerShape(PebbleDim.tile))
            .background(pal.panel),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            Text(
                text = text,
                style = PebbleType.body.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp),
                color = pal.ink,
            )
        }
    }
}

private fun previewModifier(): Modifier =
    Modifier.fillMaxSize().padding(horizontal = PebbleDim.gutter).clip(RoundedCornerShape(PebbleDim.tile))

private fun wrapSvg(svg: String): String =
    "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
        "<style>html,body{margin:0;height:100%;background:#fff;display:flex;align-items:center;justify-content:center}" +
        "svg{max-width:100%;max-height:100%}</style></head><body>$svg</body></html>"

internal data class ZipEntryInfo(val name: String, val size: Long, val text: String?, val isDir: Boolean)

private fun readZip(bytes: ByteArray): List<ZipEntryInfo> {
    val out = mutableListOf<ZipEntryInfo>()
    runCatching {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val dir = entry.isDirectory
                var text: String? = null
                if (!dir && entry.size in 0..MAX_ZIP_TEXT_BYTES.toLong()) {
                    val ext = entry.name.substringAfterLast('.', "").lowercase()
                    if (ext in textExtensions || ext in setOf("md", "markdown", "html", "htm", "svg")) {
                        text = runCatching { zip.readBytes().toString(Charsets.UTF_8) }.getOrNull()
                    }
                }
                out += ZipEntryInfo(entry.name, entry.size, text, dir)
                entry = zip.nextEntry
            }
        }
    }
    return out
}

@Composable
private fun ZipViewer(bytes: ByteArray) {
    val entries = remember(bytes) { readZip(bytes) }
    ArchiveList(entries)
}

@Composable
private fun ArchiveViewer(bytes: ByteArray) {
    val entries = remember(bytes) { archiveEntries(bytes) }
    ArchiveList(entries)
}

/** One archive browser for ZIP, APK/JAR, tar, tar.gz and gz: entries listed, text entries readable. */
@Composable
private fun ArchiveList(entries: List<ZipEntryInfo>) {
    val pal = pebble
    var selected by remember(entries) { mutableStateOf<ZipEntryInfo?>(null) }
    val current = selected
    if (current != null && current.text != null) {
        Column(Modifier.fillMaxSize().padding(horizontal = PebbleDim.gutter)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PebblePill(text = "All files", onClick = { selected = null }, icon = PebblifyIcons.ArrowBackIosNew)
                Text(
                    current.name.substringAfterLast('/'),
                    style = PebbleType.row,
                    color = pal.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            TextFileViewer(current.text.toByteArray(Charsets.UTF_8))
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = PebbleDim.gutter, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            Text(
                text = if (entries.isEmpty()) "This archive is empty." else "${entries.size} entries in this archive",
                style = PebbleType.caption,
                color = pal.muted,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
            )
        }
        items(entries) { entry ->
            PebbleCard {
                PebbleNavRow(
                    title = entry.name,
                    subtitle =
                        when {
                            entry.isDir -> "Folder"
                            entry.text != null -> "Text · tap to read"
                            else -> formatSize(entry.size)
                        },
                    icon = if (entry.isDir) PebblifyIcons.Folder else PebblifyIcons.AttachFile,
                    chevron = entry.text != null,
                    onClick = if (entry.text != null) ({ selected = entry }) else null,
                )
            }
        }
    }
}

@Composable
private fun AudioPlayer(context: Context, bytes: ByteArray, name: String) {
    val pal = pebble
    val uri = remember(bytes) { writeShared(context, name, bytes) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { runCatching { player?.release() } } }

    fun toggle() {
        if (uri == null) return
        if (playing) {
            runCatching { player?.pause() }
            playing = false
            return
        }
        val ready =
            player ?: runCatching {
                MediaPlayer().apply {
                    setDataSource(context, uri)
                    prepare()
                    setOnCompletionListener { playing = false }
                }
            }.getOrNull()
        if (ready != null) {
            player = ready
            runCatching { ready.start() }
            playing = true
        }
    }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PebbleRoundButton(
            icon = if (playing) PebblifyIcons.Pause else PebblifyIcons.Play,
            description = if (playing) "Pause" else "Play",
            onClick = { toggle() },
            filled = true,
            size = 72.dp,
            iconSize = 30.dp,
        )
        Spacer(Modifier.height(14.dp))
        Text(name, style = PebbleType.body, color = pal.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun VideoPlayer(context: Context, bytes: ByteArray, name: String) {
    val uri = remember(bytes) { writeShared(context, name, bytes) }
    if (uri == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Could not prepare this video.", style = PebbleType.body, color = pebble.muted)
        }
        return
    }
    AndroidView(
        modifier = Modifier.fillMaxSize().padding(PebbleDim.gutter).clip(RoundedCornerShape(PebbleDim.tile)),
        factory = { ctx ->
            VideoView(ctx).apply {
                setVideoURI(uri)
                setMediaController(MediaController(ctx))
                start()
            }
        },
    )
}

@Composable
private fun OtherFileViewer(onOpenWith: () -> Unit) {
    val pal = pebble
    Column(
        Modifier.fillMaxSize().padding(horizontal = PebbleDim.gutter),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(pal.soft), contentAlignment = Alignment.Center) {
            Icon(PebblifyIcons.AttachFile, null, tint = pal.accentDeep, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("No built-in preview for this file type", style = PebbleType.sheetTitle, color = pal.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            "You can still download it or hand it to another app on the phone.",
            style = PebbleType.body,
            color = pal.muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        PebblePill(text = "Open with another app", onClick = onOpenWith, icon = PebblifyIcons.Share)
    }
}

private fun formatSize(size: Long): String =
    when {
        size <= 0 -> ""
        size < 1024 -> "$size B"
        size < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", size / 1024.0)
        else -> String.format(Locale.US, "%.1f MB", size / (1024.0 * 1024.0))
    }

/** Writes the bytes into the app's cache and returns a shareable content:// URI. */
private fun writeShared(context: Context, name: String, bytes: ByteArray): Uri? =
    runCatching {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, sanitizeFileName(name))
        file.writeBytes(bytes)
        FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
    }.getOrNull()

private fun shareBytes(context: Context, name: String, mime: String, bytes: ByteArray, openWith: Boolean): Boolean {
    val uri = writeShared(context, name, bytes) ?: return false
    return runCatching {
        val intent =
            Intent(if (openWith) Intent.ACTION_VIEW else Intent.ACTION_SEND).apply {
                setDataAndType(uri, mime)
                if (!openWith) putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        context.startActivity(if (openWith) intent else Intent.createChooser(intent, "Share file").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
}
