package com.switchtowork.claudify.ui.screens.chat

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.switchtowork.claudify.data.model.ArtifactPreview
import com.switchtowork.claudify.data.model.ArtifactStore
import com.switchtowork.claudify.data.model.ChatFile
import com.switchtowork.claudify.data.model.ChatMessage
import com.switchtowork.claudify.data.model.FileViewerStore
import com.switchtowork.claudify.data.model.MessageBlock
import com.switchtowork.claudify.data.model.ModelCatalog
import com.switchtowork.claudify.data.model.PendingAttachment
import com.switchtowork.claudify.data.model.Project
import com.switchtowork.claudify.ui.LocalAppGraph
import com.switchtowork.claudify.ui.components.ConfirmDialog
import com.switchtowork.claudify.ui.components.ErrorLine
import com.switchtowork.claudify.ui.components.MarkdownText
import com.switchtowork.claudify.ui.components.ModelPickerSheet
import com.switchtowork.claudify.ui.components.PebbleActionSheet
import com.switchtowork.claudify.ui.components.SheetAction
import com.switchtowork.claudify.ui.components.TextInputDialog
import com.switchtowork.claudify.ui.components.MAX_ATTACHMENT_BYTES
import com.switchtowork.claudify.ui.components.RowIconButton
import com.switchtowork.claudify.ui.components.printChat
import com.switchtowork.claudify.ui.components.readAttachment
import com.switchtowork.claudify.ui.components.rememberSpeaker
import com.switchtowork.claudify.ui.pebble.PebbleBadge
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleEmpty
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePill
import com.switchtowork.claudify.ui.pebble.PebbleRoundButton
import com.switchtowork.claudify.ui.pebble.PebbleTone
import com.switchtowork.claudify.ui.pebble.PebbleMotion
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    vm: ChatViewModel,
    onBack: () -> Unit,
    onOpenArtifact: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenFile: () -> Unit = {},
) {
    val state = vm.state
    val pal = pebble
    val context = LocalContext.current

    // The live notification needs the notification permission on Android 13+; ask on the first send.
    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val askNotifyPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    // Opening the chat clears a finished 'Reply ready' live notification.
    LaunchedEffect(Unit) { vm.dismissLiveNotification() }

    // Tapping a file opens it in the in-app viewer; without a conversation (nothing sent yet) the
    // old behaviour stays and it downloads instead.
    val openFile: (ChatFile) -> Unit = { file ->
        val uuid = state.conversationUuid
        if (file.openable && (file.text != null || uuid != null)) {
            FileViewerStore.open(uuid, file)
            onOpenFile()
        } else {
            vm.downloadFile(context, file)
        }
    }
    val clipboard = LocalClipboardManager.current
    var input by rememberSaveable { mutableStateOf("") }
    var showModel by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showOutline by remember { mutableStateOf(false) }
    var showFiles by remember { mutableStateOf(false) }
    var showProjects by remember { mutableStateOf(false) }
    var projects by remember { mutableStateOf<List<Project>>(emptyList()) }
    var projectsLoading by remember { mutableStateOf(false) }
    var voiceMode by rememberSaveable { mutableStateOf(false) }
    var spokenUuid by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val graph = LocalAppGraph.current
    val speaker = rememberSpeaker()
    val allFiles = remember(state.messages) { state.messages.flatMap { it.files }.distinctBy { it.id } }

    LaunchedEffect(showProjects) {
        if (showProjects) {
            projectsLoading = true
            projects = runCatching { graph.projects.list() }.getOrDefault(emptyList())
            projectsLoading = false
        }
    }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            var failed = 0
            uris.forEach { uri ->
                val attachment = readAttachment(context, uri)
                if (attachment != null) vm.addAttachment(attachment) else failed++
            }
            if (failed > 0) {
                vm.note("$failed file(s) could not be read — files must be under ${MAX_ATTACHMENT_BYTES / (1024 * 1024)} MB.")
            }
        }

    val voiceLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (result.resultCode == Activity.RESULT_OK && !spoken.isNullOrBlank()) {
                if (voiceMode) {
                    // Voice mode: what you say is sent straight away and the reply is read back.
                    vm.send(spoken)
                } else {
                    input = if (input.isBlank()) spoken else input.trimEnd() + " " + spoken
                }
            }
        }

    fun startVoice() {
        val intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Claude")
            }
        runCatching { voiceLauncher.launch(intent) }
            .onFailure { vm.note("No speech recogniser is available on this phone.") }
    }

    // Voice mode reads each finished reply aloud once.
    LaunchedEffect(state.streaming, state.messages.lastOrNull()?.uuid, voiceMode) {
        if (!voiceMode || state.streaming) return@LaunchedEffect
        val last = state.messages.lastOrNull() ?: return@LaunchedEffect
        if (last.isHuman || last.uuid == spokenUuid) return@LaunchedEffect
        val text = last.blocks.filterIsInstance<MessageBlock.Text>().joinToString("\n\n") { it.text }
        if (text.isNotBlank()) {
            spokenUuid = last.uuid
            speaker.speak(last.uuid, text)
        }
    }

    // True while the reader is at (or one row from) the bottom of the chat. While streaming the
    // list only follows when this holds, so scrolling up to read is never yanked back down.
    val followingTail by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 2
        }
    }
    val tailLength =
        state.messages.lastOrNull()?.blocks?.sumOf { block ->
            when (block) {
                is MessageBlock.Text -> block.text.length
                is MessageBlock.Thinking -> block.text.length
                else -> 0
            }
        } ?: 0

    LaunchedEffect(state.messages.size, tailLength, state.streaming) {
        if (state.messages.isEmpty() || !followingTail) return@LaunchedEffect
        runCatching {
            if (state.streaming) {
                // Instant while text pours in (an animation restarted on every delta would stutter),
                // and offset far past the top so the list sits at its bottom — the live line in view.
                listState.scrollToItem(state.messages.lastIndex, scrollOffset = 100_000)
            } else {
                listState.animateScrollToItem(state.messages.lastIndex)
            }
        }
    }

    PebblePage {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding(),
        ) {
            PebbleTopBar(
                title = if (state.incognito && state.messages.isEmpty()) "Incognito chat" else state.title,
                eyebrow = ModelCatalog.labelFor(state.model),
                onBack = onBack,
                actions = {
                    PebbleRoundButton(
                        icon = PebblifyIcons.Waveform,
                        description = if (voiceMode) "Voice mode on" else "Voice mode",
                        onClick = {
                            voiceMode = !voiceMode
                            if (voiceMode) startVoice() else speaker.stop()
                        },
                        filled = voiceMode,
                        size = 40.dp,
                        iconSize = 18.dp,
                    )
                    PebbleRoundButton(PebblifyIcons.Add, "New chat", onNewChat, size = 40.dp, iconSize = 18.dp)
                    PebbleRoundButton(PebblifyIcons.More, "Chat options", { showMore = true }, size = 40.dp, iconSize = 18.dp)
                },
            )

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.loading && state.messages.isEmpty() -> {
                        Column(Modifier.padding(horizontal = PebbleDim.gutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            PebbleBadge("Loading this chat…", tone = PebbleTone.Quiet)
                        }
                    }
                    state.messages.isEmpty() -> {
                        EmptyChat(incognito = state.incognito, onSuggestion = { input = it })
                    }
                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = PebbleDim.gutter, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(
                                items = state.messages,
                                key = { it.uuid.ifBlank { it.hashCode().toString() } },
                            ) { message ->
                                MessageItem(
                                    message = message,
                                    streaming = state.streaming,
                                    liveActivity =
                                        if (state.streaming && message.uuid == state.messages.lastOrNull()?.uuid) {
                                            state.activity ?: "Working…"
                                        } else {
                                            null
                                        },
                                    onOpenArtifact = onOpenArtifact,
                                    downloading = state.downloading,
                                    downloaded = state.downloaded,
                                    onDownload = { file -> vm.downloadFile(context, file) },
                                    onOpenFile = openFile,
                                    speaking = speaker.speakingId == message.uuid,
                                    onSpeak = { text -> speaker.speak(message.uuid, text) },
                                    onRetry =
                                        if (!state.streaming && message.uuid == state.messages.lastOrNull()?.uuid && !message.isHuman) {
                                            vm::retry
                                        } else {
                                            null
                                        },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                            if (state.error != null) {
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ErrorLine(state.error)
                                        if (!state.streaming) {
                                            PebblePill(
                                                text = "Try again",
                                                onClick = vm::retry,
                                                icon = PebblifyIcons.Refresh,
                                            )
                                        }
                                    }
                                }
                            }
                            item { Spacer(Modifier.height(8.dp)) }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = state.notice != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                val notice = state.notice ?: ""
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PebbleDim.gutter)
                        .padding(bottom = 4.dp)
                        .clip(RoundedCornerShape(PebbleDim.pill))
                        .background(pal.panel)
                        .clickable { vm.dismissNotice() }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(PebblifyIcons.Info, null, tint = pal.muted, modifier = Modifier.size(16.dp))
                    Text(notice, style = PebbleType.caption, color = pal.ink, maxLines = 2)
                }
            }

            ChatComposer(
                value = input,
                onValueChange = { input = it },
                streaming = state.streaming,
                attachments = state.attachments,
                modelLabel = ModelCatalog.shortLabel(state.model),
                incognito = state.incognito,
                canToggleIncognito = state.messages.isEmpty(),
                onPickModel = { showModel = true },
                onToggleIncognito = vm::toggleIncognito,
                onAttach = { picker.launch(arrayOf("image/*", "text/*", "application/json", "application/pdf", "*/*")) },
                onRemoveAttachment = vm::removeAttachment,
                onSend = {
                    askNotifyPermission()
                    vm.send(input)
                    input = ""
                },
                onStop = vm::stop,
                onVoice = { startVoice() },
            )
        }
    }

    if (showModel) {
        ModelPickerSheet(
            models = ModelCatalog.webModels,
            selected = state.model,
            onSelect = vm::setModel,
            onDismiss = { showModel = false },
        )
    }

    if (showMore) {
        PebbleActionSheet(
            title = state.title,
            subtitle = ModelCatalog.labelFor(state.model),
            actions =
                buildList {
                    add(SheetAction(if (state.isStarred) "Unpin" else "Pin", if (state.isStarred) PebblifyIcons.StarFilled else PebblifyIcons.Star) { vm.toggleStar() })
                    add(SheetAction("Share", PebblifyIcons.Share) {
                        val intent =
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, transcript(state.messages))
                            }
                        runCatching { context.startActivity(Intent.createChooser(intent, "Share chat")) }
                    })
                    add(SheetAction("Rename", PebblifyIcons.Edit) { showRename = true })
                    add(SheetAction("Conversation outline", PebblifyIcons.List) { showOutline = true })
                    add(SheetAction("Find in chat", PebblifyIcons.Search) { showOutline = true })
                    add(SheetAction("Add to project", PebblifyIcons.Folder) { showProjects = true })
                    add(SheetAction("Print", PebblifyIcons.Article) { printChat(context, state.title, transcript(state.messages)) })
                    if (allFiles.isNotEmpty()) {
                        add(SheetAction("Files (${allFiles.size})", PebblifyIcons.Folder) { showFiles = true })
                    }
                    add(SheetAction("Copy transcript", PebblifyIcons.ContentCopy) {
                        clipboard.setText(AnnotatedString(transcript(state.messages)))
                    })
                    add(SheetAction("Delete chat", PebblifyIcons.Trash, danger = true) { showDelete = true })
                },
            onDismiss = { showMore = false },
        )
    }

    if (showRename) {
        TextInputDialog(
            title = "Rename chat",
            initial = state.title,
            confirmLabel = "Rename",
            onConfirm = { vm.rename(it) },
            onDismiss = { showRename = false },
        )
    }

    if (showDelete) {
        ConfirmDialog(
            title = "Delete this chat?",
            message = "It will be removed from your Claude account. This cannot be undone.",
            confirmLabel = "Delete",
            danger = true,
            onConfirm = { vm.deleteChat(onBack) },
            onDismiss = { showDelete = false },
        )
    }

    if (showOutline) {
        ConversationOutlineSheet(
            messages = state.messages,
            onJump = { index -> scope.launch { runCatching { listState.animateScrollToItem(index) } } },
            onDismiss = { showOutline = false },
        )
    }

    if (showFiles) {
        ChatFilesSheet(
            files = allFiles,
            downloading = state.downloading,
            downloaded = state.downloaded,
            onDownload = { file -> vm.downloadFile(context, file) },
            onOpen = openFile,
            onDownloadAll = { allFiles.filter { it.downloadable }.forEach { file -> vm.downloadFile(context, file) } },
            onDismiss = { showFiles = false },
        )
    }

    if (showProjects) {
        ProjectPickerSheet(
            projects = projects,
            loading = projectsLoading,
            currentProjectUuid = state.projectUuid,
            onPick = { project ->
                vm.moveToProject(project.uuid)
                showProjects = false
            },
            onDismiss = { showProjects = false },
        )
    }
}

