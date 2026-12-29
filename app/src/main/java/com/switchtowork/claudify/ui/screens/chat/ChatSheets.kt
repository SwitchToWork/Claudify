package com.switchtowork.claudify.ui.screens.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.switchtowork.claudify.data.model.ChatFile
import com.switchtowork.claudify.data.model.ChatMessage
import com.switchtowork.claudify.data.model.MessageBlock
import com.switchtowork.claudify.data.model.Project
import com.switchtowork.claudify.ui.components.parseInstant
import com.switchtowork.claudify.ui.pebble.PebbleBadge
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleDivider
import com.switchtowork.claudify.ui.pebble.PebbleNavRow
import com.switchtowork.claudify.ui.pebble.PebbleEmpty
import com.switchtowork.claudify.ui.pebble.PebblePrimaryButton
import com.switchtowork.claudify.ui.pebble.PebbleSearchField
import com.switchtowork.claudify.ui.pebble.PebbleSheetHeader
import com.switchtowork.claudify.ui.pebble.PebbleTone
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The first line of a message, for the outline list and its search. */
private fun outlineSnippet(message: ChatMessage): String {
    val text = message.blocks.filterIsInstance<MessageBlock.Text>().joinToString(" ") { it.text }
    if (text.isNotBlank()) return text.replace('\n', ' ').trim()
    return when {
        message.blocks.any { it is MessageBlock.Thinking } -> "(thinking)"
        message.blocks.any { it is MessageBlock.Artifact } -> "(artifact)"
        message.blocks.any { it is MessageBlock.Tool } -> "(tool call)"
        message.files.isNotEmpty() -> "(${message.files.size} file(s))"
        else -> ""
    }
}

private fun outlineTime(iso: String?): String {
    val instant = parseInstant(iso) ?: return ""
    return DateTimeFormatter.ofPattern("h:mm a, d MMM").withZone(ZoneId.systemDefault()).format(instant)
}

