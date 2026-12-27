package com.switchtowork.claudify.data.repo

import com.switchtowork.claudify.data.model.ApiTurn
import com.switchtowork.claudify.data.model.ArtifactStore
import com.switchtowork.claudify.data.model.ChatFile
import com.switchtowork.claudify.data.model.ChatMessage
import com.switchtowork.claudify.data.model.ConversationDetail
import com.switchtowork.claudify.data.model.ConversationSummary
import com.switchtowork.claudify.data.model.MessageBlock
import com.switchtowork.claudify.data.model.RawBlock
import com.switchtowork.claudify.data.model.RawMessage
import com.switchtowork.claudify.data.remote.AnthropicClient
import com.switchtowork.claudify.data.remote.ApiRequest
import com.switchtowork.claudify.data.remote.ClaudeException
import com.switchtowork.claudify.data.remote.ClaudeWebClient
import com.switchtowork.claudify.data.remote.CompletionRequest
import com.switchtowork.claudify.data.remote.StreamEvent
import com.switchtowork.claudify.data.remote.TextAttachment
import com.switchtowork.claudify.data.remote.str
import com.switchtowork.claudify.data.settings.AuthMode
import com.switchtowork.claudify.data.settings.SettingsStore
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.UUID

/** A conversation ready to be drawn: its name, its model and its messages as app blocks. */
data class ChatThread(
    val uuid: String,
    val name: String,
    val model: String?,
    val projectUuid: String?,
    val isStarred: Boolean,
    val leafMessageUuid: String?,
    val messages: List<ChatMessage>,
)

/**
 * The one place the screens talk to for chats. It picks the back end from the saved sign-in:
 * the claude.ai cookie client, or the Anthropic API key client with device-local history.
 */