private fun transcript(messages: List<ChatMessage>): String =
    messages.joinToString("\n\n") { message ->
        val who = if (message.isHuman) "You" else "Claude"
        val body =
            message.blocks.joinToString("\n\n") { block ->
                when (block) {
                    is MessageBlock.Text -> block.text
                    is MessageBlock.Thinking -> "(thinking)\n${block.text}"
                    is MessageBlock.Artifact -> "[Artifact: ${block.title}]\n${block.content}"
                    is MessageBlock.Tool -> "[${block.name}]"
                    is MessageBlock.Image -> "[Image: ${block.name}]"
                }
            }
        "$who:\n$body"
    }

@Composable
private fun EmptyChat(incognito: Boolean, onSuggestion: (String) -> Unit) {
    val pal = pebble
    Column(
        Modifier.fillMaxSize().padding(horizontal = PebbleDim.gutter),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(pal.soft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (incognito) PebblifyIcons.Hidden else PebblifyIcons.AutoAwesome,
                null,
                tint = pal.accent,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            if (incognito) "Incognito" else "What can I help with?",
            style = PebbleType.sheetTitle,
            color = pal.ink,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (incognito) {
                "Incognito chats stay out of your history and search, and aren't used to train Claude."
            } else {
                "Ask anything, attach a file, or open an artifact from the reply."
            },
            style = PebbleType.body,
            color = pal.muted,
            textAlign = TextAlign.Center,
        )
        if (!incognito) {
            Spacer(Modifier.height(22.dp))
            val suggestions =
                listOf(
                    "Explain this code like I am new to it",
                    "Draft a polite email asking for a refund",
                    "Plan a three-day trip to Kerala",
                )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                suggestions.forEach { text ->
                    PebblePill(text = text, onClick = { onSuggestion(text) })
                }
            }
        }
    }
}

