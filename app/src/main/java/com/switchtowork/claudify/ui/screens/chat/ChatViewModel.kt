package com.switchtowork.claudify.ui.screens.chat

import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.switchtowork.claudify.data.model.ApiImage
import com.switchtowork.claudify.data.model.ApiTurn
import com.switchtowork.claudify.data.model.ArtifactStore
import com.switchtowork.claudify.data.model.ChatMessage
import com.switchtowork.claudify.data.model.MessageBlock
import com.switchtowork.claudify.data.model.PendingAttachment
import com.switchtowork.claudify.data.remote.BlockKind
import com.switchtowork.claudify.data.remote.StreamEvent
import com.switchtowork.claudify.data.remote.TextAttachment
import com.switchtowork.claudify.data.repo.ChatRepository
import com.switchtowork.claudify.data.repo.parseArtifactInput
import com.switchtowork.claudify.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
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
)

class ChatViewModel(
    private val repo: ChatRepository,
    private val settings: SettingsStore,
    startUuid: String?,
) : ViewModel() {
    private var conversationUuid: String? = startUuid?.takeIf { it.isNotBlank() && it != NEW_CHAT }
    private var leafUuid: String? = null
    private var incognitoChat: Boolean = false
    private var sendJob: Job? = null
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    var state by mutableStateOf(ChatUiState(model = settings.defaultModel))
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
        val humanUuid = UUID.randomUUID().toString()
        val assistantUuid = UUID.randomUUID().toString()
        val userBlocks =
            buildList {
                pending.forEach { a ->
                    if (a.isImage && a.base64 != null) add(MessageBlock.Image(a.name, a.mime, a.base64))
                }
                add(MessageBlock.Text(prompt))
            }
        state =
            state.copy(
                messages =
                    state.messages +
                        ChatMessage(uuid = humanUuid, role = "human", blocks = userBlocks) +
                        ChatMessage(uuid = assistantUuid, role = "assistant"),
                streaming = true,
                error = null,
                attachments = emptyList(),
            )
        sendJob = viewModelScope.launch { runStream(prompt, pending, assistantUuid) }
    }

    fun stop() {
        sendJob?.cancel()
        sendJob = null
        state = state.copy(streaming = false)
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

    private fun updateAssistant(assistantUuid: String, blocks: List<MessageBlock>) {
        state =
            state.copy(
                messages = state.messages.map { if (it.uuid == assistantUuid) it.copy(blocks = blocks.toList()) else it },
            )
    }

    private suspend fun runStream(prompt: String, pending: List<PendingAttachment>, assistantUuid: String) {
        val uuid =
            conversationUuid ?: repo.createConversation(name = "New chat", projectUuid = state.projectUuid).also {
                conversationUuid = it
            }
        val blocks = mutableListOf<MessageBlock>()
        var toolIndex = -1
        var toolName: String? = null
        val toolBuffer = StringBuilder()
        var failure: String? = null

        val flow: Flow<StreamEvent> =
            try {
                if (repo.isWeb) {
                    val fileUuids = mutableListOf<String>()
                    val textAttachments = mutableListOf<TextAttachment>()
                    pending.forEach { a ->
                        if (a.isImage && a.base64 != null) {
                            fileUuids += repo.uploadImage(a.name, a.mime, Base64.decode(a.base64, Base64.DEFAULT))
                        } else if (a.text != null) {
                            textAttachments += TextAttachment(a.name, a.mime, a.size, a.text)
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
                            add(
                                ApiTurn(
                                    role = "user",
                                    text = if (extra.isBlank()) prompt else "$extra\n\n$prompt",
                                    images = images,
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
                    val last = blocks.lastOrNull()
                    if (last is MessageBlock.Text) {
                        blocks[blocks.lastIndex] = last.copy(text = last.text + event.text)
                    } else {
                        blocks += MessageBlock.Text(event.text)
                    }
                }
                is StreamEvent.ThinkingDelta -> {
                    val last = blocks.lastOrNull()
                    if (last is MessageBlock.Thinking) {
                        blocks[blocks.lastIndex] = last.copy(text = last.text + event.text)
                    } else {
                        blocks += MessageBlock.Thinking(event.text)
                    }
                }
                is StreamEvent.BlockStart -> {
                    if (event.kind == BlockKind.TOOL_USE) {
                        toolIndex = event.index
                        toolName = event.name
                        toolBuffer.clear()
                    }
                }
                is StreamEvent.InputJsonDelta -> {
                    if (event.index == toolIndex) toolBuffer.append(event.partial)
                }
                is StreamEvent.BlockStop -> {
                    if (event.index == toolIndex) {
                        finishTool(blocks, toolName, toolBuffer.toString())
                        toolIndex = -1
                        toolName = null
                        toolBuffer.clear()
                    }
                }
                is StreamEvent.MessageStart -> Unit
                is StreamEvent.Done -> Unit
                is StreamEvent.Failure -> failure = event.message
            }
            updateAssistant(assistantUuid, blocks)
        }

        if (failure != null) {
            state = state.copy(streaming = false, error = failure)
            return
        }
        state = state.copy(streaming = false)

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
        // The server can still be saving the last turn; never lose what was just streamed.
        val messages =
            if (fetched.size >= state.messages.size) fetched else state.messages
        state =
            state.copy(
                title = thread.name.takeIf { it.isNotBlank() } ?: state.title,
                isStarred = thread.isStarred,
                model = thread.model?.takeIf { it.isNotBlank() } ?: state.model,
                messages = messages,
            )
        if (blocks.isEmpty()) Unit
    }

    private fun finishTool(blocks: MutableList<MessageBlock>, name: String?, raw: String) {
        if (name == "artifacts") {
            val obj = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            val artifact = obj?.let { parseArtifactInput(it) }
            if (artifact != null) {
                ArtifactStore.put(artifact)
                blocks += artifact
                return
            }
        }
        blocks += MessageBlock.Tool(name ?: "tool")
    }

    private fun toApiTurn(message: ChatMessage): ApiTurn? {
        val text = message.blocks.filterIsInstance<MessageBlock.Text>().joinToString("\n") { it.text }
        val images = message.blocks.filterIsInstance<MessageBlock.Image>().map { ApiImage(it.mime, it.base64) }
        if (text.isBlank() && images.isEmpty()) return null
        return ApiTurn(role = if (message.isHuman) "user" else "assistant", text = text, images = images)
    }

    override fun onCleared() {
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
