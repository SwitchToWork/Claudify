package com.switchtowork.claudify.data.remote

import com.switchtowork.claudify.data.model.ApiTurn
import com.switchtowork.claudify.data.model.ModelInfo
import com.switchtowork.claudify.data.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** One request to the Anthropic Messages API. */
data class ApiRequest(
    val model: String,
    val turns: List<ApiTurn>,
    val system: String? = null,
    val maxTokens: Int = 8192,
)

/**
 * The official back end: api.anthropic.com with the user's own API key. Conversations are kept on
 * the device because the Messages API is stateless.
 */
class AnthropicClient(
    private val settings: SettingsStore,
    private val http: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    private fun apiKey(): String = settings.apiKey.trim().ifBlank { throw ClaudeException("No Anthropic API key saved.") }

    private fun Request.Builder.anthropic(accept: String = "application/json"): Request.Builder {
        header("x-api-key", apiKey())
        header("anthropic-version", API_VERSION)
        header("content-type", "application/json")
        header("Accept", accept)
        return this
    }

    private fun apiError(code: Int, body: String): String =
        when (code) {
            401 -> "Anthropic rejected the API key (HTTP 401). Check it in Settings."
            403 -> "This API key is not allowed to use that model (HTTP 403)."
            404 -> "Anthropic could not find that model (HTTP 404)."
            429 -> "Anthropic is rate limiting this key (HTTP 429). Try again in a moment."
            500, 529 -> "Anthropic is overloaded right now (HTTP $code). Try again shortly."
            else -> "Anthropic returned HTTP $code. ${body.take(180)}"
        }

    /** Checks the key with the cheapest call there is. */
    suspend fun validate(): String =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url("$BASE/models?limit=1").anthropic().get().build()
            try {
                http.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw ClaudeException(apiError(resp.code, body))
                    "Anthropic API"
                }
            } catch (e: IOException) {
                throw ClaudeException("Could not reach api.anthropic.com. Check your connection and try again.")
            }
        }

    suspend fun listModels(): List<ModelInfo> =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url("$BASE/models?limit=100").anthropic().get().build()
            val body =
                try {
                    http.newCall(request).execute().use { resp ->
                        val text = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) throw ClaudeException(apiError(resp.code, text))
                        text
                    }
                } catch (e: IOException) {
                    throw ClaudeException("Could not reach api.anthropic.com. Check your connection and try again.")
                }
            val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return@withContext emptyList()
            (root["data"] as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                ?.mapNotNull { m ->
                    val id = m.str("id") ?: return@mapNotNull null
                    ModelInfo(id = id, label = m.str("display_name") ?: id, note = m.str("display_name") ?: "")
                }
                ?: emptyList()
        }

    /** Streams one assistant reply. */
    fun streamMessage(request: ApiRequest): Flow<StreamEvent> =
        flow {
            val payload =
                buildJsonObject {
                    put("model", request.model)
                    put("max_tokens", request.maxTokens)
                    put("stream", true)
                    request.system?.takeIf { it.isNotBlank() }?.let { put("system", it) }
                    // Newer models think by default but omit the thinking text unless a display is
                    // asked for; "summarized" is what makes thinking_delta carry a summary. Haiku
                    // does not take adaptive thinking, so it is left alone.
                    if (!request.model.contains("haiku", ignoreCase = true)) {
                        put(
                            "thinking",
                            buildJsonObject {
                                put("type", "adaptive")
                                put("display", "summarized")
                            },
                        )
                    }
                    put(
                        "messages",
                        buildJsonArray {
                            request.turns.forEach { turn ->
                                add(
                                    buildJsonObject {
                                        put("role", turn.role)
                                        put(
                                            "content",
                                            buildJsonArray {
                                                turn.images.forEach { image ->
                                                    add(
                                                        buildJsonObject {
                                                            put("type", "image")
                                                            put(
                                                                "source",
                                                                buildJsonObject {
                                                                    put("type", "base64")
                                                                    put("media_type", image.mime)
                                                                    put("data", image.base64)
                                                                },
                                                            )
                                                        },
                                                    )
                                                }
                                                turn.documents.forEach { document ->
                                                    add(
                                                        buildJsonObject {
                                                            put("type", "document")
                                                            put(
                                                                "source",
                                                                buildJsonObject {
                                                                    put("type", "base64")
                                                                    put("media_type", document.mime)
                                                                    put("data", document.base64)
                                                                },
                                                            )
                                                        },
                                                    )
                                                }
                                                add(
                                                    buildJsonObject {
                                                        put("type", "text")
                                                        put("text", turn.text)
                                                    },
                                                )
                                            },
                                        )
                                    },
                                )
                            }
                        },
                    )
                }
            val builder =
                Request.Builder()
                    .url("$BASE/messages")
                    .anthropic(accept = "text/event-stream")
                    .post(payload.toString().toRequestBody(JSON_MEDIA))
            val response =
                try {
                    http.newCall(builder.build()).execute()
                } catch (e: IOException) {
                    emit(StreamEvent.Failure("Could not reach api.anthropic.com. Check your connection and try again."))
                    return@flow
                }
            response.use { resp ->
                if (!resp.isSuccessful) {
                    emit(StreamEvent.Failure(apiError(resp.code, resp.body?.string().orEmpty())))
                    return@flow
                }
                val source = resp.body?.source()
                if (source == null) {
                    emit(StreamEvent.Failure("Anthropic returned an empty response."))
                    return@flow
                }
                while (currentCoroutineContext().isActive) {
                    val line = source.readUtf8Line() ?: break
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("data:")) continue
                    val data = trimmed.removePrefix("data:").trim()
                    ClaudeStreamParser.parse(data).forEach { emit(it) }
                }
            }
        }.flowOn(Dispatchers.IO)

    companion object {
        private const val BASE = "https://api.anthropic.com/v1"
        private const val API_VERSION = "2023-06-01"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaTypeOrNull()
    }
}