@Composable
private fun MessageItem(
    message: ChatMessage,
    streaming: Boolean,
    liveActivity: String? = null,
    onOpenArtifact: (String) -> Unit,
    downloading: Set<String>,
    downloaded: Set<String>,
    onDownload: (ChatFile) -> Unit,
    onOpenFile: (ChatFile) -> Unit = {},
    speaking: Boolean = false,
    onSpeak: (String) -> Unit = {},
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val pal = pebble
    if (message.isHuman) {
        Row(
            modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            Column(
                Modifier
                    .widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(pal.soft)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                message.blocks.forEach { block ->
                    when (block) {
                        is MessageBlock.Text -> Text(block.text, style = PebbleType.body.copy(fontSize = 15.sp), color = pal.ink)
                        is MessageBlock.Image -> PebbleBadge("Image · ${block.name}", icon = PebblifyIcons.Image, tone = PebbleTone.Quiet)
                        else -> Unit
                    }
                }
                // What the user attached: the same cards as the reply's files, so their own uploads
                // open in the viewer too.
                message.files.forEach { file ->
                    FileCard(
                        file = file,
                        downloading = downloading.contains(file.id),
                        downloaded = downloaded.contains(file.id),
                        onDownload = { onDownload(file) },
                        onOpen = { onOpenFile(file) },
                    )
                }
            }
        }
        return
    }
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Box(
            Modifier
                .padding(top = 2.dp)
                .size(26.dp)
                .clip(CircleShape)
                .background(pal.soft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(PebblifyIcons.AutoAwesome, null, tint = pal.accent, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (message.blocks.isEmpty() && !streaming) {
                Text(
                    "No reply yet.",
                    style = PebbleType.body,
                    color = pal.muted,
                )
            }
            message.blocks.forEach { block ->
                BlockView(block, onOpenArtifact, live = liveActivity != null)
            }
            // The live line sits inside the streaming reply, so it is always in view as the reply grows.
            if (liveActivity != null) ActivityRow(liveActivity)
            // Files the reply produced or delivered, each one tap away from the Downloads folder.
            message.files.forEach { file ->
                FileCard(
                    file = file,
                    downloading = downloading.contains(file.id),
                    downloaded = downloaded.contains(file.id),
                    onDownload = { onDownload(file) },
                    onOpen = { onOpenFile(file) },
                )
            }
            val replyText = message.blocks.filterIsInstance<MessageBlock.Text>().joinToString("\n\n") { it.text }
            if (!streaming && replyText.isNotBlank()) {
                MessageActionsRow(
                    text = replyText,
                    speaking = speaking,
                    onSpeak = { onSpeak(replyText) },
                    onRetry = onRetry,
                )
            }
        }
    }
}

/** The quiet row under a reply: copy, share, read aloud, and try again for the latest answer. */
@Composable
private fun MessageActionsRow(
    text: String,
    speaking: Boolean,
    onSpeak: () -> Unit,
    onRetry: (() -> Unit)?,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        RowIconButton(
            icon = PebblifyIcons.ContentCopy,
            description = "Copy reply",
            onClick = { clipboard.setText(AnnotatedString(text)) },
        )
        RowIconButton(
            icon = PebblifyIcons.Share,
            description = "Share reply",
            onClick = {
                val intent =
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                runCatching { context.startActivity(Intent.createChooser(intent, "Share reply")) }
            },
        )
        RowIconButton(
            icon = if (speaking) PebblifyIcons.Stop else PebblifyIcons.Play,
            description = if (speaking) "Stop reading" else "Read aloud",
            onClick = onSpeak,
        )
        if (onRetry != null) {
            RowIconButton(
                icon = PebblifyIcons.Refresh,
                description = "Try again",
                onClick = onRetry,
            )
        }
    }
}