/** The Claude app's Conversation outline: every message, searchable, tap to jump to it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationOutlineSheet(
    messages: List<ChatMessage>,
    onJump: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val pal = pebble
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val filtered =
        remember(messages, query) {
            messages.withIndex().filter { (_, message) ->
                query.isBlank() || outlineSnippet(message).contains(query, ignoreCase = true)
            }
        }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = pal.bg,
        shape = RoundedCornerShape(topStart = PebbleDim.card, topEnd = PebbleDim.card),
        dragHandle = null,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            PebbleSheetHeader(title = "Conversation outline", onClose = onDismiss)
            Box(Modifier.padding(horizontal = PebbleDim.gutter)) {
                PebbleSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Words from a message",
                )
            }
            Spacer(Modifier.height(10.dp))
            if (filtered.isEmpty()) {
                PebbleEmpty(
                    title = "No message matches",
                    message = "Try a different word.",
                    icon = PebblifyIcons.Search,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = PebbleDim.gutter),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered, key = { it.index }) { entry ->
                        OutlineRow(
                            message = entry.value,
                            onClick = {
                                onJump(entry.index)
                                onDismiss()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OutlineRow(message: ChatMessage, onClick: () -> Unit) {
    val pal = pebble
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PebbleDim.panel))
            .background(pal.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(if (message.isHuman) pal.chip else pal.soft),
            contentAlignment = Alignment.Center,
        ) {
            if (message.isHuman) {
                Text("You", style = PebbleType.tab, color = pal.muted)
            } else {
                Icon(PebblifyIcons.AutoAwesome, null, tint = pal.accent, modifier = Modifier.size(15.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (message.isHuman) "You" else "Claude",
                style = PebbleType.label,
                color = pal.muted,
            )
            Text(
                text = outlineSnippet(message).ifBlank { "…" },
                style = PebbleType.body.copy(fontSize = 15.sp),
                color = pal.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val time = outlineTime(message.createdAt)
            if (time.isNotBlank()) {
                Text(time, style = PebbleType.caption, color = pal.muted)
            }
        }
    }
}

/** The Claude app's Files sheet: every file the chat carries, each downloadable, or all at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatFilesSheet(
    files: List<ChatFile>,
    downloading: Set<String>,
    downloaded: Set<String>,
    onDownload: (ChatFile) -> Unit,
    onOpen: (ChatFile) -> Unit = onDownload,
    onDownloadAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val pal = pebble
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = pal.bg,
        shape = RoundedCornerShape(topStart = PebbleDim.card, topEnd = PebbleDim.card),
        dragHandle = null,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 14.dp),
        ) {
            PebbleSheetHeader(title = "Files", subtitle = "${files.size} file(s) in this chat", onClose = onDismiss)
            Column(
                Modifier.padding(horizontal = PebbleDim.gutter),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (files.isEmpty()) {
                    PebbleEmpty(
                        title = "No files in this chat",
                        message = "Files Claude produces, and files you attached, will be listed here.",
                        icon = PebblifyIcons.Folder,
                    )
                } else {
                    files.forEach { file ->
                        PebbleCard {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = file.downloadable) { onOpen(file) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(pal.soft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(PebblifyIcons.AttachFile, null, tint = pal.accentDeep, modifier = Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(file.name, style = PebbleType.row, color = pal.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        file.mime?.substringAfterLast('/')?.uppercase()?.ifBlank { null } ?: "FILE",
                                        style = PebbleType.caption,
                                        color = pal.muted,
                                    )
                                }
                                when {
                                    !file.downloadable -> PebbleBadge("Sent as text", tone = PebbleTone.Quiet)
                                    downloading.contains(file.id) -> Text("Saving…", style = PebbleType.label, color = pal.muted)
                                    downloaded.contains(file.id) -> Icon(PebblifyIcons.CheckCircle, "Downloaded", tint = pal.accent, modifier = Modifier.size(22.dp))
                                    else -> PebbleBadge("Download", icon = PebblifyIcons.Download, tone = PebbleTone.Accent)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    PebblePrimaryButton(
                        text = "Download ${files.size} file${if (files.size == 1) "" else "s"}",
                        onClick = onDownloadAll,
                        icon = PebblifyIcons.Download,
                    )
                }
            }
        }
    }
}

/** "Add to project": the projects this chat can be moved into. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectPickerSheet(
    projects: List<Project>,
    loading: Boolean,
    currentProjectUuid: String?,
    onPick: (Project) -> Unit,
    onDismiss: () -> Unit,
) {
    val pal = pebble
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = pal.bg,
        shape = RoundedCornerShape(topStart = PebbleDim.card, topEnd = PebbleDim.card),
        dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            PebbleSheetHeader(
                title = "Add to project",
                subtitle = "This chat will follow the project's instructions",
                onClose = onDismiss,
            )
            Box(Modifier.padding(horizontal = PebbleDim.gutter)) {
                when {
                    loading -> {
                        Text("Loading projects…", style = PebbleType.body, color = pal.muted, modifier = Modifier.padding(vertical = 12.dp))
                    }
                    projects.isEmpty() -> {
                        PebbleEmpty(
                            title = "No projects yet",
                            message = "Create one in the Projects tab, then come back here.",
                            icon = PebblifyIcons.Folder,
                        )
                    }
                    else -> {
                        PebbleCard {
                            projects.forEachIndexed { index, project ->
                                if (index > 0) PebbleDivider(startInset = PebbleDim.cardPad)
                                val current = project.uuid == currentProjectUuid
                                PebbleNavRow(
                                    title = project.name.ifBlank { "Untitled project" },
                                    subtitle = project.description?.takeIf { it.isNotBlank() } ?: if (current) "This chat is already here" else "No description",
                                    icon = PebblifyIcons.Folder,
                                    trailing = if (current) {
                                        { PebbleBadge("Current", tone = PebbleTone.Accent) }
                                    } else {
                                        null
                                    },
                                    onClick = { onPick(project) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
