package com.switchtowork.claudify.data.repo

import android.content.Context
import com.switchtowork.claudify.data.model.ChatMessage
import com.switchtowork.claudify.data.model.ConversationSummary
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant

/** One API-key conversation, kept on the device because the Messages API has no server-side history. */
@Serializable
data class LocalConversation(
    val uuid: String,
    val name: String = "New chat",
    val model: String = "",
    val updatedAt: Long = 0L,
    val isStarred: Boolean = false,
    val messages: List<ChatMessage> = emptyList(),
)

/** A small JSON-file store for API-key chats. */
class LocalChatStore(context: Context) {
    private val file = File(context.filesDir, "local_chats.json")
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }
    private val lock = Any()
    private var cache: MutableList<LocalConversation>? = null

    private fun load(): MutableList<LocalConversation> {
        cache?.let { return it }
        val loaded =
            runCatching {
                if (file.exists()) {
                    json.decodeFromString(ListSerializer(LocalConversation.serializer()), file.readText())
                } else {
                    emptyList()
                }
            }.getOrDefault(emptyList())
                .toMutableList()
        cache = loaded
        return loaded
    }

    private fun persist() {
        runCatching {
            file.writeText(json.encodeToString(ListSerializer(LocalConversation.serializer()), load()))
        }
    }

    fun list(): List<ConversationSummary> =
        synchronized(lock) {
            load()
                .sortedByDescending { it.updatedAt }
                .map {
                    ConversationSummary(
                        uuid = it.uuid,
                        name = it.name,
                        model = it.model,
                        updatedAt = Instant.ofEpochMilli(it.updatedAt).toString(),
                        isStarred = it.isStarred,
                    )
                }
        }

    fun get(uuid: String): LocalConversation? = synchronized(lock) { load().firstOrNull { it.uuid == uuid } }

    fun save(conversation: LocalConversation) {
        synchronized(lock) {
            val list = load()
            val index = list.indexOfFirst { it.uuid == conversation.uuid }
            if (index >= 0) list[index] = conversation else list.add(conversation)
            persist()
        }
    }

    fun delete(uuid: String) {
        synchronized(lock) {
            load().removeAll { it.uuid == uuid }
            persist()
        }
    }
}
