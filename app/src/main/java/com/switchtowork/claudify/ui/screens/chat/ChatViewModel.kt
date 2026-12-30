package com.switchtowork.claudify.ui.screens.chat

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.switchtowork.claudify.data.model.ApiImage
import com.switchtowork.claudify.data.model.ApiTurn
import com.switchtowork.claudify.data.model.ArtifactStore
import com.switchtowork.claudify.data.model.ChatFile
import com.switchtowork.claudify.data.model.ChatMessage
import com.switchtowork.claudify.data.model.MessageBlock
import com.switchtowork.claudify.data.notify.LiveActivityNotifier
import com.switchtowork.claudify.data.model.PendingAttachment
import com.switchtowork.claudify.data.remote.BlockKind
import com.switchtowork.claudify.data.remote.StreamEvent
import com.switchtowork.claudify.data.remote.TextAttachment
import com.switchtowork.claudify.data.repo.ChatRepository
import com.switchtowork.claudify.data.repo.presentFilesFrom
import com.switchtowork.claudify.data.repo.parseArtifactInput
import com.switchtowork.claudify.data.settings.SettingsStore
import com.switchtowork.claudify.ui.components.saveToDownloads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.util.UUID

data class ChatUiState(
    val loading: Boolean = false,
    val title: String = "New chat",
    val model: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val streaming: Boolean = false,
    val error: String? = null,
    val incognito: Boolean = false,
    val isStarred: Boolean = false,
    val projectUuid: String? = null,
    val attachments: List<PendingAttachment> = emptyList(),
    /** File uuids whose download is running, and those already saved to Downloads. */
    val downloading: Set<String> = emptySet(),
    val downloaded: Set<String> = emptySet(),
    /** A one-line message about a download, shown above the composer. */
    val notice: String? = null,
    /** What Claude is doing right now while a reply streams: "Thinking…", "Searching the web…". */
    val activity: String? = null,
    /** The conversation this chat belongs to — the file viewer needs it to fetch sandbox files. */
    val conversationUuid: String? = null,
)