/** A file card: name, size, and a download button that saves it to Downloads. */
@Composable
private fun FileCard(
    file: ChatFile,
    downloading: Boolean,
    downloaded: Boolean,
    onDownload: () -> Unit,
    onOpen: () -> Unit = onDownload,
) {
    val pal = pebble
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PebbleDim.panel))
            .background(pal.panel)
            .clickable(enabled = file.openable, onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(pal.soft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(PebblifyIcons.Download, null, tint = pal.accentDeep, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(file.name, style = PebbleType.row, color = pal.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text =
                    listOfNotNull(
                        file.mime?.substringAfterLast('/')?.uppercase()?.takeIf { it.isNotBlank() },
                        formatBytes(file.sizeBytes).takeIf { it.isNotBlank() },
                    ).joinToString(" · ").ifBlank { "File" },
                style = PebbleType.caption,
                color = pal.muted,
            )
        }
        Spacer(Modifier.width(8.dp))
        when {
            !file.openable -> PebbleBadge("Sent as text", tone = PebbleTone.Quiet)
            downloading -> Text("Saving…", style = PebbleType.label, color = pal.muted)
            downloaded -> Icon(PebblifyIcons.CheckCircle, "Downloaded", tint = pal.accent, modifier = Modifier.size(22.dp))
            else -> PebbleBadge("Open", icon = PebblifyIcons.Article, tone = PebbleTone.Accent)
        }
    }
}

