package com.switchtowork.claudify.ui.screens.projects

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.switchtowork.claudify.data.model.ConversationSummary
import com.switchtowork.claudify.data.model.Project
import com.switchtowork.claudify.data.model.ProjectDoc
import com.switchtowork.claudify.data.model.ProjectFile
import com.switchtowork.claudify.data.repo.ChatRepository
import com.switchtowork.claudify.data.repo.ProjectsRepository
import com.switchtowork.claudify.ui.components.ConfirmDialog
import com.switchtowork.claudify.ui.components.ErrorLine
import com.switchtowork.claudify.ui.components.PebbleActionSheet
import com.switchtowork.claudify.ui.components.RowIconButton
import com.switchtowork.claudify.ui.components.SheetAction
import com.switchtowork.claudify.ui.components.TextInputDialog
import com.switchtowork.claudify.ui.components.readPickedFile
import com.switchtowork.claudify.ui.components.relativeTime
import com.switchtowork.claudify.ui.graphViewModel
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleDivider
import com.switchtowork.claudify.ui.pebble.PebbleEmpty
import com.switchtowork.claudify.ui.pebble.PebbleNavRow
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePill
import com.switchtowork.claudify.ui.pebble.PebbleRoundButton
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.launch

data class ProjectUiState(
    val loading: Boolean = true,
    val project: Project? = null,
    val docs: List<ProjectDoc> = emptyList(),
    /** Uploaded knowledge files (PDFs, images) — a separate list from the text docs. */
    val files: List<ProjectFile> = emptyList(),
    val uploading: Boolean = false,
    val chats: List<ConversationSummary> = emptyList(),
    val error: String? = null,
)

class ProjectViewModel(
    private val projects: ProjectsRepository,
    private val chats: ChatRepository,
    private val uuid: String,
) : ViewModel() {
    var state by mutableStateOf(ProjectUiState())
        private set

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            runCatching {
                val project = projects.get(uuid)
                val docs = projects.docs(uuid)
                val files = runCatching { projects.files(uuid) }.getOrDefault(emptyList())
                val chatList = chats.listConversations(limit = 50, projectUuid = uuid)
                Loaded(project, docs, files, chatList)
            }.onSuccess { loaded ->
                state =
                    state.copy(
                        loading = false,
                        project = loaded.project,
                        docs = loaded.docs,
                        files = loaded.files,
                        chats = loaded.chats,
                    )
            }.onFailure { e ->
                state = state.copy(loading = false, error = e.message ?: "Could not load this project.")
            }
        }
    }

    fun saveInstructions(text: String) {
        viewModelScope.launch {
            runCatching { projects.update(uuid, instructions = text) }
                .onSuccess { project -> state = state.copy(project = project) }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not save the instructions.") }
        }
    }

    fun rename(name: String, description: String? = null) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            runCatching { projects.update(uuid, name = clean, description = description) }
                .onSuccess { project -> state = state.copy(project = project) }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not rename this project.") }
        }
    }

    fun addDoc(fileName: String, content: String) {
        viewModelScope.launch {
            runCatching {
                projects.addDoc(uuid, fileName, content)
                projects.docs(uuid)
            }.onSuccess { docs -> state = state.copy(docs = docs) }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not add that document.") }
        }
    }

    fun deleteDoc(docUuid: String) {
        viewModelScope.launch {
            runCatching {
                projects.deleteDoc(uuid, docUuid)
                projects.docs(uuid)
            }.onSuccess { docs -> state = state.copy(docs = docs) }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not remove that document.") }
        }
    }

    /** Uploads a PDF or image into the project's knowledge, then refreshes the files list. */
    fun uploadFile(name: String, mime: String, bytes: ByteArray) {
        if (state.uploading) return
        state = state.copy(uploading = true, error = null)
        viewModelScope.launch {
            runCatching {
                projects.uploadFile(uuid, name, mime, bytes)
                projects.files(uuid)
            }.onSuccess { files -> state = state.copy(uploading = false, files = files) }
                .onFailure { e ->
                    state = state.copy(uploading = false, error = e.message ?: "Could not upload ${name}.")
                }
        }
    }

    fun deleteFile(fileUuid: String) {
        viewModelScope.launch {
            runCatching {
                projects.deleteFile(uuid, fileUuid)
                projects.files(uuid)
            }.onSuccess { files -> state = state.copy(files = files) }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not remove that file.") }
        }
    }

    fun deleteProject(onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { projects.delete(uuid) }
                .onSuccess { onDone() }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not delete this project.") }
        }
    }

    fun newChat(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            runCatching { chats.createConversation(name = "New chat", projectUuid = uuid) }
                .onSuccess { id -> onCreated(id) }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not start a chat in this project.") }
        }
    }
}