class ChatViewModel(
    private val repo: ChatRepository,
    private val settings: SettingsStore,
    startUuid: String?,
    private val liveNotify: LiveActivityNotifier? = null,
) : ViewModel() {
    private var conversationUuid: String? = startUuid?.takeIf { it.isNotBlank() && it != NEW_CHAT }
    private var leafUuid: String? = null
    private var incognitoChat: Boolean = false
    private var sendJob: Job? = null
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    var state by mutableStateOf(ChatUiState(model = settings.defaultModel, conversationUuid = conversationUuid))
        private set

    init {
        if (conversationUuid != null) {
            load()
        } else {
            incognitoChat = settings.incognitoByDefault
            state = state.copy(incognito = incognitoChat)
        }
    }

    private fun load() {
        val uuid = conversationUuid ?: return
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            runCatching { repo.getConversation(uuid) }
                .onSuccess { thread ->
                    leafUuid = thread.leafMessageUuid
                    state =
                        state.copy(
                            loading = false,
                            title = thread.name,
                            model = thread.model?.takeIf { it.isNotBlank() } ?: state.model,
                            messages = thread.messages,
                            isStarred = thread.isStarred,
                            projectUuid = thread.projectUuid,
                            conversationUuid = uuid,
                        )
                }
                .onFailure { e ->
                    state = state.copy(loading = false, error = e.message ?: "Could not load this chat.")
                }
        }
    }

    fun refresh() = load()

    fun setModel(model: String) {
        state = state.copy(model = model)
    }

    fun toggleIncognito() {
        if (conversationUuid != null) return
        incognitoChat = !incognitoChat
        state = state.copy(incognito = incognitoChat)
    }

    fun addAttachment(attachment: PendingAttachment) {
        state = state.copy(attachments = state.attachments + attachment)
    }

    fun removeAttachment(index: Int) {
        state = state.copy(attachments = state.attachments.filterIndexed { i, _ -> i != index })
    }

    fun send(text: String) {
        val prompt = text.trim()
        if (prompt.isEmpty() || state.streaming) return
        val pending = state.attachments
        if (!repo.isWeb) {
            // The Messages API takes text, images and PDFs; a zip has nowhere to go there.
            val unsupported = pending.firstOrNull { !it.isText && !it.isImage && !it.isPdf }
            if (unsupported != null) {
                state =
                    state.copy(
                        error = "The API key sign-in can't send ${unsupported.name}. Sign in with claude.ai to attach any file type.",
                    )
                return
            }
        }
        val humanUuid = UUID.randomUUID().toString()
        val assistantUuid = UUID.randomUUID().toString()
        val userBlocks =
            buildList {
                pending.forEach { a ->
                    if (a.isImage && a.base64 != null) add(MessageBlock.Image(a.name, a.mime, a.base64))
                }
                add(MessageBlock.Text(prompt))
            }
        // Show what was attached straight away: the server's file list replaces these after the reply.
        val localFiles =
            pending.map { a ->
                ChatFile(
                    fileUuid = "",
                    name = a.name,
                    mime = a.mime,
                    sizeBytes = a.size.toLong(),
                    path = null,
                    kind = if (a.isText) "attachment" else "blob",
                    text = if (a.isText) a.text else null,
                )
            }
        state =
            state.copy(
                messages =
                    state.messages +
                        ChatMessage(uuid = humanUuid, role = "human", blocks = userBlocks, files = localFiles) +
                        ChatMessage(uuid = assistantUuid, role = "assistant"),
                streaming = true,
                error = null,
                attachments = emptyList(),
                notice = null,
            )
        liveNotify?.start(state.title)
        sendJob = viewModelScope.launch { runStream(prompt, pending, assistantUuid) }
    }

    fun stop() {
        sendJob?.cancel()
        sendJob = null
        state = state.copy(streaming = false, activity = null)
        liveNotify?.finish(stopped = true)
    }

    /** The chat is on screen: any 'Reply ready' live notification has done its job. */
    fun dismissLiveNotification() {
        if (!state.streaming) liveNotify?.stop()
    }

    /** Asks again for the last question: drops the last reply and streams a fresh one. */
    fun retry() {
        if (state.streaming) return
        val messages = state.messages
        val lastHumanIndex = messages.indexOfLast { it.isHuman }
        if (lastHumanIndex < 0) return
        val lastHuman = messages[lastHumanIndex]
        val prompt = lastHuman.blocks.filterIsInstance<MessageBlock.Text>().joinToString("\n") { it.text }.trim()
        if (prompt.isEmpty()) return
        leafUuid = lastHuman.uuid
        val assistantUuid = UUID.randomUUID().toString()
        state =
            state.copy(
                messages = messages.take(lastHumanIndex + 1) + ChatMessage(uuid = assistantUuid, role = "assistant"),
                streaming = true,
                error = null,
            )
        sendJob = viewModelScope.launch { runStream(prompt, emptyList(), assistantUuid) }
    }

    fun rename(name: String) {
        val uuid = conversationUuid ?: return
        val clean = name.trim()
        if (clean.isEmpty()) return
        state = state.copy(title = clean)
        viewModelScope.launch {
            runCatching { repo.rename(uuid, clean) }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not rename this chat.") }
        }
    }

    fun toggleStar() {
        val uuid = conversationUuid ?: return
        val next = !state.isStarred
        state = state.copy(isStarred = next)
        viewModelScope.launch {
            runCatching { repo.setStarred(uuid, next) }
                .onFailure { e ->
                    state = state.copy(isStarred = !next, error = e.message ?: "Could not update this chat.") }
        }
    }

    /** Adds this chat to a project (claude.ai sign-in only). */
    fun moveToProject(projectUuid: String) {
        val uuid = conversationUuid ?: return
        viewModelScope.launch {
            runCatching { repo.moveToProject(uuid, projectUuid) }
                .onSuccess { state = state.copy(projectUuid = projectUuid, notice = "Added to project") }
                .onFailure { e -> state = state.copy(notice = e.message ?: "Could not add this chat to a project.") }
        }
    }

    fun deleteChat(onDone: () -> Unit) {
        val uuid = conversationUuid
        if (uuid == null) {
            onDone()
            return
        }
        viewModelScope.launch {
            runCatching { repo.delete(uuid) }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not delete this chat.") }
            conversationUuid = null
            onDone()
        }
    }

    /** Saves a file a reply refers to into the phone's Downloads folder. */
    fun downloadFile(context: Context, file: ChatFile) {
        if (state.downloading.contains(file.id)) return
        state = state.copy(downloading = state.downloading + file.id, notice = null)
        val appContext = context.applicationContext
        liveNotify?.downloadStart(file.name)
        viewModelScope.launch {
            runCatching {
                val bytes = repo.downloadFile(conversationUuid, file)
                withContext(Dispatchers.IO) {
                    saveToDownloads(appContext, file.name, file.mime ?: "application/octet-stream", bytes)
                }
            }.onSuccess { where ->
                liveNotify?.downloadDone(where)
                state =
                    state.copy(
                        downloading = state.downloading - file.id,
                        downloaded = state.downloaded + file.id,
                        notice = "Saved to $where",
                    )
            }.onFailure { e ->
                val message = e.message ?: "Could not download ${file.name}."
                liveNotify?.downloadFailed(message)
                state =
                    state.copy(
                        downloading = state.downloading - file.id,
                        notice = message,
                    )
            }
        }
    }

    /** Several files in one run: one live notification shows "1 of 3 · name" and fills its bar. */
    fun downloadAll(context: Context, files: List<ChatFile>) {
        val pending = files.filter { it.downloadable && !state.downloading.contains(it.id) }
        if (pending.isEmpty()) return
        if (pending.size == 1) {
            downloadFile(context, pending.first())
            return
        }
        val appContext = context.applicationContext
        state = state.copy(downloading = state.downloading + pending.map { it.id }, notice = null)
        viewModelScope.launch {
            liveNotify?.downloadStart(pending.first().name, pending.size)
            var saved = 0
            var lastWhere: String? = null
            var lastError: String? = null
            pending.forEachIndexed { index, file ->
                liveNotify?.downloadProgress(index, pending.size, file.name)
                runCatching {
                    val bytes = repo.downloadFile(conversationUuid, file)
                    withContext(Dispatchers.IO) {
                        saveToDownloads(appContext, file.name, file.mime ?: "application/octet-stream", bytes)
                    }
                }.onSuccess { where ->
                    saved++
                    lastWhere = where
                    state = state.copy(downloading = state.downloading - file.id, downloaded = state.downloaded + file.id)
                }.onFailure { e ->
                    lastError = e.message ?: "Could not download ${file.name}."
                    state = state.copy(downloading = state.downloading - file.id)
                }
            }
            if (saved > 0) {
                val where = lastWhere ?: "Downloads"
                liveNotify?.downloadDone(where, saved)
                state = state.copy(notice = if (pending.size > 1) "$saved of ${pending.size} files saved to $where" else "Saved to $where")
            } else {
                val message = lastError ?: "Could not download the files."
                liveNotify?.downloadFailed(message)
                state = state.copy(notice = message)
            }
        }
    }

    fun dismissNotice() {
        state = state.copy(notice = null)
    }

    /** Shows a one-line message above the composer (a file that could not be read, for instance). */
    fun note(text: String) {
        state = state.copy(notice = text)
    }

    private fun updateAssistant(
        assistantUuid: String,
        blocks: List<MessageBlock>,
        activity: String? = state.activity,
        files: List<ChatFile> = emptyList(),
    ) {
        state =
            state.copy(
                activity = activity,
                messages =
                    state.messages.map { message ->
                        if (message.uuid == assistantUuid) {
                            message.copy(
                                blocks = blocks.toList(),
                                files = if (files.isEmpty()) message.files else files.distinctBy { it.id },
                            )
                        } else {
                            message
                        }
                    },
            )
    }

    /** The live line under the reply while Claude works: what the tool call in flight is doing. */
    private fun toolActivityLabel(name: String?): String =
        when (name) {
            "web_search", "search" -> "Searching the web…"
            "bash_tool", "bash" -> "Running a command…"
            "repl", "repl_v0", "code_execution" -> "Running code…"
            "view", "read_file" -> "Reading a file…"
            "create_file", "str_replace", "edit_file", "str_replace_editor", "write_file" -> "Editing a file…"
            "artifacts" -> "Building an artifact…"
            "present_files" -> "Sharing files…"
            "web_fetch", "fetch" -> "Reading a web page…"
            "computer" -> "Using the browser…"
            null -> "Working…"
            else -> "Using ${name.replace('_', ' ')}…"
        }

    private suspend fun runStream(prompt: String, pending: List<PendingAttachment>, assistantUuid: String) {
        val uuid =
            conversationUuid ?: repo.createConversation(name = "New chat", projectUuid = state.projectUuid).also {
                conversationUuid = it
                state = state.copy(conversationUuid = it)
            }
        val blocks = mutableListOf<MessageBlock>()
        var toolIndex = -1
        var toolName: String? = null
        val toolBuffer = StringBuilder()
        // Files the reply hands over (present_files) appear as cards the moment that tool call ends,
        // without waiting for the conversation to be re-fetched.
        val liveFiles = mutableListOf<ChatFile>()
        var failure: String? = null
        var activity: String? = "Thinking…"
        updateAssistant(assistantUuid, blocks, activity)

        val flow: Flow<StreamEvent> =
            try {
                if (repo.isWeb) {
                    val fileUuids = mutableListOf<String>()
                    val textAttachments = mutableListOf<TextAttachment>()
                    pending.forEach { a ->
                        if (a.text != null) {
                            textAttachments += TextAttachment(a.name, a.mime, a.size, a.text)
                        } else if (a.base64 != null) {
                            // Images, PDFs, zips: the real bytes go up, and the completion references the file_uuid.
                            fileUuids += repo.uploadFile(a.name, a.mime, Base64.decode(a.base64, Base64.DEFAULT))
                        }
                    }
                    repo.streamWeb(uuid, prompt, state.model, leafUuid, textAttachments, fileUuids)
                } else {
                    val history = state.messages.dropLast(2)
                    val turns =
                        buildList {
                            history.forEach { m -> toApiTurn(m)?.let { add(it) } }
                            val extra =
                                pending.filter { it.text != null }.joinToString("\n\n") {
                                    "<file name=\"${it.name}\">\n${it.text}\n</file>"
                                }
                            val images =
                                pending.filter { it.isImage && it.base64 != null }
                                    .map { ApiImage(it.mime, it.base64 ?: "") }
                            val documents =
                                pending.filter { it.isPdf && it.base64 != null }
                                    .map { ApiImage(it.mime, it.base64 ?: "") }
                            add(
                                ApiTurn(
                                    role = "user",
                                    text = if (extra.isBlank()) prompt else "$extra\n\n$prompt",
                                    images = images,
                                    documents = documents,
                                ),
                            )
                        }
                    repo.streamApi(state.model, turns)
                }
            } catch (e: Exception) {
                state = state.copy(streaming = false, error = e.message ?: "Could not send that message.")
                return
            }

        flow.collect { event ->
            when (event) {
                is StreamEvent.TextDelta -> {
                    activity = null
                    val last = blocks.lastOrNull()
                    if (last is MessageBlock.Text) {
                        blocks[blocks.lastIndex] = last.copy(text = last.text + event.text)
                    } else {
                        blocks += MessageBlock.Text(event.text)
                    }
                }
                is StreamEvent.ThinkingDelta -> {
                    activity = "Thinking…"
                    if (event.text.isNotEmpty()) {
                        val last = blocks.lastOrNull()
                        if (last is MessageBlock.Thinking) {
                            blocks[blocks.lastIndex] = last.copy(text = last.text + event.text)
                        } else {
                            blocks += MessageBlock.Thinking(event.text)
                        }
                    }
                }
                is StreamEvent.BlockStart -> {
                    if (event.kind == BlockKind.TOOL_USE) {
                        toolIndex = event.index
                        toolName = event.name
                        toolBuffer.clear()
                        activity = toolActivityLabel(event.name)
                    } else if (event.kind == BlockKind.TOOL_RESULT) {
                        activity = null
                    }
                }
                is StreamEvent.InputJsonDelta -> {
                    if (event.index == toolIndex) toolBuffer.append(event.partial)
                }
                is StreamEvent.BlockStop -> {
                    if (event.index == toolIndex) {
                        val handedOver = finishTool(blocks, toolName, toolBuffer.toString())
                        if (handedOver.isNotEmpty()) liveFiles += handedOver
                        toolIndex = -1
                        toolName = null
                        toolBuffer.clear()
                    }
                }
                is StreamEvent.MessageStart -> Unit
                is StreamEvent.Done -> activity = null
                is StreamEvent.Failure -> failure = event.message
            }
            updateAssistant(assistantUuid, blocks, activity, liveFiles)
            liveNotify?.update(
                activity,
                blocks.filterIsInstance<MessageBlock.Thinking>().joinToString("\n") { it.text },
            )
        }

        if (failure != null) {
            state = state.copy(streaming = false, error = failure, activity = null)
            liveNotify?.finish(stopped = true)
            return
        }
        state = state.copy(streaming = false, activity = null)
        liveNotify?.finish()

        if (repo.isWeb) {
            refreshFromServer(uuid, assistantUuid, blocks)
        } else {
            val title =
                if (state.title.isBlank() || state.title == "New chat") prompt.take(48).trim() else state.title
            state = state.copy(title = title)
            repo.saveLocal(uuid, title, state.model, state.messages, state.isStarred)
        }
    }

    private suspend fun refreshFromServer(uuid: String, assistantUuid: String, blocks: List<MessageBlock>) {
        val thread = runCatching { repo.getConversation(uuid) }.getOrNull() ?: return
        leafUuid = thread.leafMessageUuid ?: assistantUuid
        val fetched = thread.messages
        // The server can still be saving the last turn; never lose what was just streamed. And if
        // the stored message has no thinking text (the server may omit it), keep what streamed in.
        val messages =
            if (fetched.size >= state.messages.size) {
                fetched.map { stored ->
                    val streamed = state.messages.firstOrNull { it.uuid == stored.uuid } ?: return@map stored
                    val thinking = streamed.blocks.filterIsInstance<MessageBlock.Thinking>()
                    if (thinking.isNotEmpty() && stored.blocks.none { it is MessageBlock.Thinking }) {
                        stored.copy(blocks = thinking + stored.blocks)
                    } else {
                        stored
                    }
                }
            } else {
                state.messages
            }
        state =
            state.copy(
                title = thread.name.takeIf { it.isNotBlank() } ?: state.title,
                isStarred = thread.isStarred,
                model = thread.model?.takeIf { it.isNotBlank() } ?: state.model,
                messages = messages,
            )
        if (blocks.isEmpty()) Unit
    }

    private fun finishTool(blocks: MutableList<MessageBlock>, name: String?, raw: String): List<ChatFile> {
        val obj = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        if (name == "artifacts") {
            val artifact = obj?.let { parseArtifactInput(it) }
            if (artifact != null) {
                ArtifactStore.put(artifact)
                blocks += artifact
                return emptyList()
            }
        }
        if (name == "present_files") {
            blocks += MessageBlock.Tool("present_files")
            return presentFilesFrom(obj)
        }
        blocks += MessageBlock.Tool(name ?: "tool")
        return emptyList()
    }

    private fun toApiTurn(message: ChatMessage): ApiTurn? {
        val text = message.blocks.filterIsInstance<MessageBlock.Text>().joinToString("\n") { it.text }
        val images = message.blocks.filterIsInstance<MessageBlock.Image>().map { ApiImage(it.mime, it.base64) }
        if (text.isBlank() && images.isEmpty()) return null
        return ApiTurn(role = if (message.isHuman) "user" else "assistant", text = text, images = images)
    }

    override fun onCleared() {
        liveNotify?.stop()
        super.onCleared()
        val uuid = conversationUuid
        // An incognito chat is created so Claude can answer, then removed when the screen goes.
        if (incognitoChat && uuid != null && repo.isWeb) {
            CoroutineScope(Dispatchers.IO).launch { runCatching { repo.delete(uuid) } }
        }
    }

    companion object {
        const val NEW_CHAT = "new"
    }
}