private fun formatBytes(size: Long?): String {
    if (size == null || size <= 0) return ""
    return when {
        size < 1024 -> "$size B"
        size < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f KB", size / 1024.0)
        else -> String.format(java.util.Locale.US, "%.1f MB", size / (1024.0 * 1024.0))
    }
}

@Composable
private fun BlockView(block: MessageBlock, onOpenArtifact: (String) -> Unit, live: Boolean = false) {
    when (block) {
        is MessageBlock.Text -> MarkdownText(block.text)
        is MessageBlock.Thinking -> ThinkingBlock(block.text, live = live)
        is MessageBlock.Artifact -> ArtifactCard(block) { onOpenArtifact(block.id) }
        is MessageBlock.Tool -> PebbleBadge(toolLabel(block.name), icon = PebblifyIcons.Bolt, tone = PebbleTone.Quiet)
        is MessageBlock.Image -> PebbleBadge(block.name, icon = PebblifyIcons.Image, tone = PebbleTone.Quiet)
    }
}

/** The live line under the reply while Claude works — what it is doing right now. */
@Composable
private fun ActivityRow(label: String) {
    val pal = pebble
    val transition = rememberInfiniteTransition(label = "activity")
    val pulse by
        transition.animateFloat(
            initialValue = 0.4f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 700), RepeatMode.Reverse),
            label = "activityPulse",
        )
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(pal.soft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(PebblifyIcons.AutoAwesome, null, tint = pal.accent, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(label, style = PebbleType.body, color = pal.muted, modifier = Modifier.alpha(pulse))
    }
}