@Composable
fun ProjectScreen(
    uuid: String,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
) {
    val vm = graphViewModel { ProjectViewModel(it.projects, it.chats, uuid) }
    val state = vm.state

    LaunchedEffect(uuid) { if (state.project == null) vm.load() }

    var showMore by remember { mutableStateOf(false) }
    var showEditInstructions by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showAddDoc by remember { mutableStateOf(false) }
    var addDocStep by remember { mutableStateOf(0) }
    var docName by remember { mutableStateOf("") }
    var docToDelete by remember { mutableStateOf<ProjectDoc?>(null) }
    var fileToDelete by remember { mutableStateOf<ProjectFile?>(null) }
    var showDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            uris.forEach { uri ->
                readPickedFile(context, uri)?.let { picked ->
                    vm.uploadFile(picked.name, picked.mime, picked.bytes)
                }
            }
        }

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(
                title = state.project?.name ?: "Project",
                eyebrow = "Project",
                onBack = onBack,
                actions = {
                    PebbleRoundButton(
                        icon = PebblifyIcons.Add,
                        description = "New chat in this project",
                        onClick = { vm.newChat(onOpenChat) },
                        filled = true,
                    )
                    PebbleRoundButton(
                        icon = PebblifyIcons.More,
                        description = "Project options",
                        onClick = { showMore = true },
                        size = 40.dp,
                        iconSize = 18.dp,
                    )
                },
            )

            when {
                state.loading && state.project == null -> {
                    Text(
                        "Loading project…",
                        style = PebbleType.body,
                        color = pebble.muted,
                        modifier = Modifier.padding(horizontal = PebbleDim.gutter, vertical = 12.dp),
                    )
                }
                state.project == null -> {
                    Column(Modifier.padding(horizontal = PebbleDim.gutter)) {
                        ErrorLine(state.error ?: "Could not load this project.")
                        Spacer(Modifier.height(12.dp))
                        PebblePill(text = "Try again", onClick = vm::load, icon = PebblifyIcons.Refresh)
                    }
                }
                else -> {
                    val project = state.project
                    if (project != null) LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = PebbleDim.gutter, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (!project.description.isNullOrBlank()) {
                            item {
                                Text(
                                    project.description,
                                    style = PebbleType.body,
                                    color = pebble.muted,
                                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                                )
                            }
                        }

                        item {
                            Row(Modifier.padding(top = 8.dp)) {
                                Text("Instructions", style = PebbleType.section, color = pebble.muted, modifier = Modifier.weight(1f))
                                PebblePill(text = "Edit", onClick = { showEditInstructions = true }, icon = PebblifyIcons.Edit)
                            }
                        }
                        item {
                            PebbleCard {
                                Text(
                                    text = project.instructions?.takeIf { it.isNotBlank() } ?: "No instructions yet. Claude reads these at the start of every chat in this project.",
                                    style = if (project.instructions.isNullOrBlank()) PebbleType.body else PebbleType.body,
                                    color = if (project.instructions.isNullOrBlank()) pebble.muted else pebble.ink,
                                    modifier = Modifier.padding(PebbleDim.cardPad),
                                )
                            }
                        }

                        item {
                            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text("Knowledge", style = PebbleType.section, color = pebble.muted, modifier = Modifier.weight(1f))
                                PebblePill(
                                    text = if (state.uploading) "Uploading…" else "Upload file",
                                    onClick = { if (!state.uploading) filePicker.launch(arrayOf("*/*")) },
                                    icon = PebblifyIcons.AttachFile,
                                )
                                PebblePill(text = "Add text", onClick = { showAddDoc = true }, icon = PebblifyIcons.Add)
                            }
                        }
                        item {
                            if (state.docs.isEmpty() && state.files.isEmpty()) {
                                PebbleCard {
                                    Text(
                                        "Nothing here yet. Upload a PDF or image, or add text, and every chat in this project can use it.",
                                        style = PebbleType.body,
                                        color = pebble.muted,
                                        modifier = Modifier.padding(PebbleDim.cardPad),
                                    )
                                }
                            } else {
                                PebbleCard {
                                    state.docs.forEachIndexed { index, doc ->
                                        if (index > 0) PebbleDivider(startInset = PebbleDim.cardPad)
                                        PebbleNavRow(
                                            title = doc.fileName.ifBlank { "Untitled document" },
                                            subtitle = doc.content?.lineSequence()?.firstOrNull()?.take(90),
                                            icon = PebblifyIcons.Article,
                                            trailing = {
                                                RowIconButton(
                                                    icon = PebblifyIcons.Trash,
                                                    description = "Remove document",
                                                    onClick = { docToDelete = doc },
                                                )
                                            },
                                        )
                                    }
                                    state.files.forEachIndexed { index, file ->
                                        if (index > 0 || state.docs.isNotEmpty()) PebbleDivider(startInset = PebbleDim.cardPad)
                                        PebbleNavRow(
                                            title = file.fileName.ifBlank { "Untitled file" },
                                            subtitle = fileSubtitle(file),
                                            icon = if (file.fileKind == "image") PebblifyIcons.Image else PebblifyIcons.AttachFile,
                                            trailing = {
                                                RowIconButton(
                                                    icon = PebblifyIcons.Trash,
                                                    description = "Remove file",
                                                    onClick = { fileToDelete = file },
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Row(Modifier.padding(top = 14.dp)) {
                                Text("Chats in this project", style = PebbleType.section, color = pebble.muted, modifier = Modifier.weight(1f))
                            }
                        }
                        if (state.chats.isEmpty()) {
                            item {
                                PebbleEmpty(
                                    title = "No chats yet",
                                    message = "Start one with the + button: it will follow this project's instructions and know its documents.",
                                    icon = PebblifyIcons.Forum,
                                    actionLabel = "Start a chat",
                                    onAction = { vm.newChat(onOpenChat) },
                                )
                            }
                        } else {
                            item {
                                PebbleCard {
                                    state.chats.forEachIndexed { index, chat ->
                                        if (index > 0) PebbleDivider(startInset = PebbleDim.cardPad)
                                        PebbleNavRow(
                                            title = chat.name.ifBlank { "Untitled chat" },
                                            subtitle = relativeTime(chat.updatedAt).ifBlank { null },
                                            icon = PebblifyIcons.Forum,
                                            chevron = true,
                                            onClick = { onOpenChat(chat.uuid) },
                                        )
                                    }
                                }
                            }
                        }

                        if (state.error != null) {
                            item { ErrorLine(state.error, Modifier.padding(top = 10.dp)) }
                        }
                        item { Spacer(Modifier.height(28.dp)) }
                    }
                }
            }
        }
    }

    if (showMore) {
        PebbleActionSheet(
            title = state.project?.name ?: "Project",
            actions =
                listOf(
                    SheetAction("Rename project", PebblifyIcons.Edit) { showRename = true },
                    SheetAction("Delete project", PebblifyIcons.Trash, danger = true) { showDelete = true },
                ),
            onDismiss = { showMore = false },
        )
    }

    if (showRename) {
        TextInputDialog(
            title = "Rename project",
            initial = state.project?.name.orEmpty(),
            confirmLabel = "Rename",
            onConfirm = { vm.rename(it) },
            onDismiss = { showRename = false },
        )
    }

    if (showEditInstructions) {
        TextInputDialog(
            title = "Project instructions",
            initial = state.project?.instructions.orEmpty(),
            placeholder = "How should Claude answer in this project?",
            confirmLabel = "Save",
            singleLine = false,
            minLines = 4,
            onConfirm = { vm.saveInstructions(it) },
            onDismiss = { showEditInstructions = false },
        )
    }

    if (showAddDoc) {
        if (addDocStep == 0) {
            TextInputDialog(
                title = "Document name",
                initial = docName,
                placeholder = "e.g. Brand guide",
                confirmLabel = "Next",
                onConfirm = {
                    docName = it
                    addDocStep = 1
                },
                onDismiss = {
                    showAddDoc = false
                    addDocStep = 0
                    docName = ""
                },
            )
        } else {
            TextInputDialog(
                title = "Paste the text",
                initial = "",
                placeholder = "Paste the document's contents",
                confirmLabel = "Add",
                singleLine = false,
                minLines = 5,
                onConfirm = { content ->
                    vm.addDoc(docName, content)
                    showAddDoc = false
                    addDocStep = 0
                    docName = ""
                },
                onDismiss = {
                    showAddDoc = false
                    addDocStep = 0
                    docName = ""
                },
            )
        }
    }

    fileToDelete?.let { file ->
        ConfirmDialog(
            title = "Remove this file?",
            message = "“${file.fileName.ifBlank { "Untitled file" }}” will be removed from this project's knowledge.",
            confirmLabel = "Remove",
            danger = true,
            onConfirm = { vm.deleteFile(file.id) },
            onDismiss = { fileToDelete = null },
        )
    }

    docToDelete?.let { doc ->
        ConfirmDialog(
            title = "Remove this document?",
            message = "“${doc.fileName.ifBlank { "Untitled document" }}” will be removed from this project's knowledge.",
            confirmLabel = "Remove",
            danger = true,
            onConfirm = { vm.deleteDoc(doc.uuid) },
            onDismiss = { docToDelete = null },
        )
    }

    if (showDelete) {
        ConfirmDialog(
            title = "Delete this project?",
            message = "The project and its knowledge will be removed. Its chats stay in your chat list.",
            confirmLabel = "Delete",
            danger = true,
            onConfirm = { vm.deleteProject(onBack) },
            onDismiss = { showDelete = false },
        )
    }
}

private fun fileSubtitle(file: ProjectFile): String =
    listOfNotNull(
        (file.fileKind ?: file.mimeFromName()).replaceFirstChar { it.uppercase() }.takeIf { it.isNotBlank() },
        file.size?.let { size ->
            when {
                size < 1024 -> "$size B"
                size < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f KB", size / 1024.0)
                else -> String.format(java.util.Locale.US, "%.1f MB", size / (1024.0 * 1024.0))
            }
        },
    ).joinToString(" · ").ifBlank { "Knowledge file" }

private fun ProjectFile.mimeFromName(): String =
    when (fileName.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "PDF"
        "png" -> "Image"
        "jpg", "jpeg" -> "Image"
        "webp", "gif" -> "Image"
        else -> "File"
    }

/** What load() fetches in one go. */
private data class Loaded(
    val project: Project,
    val docs: List<ProjectDoc>,
    val files: List<ProjectFile>,
    val chats: List<ConversationSummary>,
)
