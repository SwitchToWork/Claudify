package com.switchtowork.claudify.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A row in the chat list. Mirrors the fields claude.ai's chat_conversations endpoints return. */
@Serializable
data class ConversationSummary(
    val uuid: String = "",
    val name: String = "",
    val summary: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val model: String? = null,
    @SerialName("project_uuid") val projectUuid: String? = null,
    @SerialName("is_starred") val isStarred: Boolean = false,
    @SerialName("is_temporary") val isTemporary: Boolean = false,
)

/** A conversation as the detail endpoint returns it (rendering_mode=messages). */
@Serializable
data class ConversationDetail(
    val uuid: String = "",
    val name: String = "",
    val model: String? = null,
    @SerialName("project_uuid") val projectUuid: String? = null,
    @SerialName("is_starred") val isStarred: Boolean = false,
    @SerialName("current_leaf_message_uuid") val leafMessageUuid: String? = null,
    @SerialName("chat_messages") val messages: List<RawMessage> = emptyList(),
)

@Serializable
data class RawMessage(
    val uuid: String = "",
    val index: Int = 0,
    val sender: String = "assistant",
    val text: String = "",
    val content: List<RawBlock>? = null,
    @SerialName("created_at") val createdAt: String? = null,
    /** The message's file records: uploads, produced files and file_deliveries. Kept raw; parsed in the repository. */
    val files: JsonElement? = null,
    @SerialName("file_deliveries") val fileDeliveries: JsonElement? = null,
    /** Text uploads the server extracted inline (file_name, file_type, file_size, extracted_content). */
    val attachments: JsonElement? = null,
)

@Serializable
data class RawBlock(
    val type: String = "",
    val text: String? = null,
    val thinking: String? = null,
    val name: String? = null,
    val input: JsonObject? = null,
    /** tool_result content: a string or an array of blocks that may carry file_uuid references. */
    val content: JsonElement? = null,
)

/** A file a message refers to, downloadable from claude.ai. */
@Serializable
data class ChatFile(
    val fileUuid: String,
    val name: String = "file",
    val mime: String? = null,
    val sizeBytes: Long? = null,
    /** Sandbox path of a blob file — the wiggle download endpoint needs this, not the name. */
    val path: String? = null,
    val kind: String? = null,
    /** Text a file was attached as (the server's extracted_content) — viewable without a download. */
    val text: String? = null,
) {
    /** Stable key: the file uuid when there is one, else the sandbox path, else the name. */
    val id: String get() = fileUuid.ifBlank { path ?: name }

    /** True when the bytes can be fetched from claude.ai (a file uuid or a sandbox path). */
    val downloadable: Boolean get() = fileUuid.isNotBlank() || !path.isNullOrBlank()

    /** Anything the viewer can open: a downloadable file or an attachment whose text came along. */
    val openable: Boolean get() = downloadable || !text.isNullOrBlank()
}

/** A message as the app draws it. Serializable so API-key chats can be stored on the device. */
@Serializable
data class ChatMessage(
    val uuid: String = "",
    /** "human" or "assistant". */
    val role: String = "assistant",
    val blocks: List<MessageBlock> = emptyList(),
    val createdAt: String? = null,
    /** Files the message carries: produced files, deliveries and tool-result images. */
    val files: List<ChatFile> = emptyList(),
) {
    val isHuman: Boolean get() = role == "human"
}

@Serializable
sealed interface MessageBlock {
    @Serializable
    @SerialName("text")
    data class Text(val text: String) : MessageBlock

    @Serializable
    @SerialName("thinking")
    data class Thinking(val text: String) : MessageBlock

    @Serializable
    @SerialName("artifact")
    data class Artifact(
        val id: String,
        val title: String,
        val type: String,
        val content: String,
    ) : MessageBlock

    @Serializable
    @SerialName("tool")
    data class Tool(val name: String, val detail: String? = null) : MessageBlock

    @Serializable
    @SerialName("image")
    data class Image(val name: String, val mime: String, val base64: String) : MessageBlock
}

/**
 * A file the user attached to a message.
 *
 * Text files travel inline in the completion's `attachments` array; everything else — images, PDFs,
 * zips, docs — is uploaded to claude.ai and sent by file_uuid in `files`, which is the only channel
 * that puts the real bytes in Claude's sandbox.
 */
data class PendingAttachment(
    val name: String,
    val mime: String,
    val size: Int,
    val text: String? = null,
    val base64: String? = null,
) {
    val isImage: Boolean get() = mime.startsWith("image/")
    val isText: Boolean get() = text != null
    val isPdf: Boolean get() = mime == "application/pdf"
}

@Serializable
data class Project(
    val uuid: String = "",
    val name: String = "",
    val description: String? = null,
    @SerialName("prompt_template") val instructions: String? = null,
    @SerialName("is_starred") val isStarred: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class ProjectDoc(
    val uuid: String = "",
    @SerialName("file_name") val fileName: String = "",
    val content: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class ProjectFile(
    val uuid: String = "",
    @SerialName("file_uuid") val fileUuid: String? = null,
    @SerialName("file_name") val fileName: String = "",
    @SerialName("file_kind") val fileKind: String? = null,
    @SerialName("file_type") val fileType: String? = null,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    @SerialName("file_size") val fileSize: Long? = null,
    @SerialName("created_at") val createdAt: String? = null,
) {
    /** The id every project-file endpoint takes. */
    val id: String get() = fileUuid ?: uuid

    val size: Long? get() = sizeBytes ?: fileSize
}

/** What the sign-in check hands back. */
data class AccountInfo(
    val orgUuid: String,
    val orgName: String,
    val detail: String = "",
)

/** A model the picker can offer. */
data class ModelInfo(
    val id: String,
    val label: String,
    val note: String = "",
    val tag: String? = null,
)

/** One turn of the conversation, ready to be sent to the Anthropic Messages API. */
data class ApiTurn(
    val role: String,
    val text: String,
    val images: List<ApiImage> = emptyList(),
    val documents: List<ApiImage> = emptyList(),
)

data class ApiImage(val mime: String, val base64: String)