private fun toolLabel(name: String): String =
    when (name) {
        "web_search" -> "Searched the web"
        "artifacts" -> "Artifact"
        else -> name.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

@Composable
private fun ThinkingBlock(text: String, live: Boolean = false) {
    val pal = pebble
    // Open while Claude is thinking so the text can be read as it arrives; a finished block
    // starts closed and opens on tap.
    var open by remember { mutableStateOf(live) }
    LaunchedEffect(live) { if (live) open = true }
    val rotation by animateFloatAsState(if (open) 90f else 0f, label = "thinkChevron")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PebbleDim.tile))
            .background(pal.panel),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PebblifyIcons.AutoAwesome, null, tint = pal.muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (live) "Thinking…" else "Thinking", style = PebbleType.label, color = pal.muted, modifier = Modifier.weight(1f))
            Icon(
                PebblifyIcons.Chevron,
                null,
                tint = pal.muted,
                modifier = Modifier.size(18.dp).rotate(rotation),
            )
        }
        AnimatedVisibility(visible = open) {
            Text(
                text,
                style = PebbleType.caption,
                color = pal.muted,
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
            )
        }
    }
}

/** The artifact a reply produced, as a card that opens the viewer. */
@Composable
fun ArtifactCard(artifact: MessageBlock.Artifact, onClick: () -> Unit) {
    val pal = pebble
    val kind = ArtifactStore.previewKind(artifact.type)
    val icon =
        when (kind) {
            ArtifactPreview.HTML, ArtifactPreview.SVG -> PebblifyIcons.Code
            ArtifactPreview.MARKDOWN -> PebblifyIcons.Article
            ArtifactPreview.CODE -> PebblifyIcons.Code
        }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PebbleDim.panel))
            .background(pal.panel)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(pal.soft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = pal.accentDeep, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(artifact.title, style = PebbleType.row, color = pal.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(typeLabel(artifact.type), style = PebbleType.caption, color = pal.muted)
        }
        Spacer(Modifier.width(8.dp))
        PebbleBadge("Open", tone = PebbleTone.Accent)
    }
}