class ChatRepository(
    private val settings: SettingsStore,
    private val web: ClaudeWebClient,
    private val api: AnthropicClient,
    private val local: LocalChatStore,
) {
    val isWeb: Boolean get() = settings.authMode == AuthMode.COOKIE

    suspend fun listConversations(
        limit: Int = 60,
        offset: Int = 0,
        projectUuid: String? = null,
    ): List<ConversationSummary> =
        if (isWeb) {
            web.listConversations(limit, offset, projectUuid)
        } else {
            if (projectUuid != null) emptyList() else local.list()
        }

    suspend fun getConversation(uuid: String): ChatThread =
        if (isWeb) {
            web.getConversation(uuid).toThread()
        } else {
            local.get(uuid)?.toThread() ?: throw ClaudeException("That chat is not stored on this device.")
        }

    suspend fun createConversation(name: String = "New chat", projectUuid: String? = null): String =
        if (isWeb) {
            web.createConversation(name, projectUuid)
        } else {
            val uuid = UUID.randomUUID().toString()
            local.save(
                LocalConversation(
                    uuid = uuid,
                    name = name,
                    model = settings.defaultModel,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            uuid
        }

    suspend fun rename(uuid: String, name: String) {
        if (isWeb) {
            web.updateConversation(uuid, name = name)
        } else {
            local.get(uuid)?.let { local.save(it.copy(name = name, updatedAt = System.currentTimeMillis())) }
        }
    }

    suspend fun setStarred(uuid: String, starred: Boolean) {
        if (isWeb) {
            web.updateConversation(uuid, starred = starred)
        } else {
            local.get(uuid)?.let { local.save(it.copy(isStarred = starred)) }
        }
    }

    suspend fun delete(uuid: String) {
        if (isWeb) web.deleteConversation(uuid) else local.delete(uuid)
    }

    /**
     * Uploads a file's bytes to claude.ai and returns the file_uuid the completion body takes in
     * its `files` array. Images, PDFs and zips all go this way.
     */
    suspend fun uploadFile(name: String, mime: String, bytes: ByteArray): String {
        if (!isWeb) throw ClaudeException("With the API key sign-in, files are sent inline instead.")
        return web.uploadFile(name, mime, bytes)
    }

    /** Moves a chat into a project (or out of one when [projectUuid] is null). claude.ai sign-in only. */
    suspend fun moveToProject(uuid: String, projectUuid: String?) {
        if (!isWeb) throw ClaudeException("Projects need the claude.ai sign-in.")
        web.updateConversation(uuid, projectUuid = projectUuid)
    }

    /** Fetches a file a message refers to, from claude.ai. API-key chats carry no downloadable files. */
    suspend fun downloadFile(conversationUuid: String?, file: ChatFile): ByteArray {
        if (!isWeb) throw ClaudeException("Files from an API-key chat are not downloadable here.")
        return web.downloadFile(conversationUuid, file.fileUuid, file.path, file.kind)
    }

    fun streamWeb(
        conversationUuid: String,
        prompt: String,
        model: String,
        parentMessageUuid: String?,
        attachments: List<TextAttachment>,
        fileUuids: List<String>,
    ): Flow<StreamEvent> =
        web.streamCompletion(
            CompletionRequest(
                conversationUuid = conversationUuid,
                model = model,
                prompt = prompt,
                parentMessageUuid = parentMessageUuid,
                attachments = attachments,
                fileUuids = fileUuids,
            ),
        )

    fun streamApi(model: String, turns: List<ApiTurn>): Flow<StreamEvent> =
        api.streamMessage(ApiRequest(model = model, turns = turns))

    /** Saves an API-key conversation after a turn. A no-op in cookie mode, where Claude keeps it. */
    fun saveLocal(
        uuid: String,
        name: String,
        model: String,
        messages: List<ChatMessage>,
        isStarred: Boolean = false,
    ) {
        if (isWeb) return
        val existing = local.get(uuid)
        local.save(
            LocalConversation(
                uuid = uuid,
                name = name.ifBlank { existing?.name ?: "New chat" },
                model = model,
                updatedAt = System.currentTimeMillis(),
                isStarred = isStarred || existing?.isStarred == true,
                messages = messages,
            ),
        )
    }
}

private fun LocalConversation.toThread(): ChatThread =
    ChatThread(
        uuid = uuid,
        name = name,
        model = model,
        projectUuid = null,
        isStarred = isStarred,
        leafMessageUuid = messages.lastOrNull()?.uuid,
        messages = messages,
    )

private fun ConversationDetail.toThread(): ChatThread =
    ChatThread(
        uuid = uuid,
        name = name.ifBlank { "New chat" },
        model = model,
        projectUuid = projectUuid,
        isStarred = isStarred,
        leafMessageUuid = leafMessageUuid,
        messages = messages.sortedBy { it.index }.map { it.toChatMessage() },
    )

private fun RawMessage.toChatMessage(): ChatMessage {
    val blocks = buildList {
        content?.forEach { raw -> raw.toBlock()?.let { add(it) } }
        if (isEmpty() && text.isNotBlank()) add(MessageBlock.Text(text))
    }
    // Files the message carries: uploads and produced files, deliveries, and tool-result images.
    val files = buildList {
        addAll(parseFileRefs(files))
        addAll(parseFileRefs(fileDeliveries))
        content?.forEach { raw ->
            if (raw.type == "tool_result") addAll(collectFileRefs(raw.content))
        }
    }.filter { it.fileUuid.isNotBlank() }.distinctBy { it.fileUuid }
    return ChatMessage(
        uuid = uuid,
        role = if (sender == "human") "human" else "assistant",
        blocks = blocks,
        createdAt = createdAt,
        files = files,
    )
}

/** A file record (or array of them) as claude.ai writes it on a message. */
private fun parseFileRefs(element: JsonElement?): List<ChatFile> {
    val items =
        when (element) {
            is JsonArray -> element.mapNotNull { it as? JsonObject }
            is JsonObject -> listOf(element)
            else -> emptyList()
        }
    return items.mapNotNull { it.toChatFile() }
}

private fun JsonObject.toChatFile(): ChatFile? {
    val uuid = str("file_uuid") ?: str("uuid") ?: return null
    return ChatFile(
        fileUuid = uuid,
        name = str("file_name") ?: str("name") ?: "file",
        mime = str("file_type") ?: str("mime_type"),
        sizeBytes = (this["size_bytes"] as? JsonPrimitive)?.longOrNull
            ?: (this["file_size"] as? JsonPrimitive)?.longOrNull,
        path = str("path"),
        kind = str("file_kind"),
    )
}

/** Walks a tool_result's content for anything that carries a file_uuid (images, attachments). */
private fun collectFileRefs(element: JsonElement?): List<ChatFile> {
    val out = mutableListOf<ChatFile>()
    fun walk(node: JsonElement?) {
        when (node) {
            is JsonObject -> {
                val file = node.toChatFile()
                if (file != null) {
                    out += file
                    return
                }
                node.values.forEach { walk(it) }
            }
            is JsonArray -> node.forEach { walk(it) }
            else -> Unit
        }
    }
    walk(element)
    return out
}

private fun RawBlock.toBlock(): MessageBlock? =
    when (type) {
        "text" -> text?.takeIf { it.isNotBlank() }?.let { MessageBlock.Text(it) }
        "thinking" -> thinking?.takeIf { it.isNotBlank() }?.let { MessageBlock.Thinking(it) }
        "tool_use" -> {
            if (name == "artifacts") {
                val artifact = input?.let { parseArtifactInput(it) }
                if (artifact != null) {
                    ArtifactStore.put(artifact)
                    artifact
                } else {
                    MessageBlock.Tool("artifacts")
                }
            } else {
                MessageBlock.Tool(name ?: "tool")
            }
        }
        else -> null
    }

/** Reads the tool_use input of an artifact block, whichever shape the server sent. */
fun parseArtifactInput(input: JsonObject): MessageBlock.Artifact? {
    val id = input.str("id") ?: input.str("artifact_id") ?: return null
    val type = input.str("type") ?: "text/html"
    val title = input.str("title") ?: "Artifact"
    val content = input.str("content") ?: return null
    return MessageBlock.Artifact(id = id, title = title, type = type, content = content)
}
