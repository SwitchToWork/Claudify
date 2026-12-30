package com.switchtowork.claudify.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** What one Claude conversation sends back, one piece at a time. */
sealed interface StreamEvent {
    data class TextDelta(val text: String) : StreamEvent

    data class ThinkingDelta(val text: String) : StreamEvent

    data class BlockStart(val index: Int, val kind: BlockKind, val name: String? = null) : StreamEvent

    data class InputJsonDelta(val index: Int, val partial: String) : StreamEvent

    data class BlockStop(val index: Int) : StreamEvent

    data class MessageStart(val messageUuid: String?) : StreamEvent

    data class Done(val stopReason: String? = null) : StreamEvent

    data class Failure(val message: String) : StreamEvent
}

enum class BlockKind { TEXT, THINKING, TOOL_USE, TOOL_RESULT, OTHER }

/** A thrown problem worth showing the user as-is. */
class ClaudeException(message: String) : Exception(message)

/**
 * The SSE event reader shared by both back ends: claude.ai's completion stream and Anthropic's
 * Messages API stream use the same event vocabulary, so one parser serves both.
 */
object ClaudeStreamParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(data: String): List<StreamEvent> {
        if (data.isBlank() || data == "[DONE]") return listOf(StreamEvent.Done())
        val obj = runCatching { json.parseToJsonElement(data) as? JsonObject }.getOrNull() ?: return emptyList()
        return when (obj.str("type")) {
            "content_block_start" -> {
                val index = obj.int("index") ?: 0
                val block = obj["content_block"] as? JsonObject
                val kind =
                    when (block?.str("type")) {
                        "text" -> BlockKind.TEXT
                        "thinking" -> BlockKind.THINKING
                        "tool_use" -> BlockKind.TOOL_USE
                        "tool_result" -> BlockKind.TOOL_RESULT
                        else -> BlockKind.OTHER
                    }
                val name = block?.str("name")
                val initialInput = block?.get("input") as? JsonObject
                buildList {
                    add(StreamEvent.BlockStart(index, kind, name))
                    if (kind == BlockKind.TOOL_USE && initialInput != null && initialInput.isNotEmpty()) {
                        add(StreamEvent.InputJsonDelta(index, initialInput.toString()))
                    }
                }
            }
            "content_block_delta" -> {
                val index = obj.int("index") ?: 0
                val delta = obj["delta"] as? JsonObject
                when (delta?.str("type")) {
                    "text_delta" -> listOfNotNull(delta.str("text")?.takeIf { it.isNotEmpty() }?.let { StreamEvent.TextDelta(it) })
                    // An empty thinking_delta is still progress: newer models send empty ones while
                    // they think and only fill the summary in later.
                    "thinking_delta" -> listOf(StreamEvent.ThinkingDelta(delta.str("thinking").orEmpty()))
                    "input_json_delta" ->
                        listOfNotNull(delta.str("partial_json")?.let { StreamEvent.InputJsonDelta(index, it) })
                    else -> emptyList()
                }
            }
            "content_block_stop" -> listOf(StreamEvent.BlockStop(obj.int("index") ?: 0))
            "message_start" -> {
                val message = obj["message"] as? JsonObject
                listOf(StreamEvent.MessageStart(message?.str("uuid")))
            }
            "message_delta" -> {
                val delta = obj["delta"] as? JsonObject
                listOf(StreamEvent.Done(delta?.str("stop_reason")))
            }
            "message_stop" -> listOf(StreamEvent.Done())
            "error" -> {
                val error = obj["error"] as? JsonObject
                val message =
                    error?.str("message")
                        ?: obj.str("message")
                        ?: "Claude returned an error."
                listOf(StreamEvent.Failure(message))
            }
            // Older claude.ai streams sent the text as a plain "completion" field.
            "completion" -> listOfNotNull(obj.str("completion")?.takeIf { it.isNotEmpty() }?.let { StreamEvent.TextDelta(it) })
            else -> emptyList()
        }
    }

    fun parseAny(element: kotlinx.serialization.json.JsonElement): List<StreamEvent> =
        when (element) {
            is JsonArray -> element.flatMap { runCatching { parse(it.toString()) }.getOrDefault(emptyList()) }
            else -> parse(element.toString())
        }
}

internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