private fun typeLabel(type: String): String =
    when {
        type.contains("html", true) -> "Web page"
        type.contains("svg", true) -> "SVG image"
        type.contains("markdown", true) -> "Markdown"
        else -> "Code"
    }

@Composable
private fun ChatComposer(
    value: String,
    onValueChange: (String) -> Unit,
    streaming: Boolean,
    attachments: List<PendingAttachment>,
    modelLabel: String,
    incognito: Boolean,
    canToggleIncognito: Boolean,
    onPickModel: () -> Unit,
    onToggleIncognito: () -> Unit,
    onAttach: () -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onVoice: () -> Unit,
) {
    val pal = pebble
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, bottom = 10.dp, top = 6.dp),
    ) {
        if (attachments.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                attachments.forEachIndexed { index, attachment ->
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(PebbleDim.pill))
                            .background(pal.chip)
                            .clickable { onRemoveAttachment(index) }
                            .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            if (attachment.isImage) PebblifyIcons.Image else PebblifyIcons.AttachFile,
                            null,
                            tint = pal.muted,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            attachment.name,
                            style = PebbleType.label,
                            color = pal.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 140.dp),
                        )
                        Icon(PebblifyIcons.Close, "Remove", tint = pal.muted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        // Every control in the composer shares one centre line: the attach pill inside the field, the
        // field itself, the mic and the send button. Bottom-alignment put the 40/44/48dp circles at
        // different heights, which is why the icons looked staggered.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(pal.card)
                    .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PebbleRoundButton(
                    icon = PebblifyIcons.AttachFile,
                    description = "Attach a file",
                    onClick = onAttach,
                    size = 40.dp,
                    iconSize = 20.dp,
                    modifier = Modifier.background(pal.card, CircleShape),
                )
                Spacer(Modifier.width(4.dp))
                Box(Modifier.weight(1f).padding(vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text("Message Claude…", style = PebbleType.body.copy(fontSize = 15.sp), color = pal.muted)
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        textStyle = PebbleType.body.copy(fontSize = 15.sp, color = pal.ink),
                        cursorBrush = SolidColor(pal.accent),
                        maxLines = 6,
                        keyboardOptions =
                            KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Default,
                            ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            PebbleRoundButton(
                icon = PebblifyIcons.Mic,
                description = "Speak to Claude",
                onClick = onVoice,
                size = 44.dp,
                iconSize = 20.dp,
            )
            Spacer(Modifier.width(6.dp))
            val sendActive = streaming || value.isNotBlank()
            val sendScale by animateFloatAsState(if (sendActive) 1f else 0.9f, PebbleMotion.Pop, label = "sendScale")
            Box(Modifier.graphicsLayer { scaleX = sendScale; scaleY = sendScale }) {
                PebbleRoundButton(
                    icon = if (streaming) PebblifyIcons.Stop else PebblifyIcons.ArrowUp,
                    description = if (streaming) "Stop" else "Send",
                    onClick = if (streaming) onStop else onSend,
                    filled = true,
                    enabled = sendActive,
                    size = 48.dp,
                    iconSize = 22.dp,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PebblePill(text = modelLabel, onClick = onPickModel, icon = PebblifyIcons.Chevron)
            if (canToggleIncognito) {
                PebblePill(
                    text = if (incognito) "Incognito on" else "Incognito",
                    selected = incognito,
                    onClick = onToggleIncognito,
                    icon = if (incognito) PebblifyIcons.Hidden else PebblifyIcons.Eye,
                )
            }
        }
    }
}
