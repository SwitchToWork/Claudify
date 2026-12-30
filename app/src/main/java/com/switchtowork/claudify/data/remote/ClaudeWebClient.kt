package com.switchtowork.claudify.data.remote

import com.switchtowork.claudify.data.model.AccountDetails
import com.switchtowork.claudify.data.model.AccountInfo
import com.switchtowork.claudify.data.model.Connector
import com.switchtowork.claudify.data.model.Membership
import com.switchtowork.claudify.data.model.MemoryDoc
import com.switchtowork.claudify.data.model.MemorySettings
import com.switchtowork.claudify.data.model.MemoryTopic
import com.switchtowork.claudify.data.model.SkillItem
import com.switchtowork.claudify.data.model.StyleItem
import com.switchtowork.claudify.data.model.OverageInfo
import com.switchtowork.claudify.data.model.SubscriptionInfo
import com.switchtowork.claudify.data.model.UsageInfo
import com.switchtowork.claudify.data.model.ConversationDetail
import com.switchtowork.claudify.data.model.ConversationSummary
import com.switchtowork.claudify.data.model.Project
import com.switchtowork.claudify.data.model.ProjectDoc
import com.switchtowork.claudify.data.model.ProjectFile
import com.switchtowork.claudify.data.model.RawBlock
import com.switchtowork.claudify.data.model.RawMessage
import com.switchtowork.claudify.data.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.TimeZone
import java.util.UUID

/** A text file sent inline in the completion body. claude.ai calls this channel "attachments". */
data class TextAttachment(
    val fileName: String,
    val fileType: String,
    val fileSize: Int,
    val content: String,
)

/** One prompt on a claude.ai conversation. */
data class CompletionRequest(
    val conversationUuid: String,
    val model: String,
    val prompt: String,
    val parentMessageUuid: String? = null,
    val attachments: List<TextAttachment> = emptyList(),
    val fileUuids: List<String> = emptyList(),
    val humanMessageUuid: String = UUID.randomUUID().toString(),
    val assistantMessageUuid: String = UUID.randomUUID().toString(),
    val timezone: String = TimeZone.getDefault().id,
)

/**
 * The claude.ai web back end: the same private endpoints the website calls, authenticated with the
 * session cookie the user pasted. Unofficial, undocumented and liable to change.
 */
class ClaudeWebClient(
    private val settings: SettingsStore,
    private val http: OkHttpClient,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
            explicitNulls = false
        }

    private fun org(): String = settings.orgUuid.ifBlank { throw ClaudeException("Not signed in to claude.ai.") }

    private fun cookieHeader(): String = settings.cookie.trim().replace("\r", "").replace("\n", "")

    private fun cookieValue(name: String): String? =
        cookieHeader()
            .split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter("=")
            ?.takeIf { it.isNotBlank() }

    private fun Request.Builder.claude(accept: String = "application/json"): Request.Builder {
        header("User-Agent", USER_AGENT)
        header("Accept", accept)
        header("Accept-Language", "en-US,en;q=0.9")
        header("Origin", "https://claude.ai")
        header("Referer", "https://claude.ai/")
        header("Cookie", cookieHeader())
        header("anthropic-client-platform", "web_claude_ai")
        cookieValue("anthropic-device-id")?.let { header("anthropic-device-id", it) }
        cookieValue("activitySessionId")?.let { header("activity-session-id", it) }
        return this
    }

    private fun execute(request: Request): String {
        try {
            http.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw ClaudeException(httpError(resp.code, body))
                return body
            }
        } catch (e: IOException) {
            throw ClaudeException("Could not reach claude.ai. Check your connection and try again.")
        }
    }

    private fun httpError(code: Int, body: String): String =
        when (code) {
            401, 403 -> "Claude refused the session (HTTP $code). Your cookie may have expired — sign out and paste a fresh one."
            404 -> "Claude could not find that (HTTP 404)."
            429 -> "Claude is rate limiting this account right now (HTTP 429). Try again in a moment."
            else -> "Claude returned HTTP $code. ${body.take(180)}"
        }

    /** Checks the cookie and picks the organization that can chat. */
    suspend fun connect(): AccountInfo =
        withContext(Dispatchers.IO) {
            val body = execute(Request.Builder().url("$BASE/organizations").claude().get().build())
            val array = runCatching { json.parseToJsonElement(body) as? JsonArray }.getOrNull()
                ?: throw ClaudeException("claude.ai answered with something unexpected. Check the cookie and try again.")
            val orgs = array.mapNotNull { it as? JsonObject }
            if (orgs.isEmpty()) throw ClaudeException("This cookie has no Claude organization attached to it.")
            val chatOrg =
                orgs.firstOrNull { o -> o.arr("capabilities")?.any { (it as? JsonPrimitive)?.contentOrNull == "chat" } == true }
                    ?: orgs.first()
            val uuid = chatOrg.str("uuid") ?: throw ClaudeException("claude.ai did not return an organization id.")
            AccountInfo(orgUuid = uuid, orgName = chatOrg.str("name") ?: "Claude account")
        }

    suspend fun listConversations(
        limit: Int = 60,
        offset: Int = 0,
        projectUuid: String? = null,
    ): List<ConversationSummary> =
        withContext(Dispatchers.IO) {
            val query =
                buildString {
                    append("limit=").append(limit).append("&offset=").append(offset).append("&consistency=strong")
                    if (!projectUuid.isNullOrBlank()) append("&project_uuid=").append(projectUuid)
                }
            val v2 = "$BASE/organizations/${org()}/chat_conversations_v2?$query"
            val body = runCatching { execute(Request.Builder().url(v2).claude().get().build()) }.getOrNull()
            if (body != null) {
                val el = runCatching { json.parseToJsonElement(body) }.getOrNull()
                val array =
                    when {
                        el is JsonObject && el["data"] is JsonArray -> el["data"] as JsonArray
                        el is JsonArray -> el
                        else -> null
                    }
                if (array != null) return@withContext decodeConversations(array)
            }
            // Older accounts still answer the original endpoint with a bare array.
            val legacy =
                execute(
                    Request.Builder()
                        .url("$BASE/organizations/${org()}/chat_conversations?limit=$limit&offset=$offset")
                        .claude()
                        .get()
                        .build(),
                )
            val array = runCatching { json.parseToJsonElement(legacy) as? JsonArray }.getOrNull() ?: JsonArray(emptyList())
            decodeConversations(array)
        }

    private fun decodeConversations(array: JsonArray): List<ConversationSummary> =
        runCatching { json.decodeFromJsonElement(ListSerializer(ConversationSummary.serializer()), array) }
            .getOrElse { emptyList() }

    suspend fun getConversation(uuid: String): ConversationDetail =
        withContext(Dispatchers.IO) {
            val url =
                "$BASE/organizations/${org()}/chat_conversations/$uuid" +
                    "?tree=True&rendering_mode=messages&render_all_tools=true"
            val body = execute(Request.Builder().url(url).claude().get().build())
            val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: throw ClaudeException("Could not read this conversation.")
            ConversationDetail(
                uuid = root.str("uuid") ?: uuid,
                name = root.str("name") ?: "",
                model = root.str("model"),
                projectUuid = root.str("project_uuid"),
                isStarred = root.bool("is_starred") ?: false,
                leafMessageUuid = root.str("current_leaf_message_uuid"),
                messages =
                    (root.arr("chat_messages") ?: JsonArray(emptyList())).mapNotNull { it as? JsonObject }.map { m ->
                        RawMessage(
                            uuid = m.str("uuid") ?: "",
                            index = m.int("index") ?: 0,
                            sender = m.str("sender") ?: "assistant",
                            text = m.str("text") ?: "",
                            content =
                                (m.arr("content") ?: JsonArray(emptyList())).mapNotNull { it as? JsonObject }.map { b ->
                                    RawBlock(
                                        type = b.str("type") ?: "",
                                        text = b.str("text"),
                                        thinking = b.str("thinking"),
                                        name = b.str("name"),
                                        // rendering_mode=messages sends input as an object; some
                                        // responses carry the same JSON as a string — accept both.
                                        input =
                                            when (val input = b["input"]) {
                                                is JsonObject -> input
                                                is JsonPrimitive ->
                                                    runCatching { json.parseToJsonElement(input.content) as? JsonObject }.getOrNull()
                                                else -> null
                                            },
                                        content = b["content"],
                                    )
                                },
                            createdAt = m.str("created_at"),
                            files = m["files"],
                            fileDeliveries = m["file_deliveries"],
                            attachments = m["attachments"],
                        )
                    },
            )
        }

    suspend fun createConversation(name: String, projectUuid: String? = null): String =
        withContext(Dispatchers.IO) {
            val uuid = UUID.randomUUID().toString()
            val payload =
                buildJsonObject {
                    put("name", name)
                    put("uuid", uuid)
                    if (!projectUuid.isNullOrBlank()) put("project_uuid", projectUuid)
                }
            val body =
                execute(
                    Request.Builder()
                        .url("$BASE/organizations/${org()}/chat_conversations")
                        .claude()
                        .post(payload.toString().toRequestBody(JSON_MEDIA))
                        .build(),
                )
            val obj = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            obj?.str("uuid") ?: uuid
        }

    suspend fun updateConversation(
        uuid: String,
        name: String? = null,
        starred: Boolean? = null,
        projectUuid: String? = null,
    ) {
        withContext(Dispatchers.IO) {
            val payload =
                buildJsonObject {
                    if (name != null) put("name", name)
                    if (starred != null) put("is_starred", starred)
                    if (projectUuid != null) put("project_uuid", projectUuid)
                }
            execute(
                Request.Builder()
                    .url("$BASE/organizations/${org()}/chat_conversations/$uuid")
                    .claude()
                    .put(payload.toString().toRequestBody(JSON_MEDIA))
                    .build(),
            )
            Unit
        }
    }

    suspend fun deleteConversation(uuid: String) {
        withContext(Dispatchers.IO) {
            execute(
                Request.Builder()
                    .url("$BASE/organizations/${org()}/chat_conversations/$uuid")
                    .claude()
                    .delete()
                    .build(),
            )
            Unit
        }
    }

    /** Sends one prompt and streams the reply as SSE events. */
    fun streamCompletion(request: CompletionRequest): Flow<StreamEvent> =
        flow {
            val payload =
                buildJsonObject {
                    put("prompt", request.prompt)
                    put("timezone", request.timezone)
                    put("locale", "en-US")
                    if (request.model.isNotBlank()) put("model", request.model)
                    put("rendering_mode", "messages")
                    put("parent_message_uuid", request.parentMessageUuid ?: NULL_UUID)
                    put(
                        "turn_message_uuids",
                        buildJsonObject {
                            put("human_message_uuid", request.humanMessageUuid)
                            put("assistant_message_uuid", request.assistantMessageUuid)
                        },
                    )
                    put(
                        "personalized_styles",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("type", "default")
                                    put("key", "Default")
                                    put("name", "Normal")
                                },
                            )
                        },
                    )
                    put(
                        "tools",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("type", "web_search_v0")
                                    put("name", "web_search")
                                },
                            )
                            add(
                                buildJsonObject {
                                    put("type", "artifacts_v0")
                                    put("name", "artifacts")
                                },
                            )
                        },
                    )
                    put(
                        "attachments",
                        buildJsonArray {
                            request.attachments.forEach { a ->
                                add(
                                    buildJsonObject {
                                        put("file_name", a.fileName)
                                        put("file_type", a.fileType)
                                        put("file_size", a.fileSize)
                                        put("extracted_content", a.content)
                                        put("origin", "user_upload")
                                        put("kind", "file")
                                    },
                                )
                            }
                        },
                    )
                    put(
                        "files",
                        buildJsonArray {
                            request.fileUuids.forEach { add(JsonPrimitive(it)) }
                        },
                    )
                    put("sync_sources", buildJsonArray {})
                }
            val url = "$BASE/organizations/${org()}/chat_conversations/${request.conversationUuid}/completion"
            val builder =
                Request.Builder()
                    .url(url)
                    .claude(accept = "text/event-stream")
                    .header("Content-Type", "application/json")
                    .header("TE", "trailers")
                    .post(payload.toString().toRequestBody(JSON_MEDIA))
            val response =
                try {
                    http.newCall(builder.build()).execute()
                } catch (e: IOException) {
                    emit(StreamEvent.Failure("Could not reach claude.ai. Check your connection and try again."))
                    return@flow
                }
            response.use { resp ->
                if (!resp.isSuccessful) {
                    emit(StreamEvent.Failure(httpError(resp.code, resp.body?.string().orEmpty())))
                    return@flow
                }
                val source = resp.body?.source()
                if (source == null) {
                    emit(StreamEvent.Failure("Claude returned an empty response."))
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

    /** Uploads a binary (an image) and returns the file_uuid the completion body takes. */
    suspend fun uploadFile(name: String, mime: String, bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            val multipart =
                MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("file", name, bytes.toRequestBody(mime.toMediaTypeOrNull()))
                    .build()
            val body =
                execute(
                    Request.Builder()
                        .url("$BASE/${org()}/upload")
                        .claude()
                        .post(multipart)
                        .build(),
                )
            val obj = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            obj?.str("file_uuid") ?: obj?.str("uuid")
                ?: throw ClaudeException("The upload did not return a file id.")
        }

    // ── Files ───────────────────────────────────────────────────────────────

    private fun getBytes(request: Request): ByteArray {
        try {
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw ClaudeException(httpError(resp.code, resp.body?.string().orEmpty()))
                return resp.body?.bytes() ?: ByteArray(0)
            }
        } catch (e: IOException) {
            throw ClaudeException("Could not reach claude.ai to download the file. Check your connection and try again.")
        }
    }

    /**
     * Fetches a file's bytes. claude.ai addresses the same file in different ways, so three
     * routes are tried in order:
     *  1. the sandbox path from the file record, through the conversation's wiggle download-file
     *     endpoint — the only route for file_kind "blob" (uploads and Claude's outputs);
     *  2. /files/{uuid}/contents — assistant images, deliveries and tool-result files;
     *  3. wiggle/list-files — the sandbox is the authority on where a file lives: the record's
     *     path can be stale, or only a bare name, and a name may differ by underscores.
     */
    suspend fun downloadFile(
        conversationUuid: String?,
        fileUuid: String,
        path: String? = null,
        kind: String? = null,
        name: String? = null,
    ): ByteArray =
        withContext(Dispatchers.IO) {
            val conv = conversationUuid?.takeIf { it.isNotBlank() }
            var lastError: ClaudeException? = null

            suspend fun tryWiggle(candidate: String): ByteArray? {
                if (conv == null || candidate.isBlank()) return null
                return runCatching { wiggleDownload(conv, candidate) }
                    .onFailure { lastError = it as? ClaudeException ?: lastError }
                    .getOrNull()
            }

            // 1. the recorded sandbox path — plus the two sandbox roots when the record has only a name.
            val paths =
                buildList {
                    if (!path.isNullOrBlank()) {
                        add(path)
                        if (!path.startsWith("/")) {
                            add("/mnt/user-data/outputs/$path")
                            add("/mnt/user-data/uploads/$path")
                        }
                    }
                }
            for (candidate in paths) {
                tryWiggle(candidate)?.let { return@withContext it }
            }

            // 2. the uuid-addressed contents endpoint.
            if (fileUuid.isNotBlank()) {
                runCatching {
                    getBytes(
                        Request.Builder()
                            .url("$BASE/organizations/${org()}/files/$fileUuid/contents")
                            .claude(accept = "*/*")
                            .get()
                            .build(),
                    )
                }.onSuccess { return@withContext it }
                    .onFailure { lastError = it as? ClaudeException ?: lastError }
            }

            // 3. ask the sandbox what it holds and match the file by name.
            if (conv != null) {
                val resolved = resolveSandboxPath(conv, path, name)
                if (resolved != null && resolved !in paths) {
                    tryWiggle(resolved)?.let { return@withContext it }
                }
            }

            // Every route came up empty: the file is not in the sandbox any more (or never was).
            val message = lastError?.message.orEmpty()
            throw ClaudeException(
                if (message.contains("404")) {
                    "This file is no longer in the conversation's sandbox, so Claude has nothing to download for it."
                } else {
                    message.ifBlank { "Claude could not find that (HTTP 404)." }
                },
            )
        }

    private suspend fun wiggleDownload(conversationUuid: String, path: String): ByteArray {
        val url =
            "$BASE/organizations/${org()}/conversations/$conversationUuid/wiggle/download-file" +
                "?path=${URLEncoder.encode(path, "UTF-8").replace("+", "%20")}"
        return getBytes(Request.Builder().url(url).claude(accept = "*/*").get().build())
    }

    /** Every sandbox path of a conversation — uploads and outputs. */
    suspend fun listSandboxFiles(conversationUuid: String): List<String> =
        withContext(Dispatchers.IO) {
            val url = "$BASE/organizations/${org()}/conversations/$conversationUuid/wiggle/list-files?prefix="
            val body =
                runCatching { execute(Request.Builder().url(url).claude().get().build()) }.getOrNull()
                    ?: return@withContext emptyList()
            val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: return@withContext emptyList()
            val meta = root.arr("files_metadata") ?: root.arr("files") ?: return@withContext emptyList()
            meta.mapNotNull { element ->
                when (element) {
                    is JsonObject -> element.str("path")
                    is JsonPrimitive -> element.contentOrNull
                    else -> null
                }
            }
        }

    /** The sandbox's own path for a file, found by name (the record's path can be stale). */
    private suspend fun resolveSandboxPath(conversationUuid: String, storedPath: String?, name: String?): String? {
        val files = listSandboxFiles(conversationUuid)
        if (files.isEmpty()) return null
        if (!storedPath.isNullOrBlank()) {
            files.firstOrNull { it == storedPath }?.let { return it }
            files.firstOrNull { it.endsWith(storedPath.trimStart('/')) }?.let { return it }
        }
        val base = name?.takeIf { it.isNotBlank() } ?: storedPath?.substringAfterLast('/').orEmpty()
        if (base.isBlank()) return null
        files.firstOrNull { it.substringAfterLast('/') == base }?.let { return it }
        val normalized = base.replace(' ', '_')
        return files.firstOrNull { it.substringAfterLast('/').replace(' ', '_') == normalized }
            ?: files.firstOrNull { it.endsWith("/$base") }
    }

    // ── Projects ────────────────────────────────────────────────────────────

    suspend fun listProjects(): List<Project> =
        withContext(Dispatchers.IO) {
            val url = "$BASE/organizations/${org()}/projects?include_harmony_projects=true&limit=100"
            val body = execute(Request.Builder().url(url).claude().get().build())
            val array = runCatching { json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: JsonArray(emptyList())
            runCatching { json.decodeFromJsonElement(ListSerializer(Project.serializer()), array) }.getOrElse { emptyList() }
        }

    suspend fun getProject(uuid: String): Project =
        withContext(Dispatchers.IO) {
            val body = execute(Request.Builder().url("$BASE/organizations/${org()}/projects/$uuid").claude().get().build())
            runCatching { json.decodeFromString(Project.serializer(), body) }
                .getOrElse { throw ClaudeException("Could not read this project.") }
        }

    suspend fun createProject(name: String, description: String): Project =
        withContext(Dispatchers.IO) {
            val payload =
                buildJsonObject {
                    put("name", name)
                    put("description", description)
                    put("is_private", true)
                }
            val body =
                execute(
                    Request.Builder()
                        .url("$BASE/organizations/${org()}/projects")
                        .claude()
                        .post(payload.toString().toRequestBody(JSON_MEDIA))
                        .build(),
                )
            runCatching { json.decodeFromString(Project.serializer(), body) }
                .getOrElse { throw ClaudeException("The project was created but the reply could not be read.") }
        }

    suspend fun updateProject(
        uuid: String,
        name: String? = null,
        description: String? = null,
        instructions: String? = null,
    ): Project =
        withContext(Dispatchers.IO) {
            val payload =
                buildJsonObject {
                    if (name != null) put("name", name)
                    if (description != null) put("description", description)
                    if (instructions != null) put("prompt_template", instructions)
                }
            val body =
                execute(
                    Request.Builder()
                        .url("$BASE/organizations/${org()}/projects/$uuid")
                        .claude()
                        .put(payload.toString().toRequestBody(JSON_MEDIA))
                        .build(),
                )
            runCatching { json.decodeFromString(Project.serializer(), body) }
                .getOrElse { throw ClaudeException("The project was saved but the reply could not be read.") }
        }

    suspend fun deleteProject(uuid: String) {
        withContext(Dispatchers.IO) {
            execute(
                Request.Builder()
                    .url("$BASE/organizations/${org()}/projects/$uuid")
                    .claude()
                    .delete()
                    .build(),
            )
            Unit
        }
    }

    suspend fun listProjectDocs(projectUuid: String): List<ProjectDoc> =
        withContext(Dispatchers.IO) {
            val body =
                execute(
                    Request.Builder()
                        .url("$BASE/organizations/${org()}/projects/$projectUuid/docs")
                        .claude()
                        .get()
                        .build(),
                )
            val array = runCatching { json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: JsonArray(emptyList())
            runCatching { json.decodeFromJsonElement(ListSerializer(ProjectDoc.serializer()), array) }.getOrElse { emptyList() }
        }

    suspend fun addProjectDoc(projectUuid: String, fileName: String, content: String) {
        withContext(Dispatchers.IO) {
            val payload =
                buildJsonObject {
                    put("file_name", fileName)
                    put("content", content)
                }
            execute(
                Request.Builder()
                    .url("$BASE/organizations/${org()}/projects/$projectUuid/docs")
                    .claude()
                    .post(payload.toString().toRequestBody(JSON_MEDIA))
                    .build(),
            )
            Unit
        }
    }

    suspend fun deleteProjectDoc(projectUuid: String, docUuid: String) {
        withContext(Dispatchers.IO) {
            execute(
                Request.Builder()
                    .url("$BASE/organizations/${org()}/projects/$projectUuid/docs/$docUuid")
                    .claude()
                    .delete()
                    .build(),
            )
            Unit
        }
    }

    // ── Project knowledge files ────────────────────────────────────────────
    //
    // Project knowledge has two lists: text docs at /docs and uploaded files at /files.
    // The web UI turns PDFs and images into uploads (multipart, one part named "file" on
    // /projects/{uuid}/upload) and everything else into docs. Both count toward the project's
    // knowledge size; the uploads are removed through /files/delete_many, not DELETE /docs.

    suspend fun listProjectFiles(projectUuid: String): List<ProjectFile> =
        withContext(Dispatchers.IO) {
            val body =
                execute(
                    Request.Builder()
                        .url("$BASE/organizations/${org()}/projects/$projectUuid/files")
                        .claude()
                        .get()
                        .build(),
                )
            val array = runCatching { json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: JsonArray(emptyList())
            runCatching { json.decodeFromJsonElement(ListSerializer(ProjectFile.serializer()), array) }.getOrElse { emptyList() }
        }

    /** Uploads a PDF or image into a project's knowledge. The reply is the row /files will list. */
    suspend fun uploadProjectFile(projectUuid: String, name: String, mime: String, bytes: ByteArray): ProjectFile =
        withContext(Dispatchers.IO) {
            val multipart =
                MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("file", name, bytes.toRequestBody(mime.toMediaTypeOrNull()))
                    .build()
            val body =
                execute(
                    Request.Builder()
                        .url("$BASE/organizations/${org()}/projects/$projectUuid/upload")
                        .claude()
                        .post(multipart)
                        .build(),
                )
            runCatching { json.decodeFromString(ProjectFile.serializer(), body) }
                .getOrElse { ProjectFile(uuid = "", fileName = name) }
        }

    /** Removes project uploads. The web UI does this with POST .../files/delete_many {file_uuids}. */
    suspend fun deleteProjectFiles(projectUuid: String, fileUuids: List<String>) {
        withContext(Dispatchers.IO) {
            val payload =
                buildJsonObject {
                    put(
                        "file_uuids",
                        buildJsonArray {
                            fileUuids.forEach { add(JsonPrimitive(it)) }
                        },
                    )
                }
            execute(
                Request.Builder()
                    .url("$BASE/organizations/${org()}/projects/$projectUuid/files/delete_many")
                    .claude()
                    .post(payload.toString().toRequestBody(JSON_MEDIA))
                    .build(),
            )
            Unit
        }
    }

    // ── Account, plan and usage ─────────────────────────────────────────────

    suspend fun getAccount(): AccountDetails =
        withContext(Dispatchers.IO) {
            val body = execute(Request.Builder().url("$BASE/account").claude().get().build())
            val root =
                runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
                    ?: throw ClaudeException("Could not read your account.")
            AccountDetails(
                uuid = root.str("uuid"),
                email = root.str("email_address") ?: root.str("email"),
                fullName = root.str("full_name") ?: root.str("name"),
                memberships =
                    (root.arr("memberships") ?: JsonArray(emptyList())).mapNotNull { it as? JsonObject }.map { m ->
                        val org = m["organization"] as? JsonObject
                        Membership(
                            orgUuid = org?.str("uuid"),
                            orgName = org?.str("name"),
                            role = m.str("role"),
                            capabilities =
                                org?.arr("capabilities")?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                                    ?: emptyList(),
                            billingType = org?.str("billing_type"),
                        )
                    },
            )
        }

    suspend fun getSubscription(): SubscriptionInfo? =
        withContext(Dispatchers.IO) {
            val body =
                runCatching {
                    execute(Request.Builder().url("$BASE/organizations/${org()}/subscription_details").claude().get().build())
                }.getOrNull() ?: return@withContext null
            val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return@withContext null
            SubscriptionInfo(
                status = root.str("status"),
                billingInterval = root.str("billing_interval"),
                renewsAt = root.str("next_charge_at") ?: root.str("next_charge_date"),
                planEndsAt = root.str("plan_ending_at") ?: root.str("plan_ending_before"),
                paymentBrand = (root["payment_method"] as? JsonObject)?.str("brand"),
                planName = root.str("plan") ?: root.str("plan_name") ?: root.str("subscription_plan") ?: root.str("tier"),
            )
        }

    suspend fun getUsage(): UsageInfo? =
        withContext(Dispatchers.IO) {
            val body =
                runCatching {
                    execute(Request.Builder().url("$BASE/organizations/${org()}/usage").claude().get().build())
                }.getOrNull() ?: return@withContext null
            runCatching { json.decodeFromString(UsageInfo.serializer(), body) }.getOrNull()
        }

    suspend fun getOverage(): OverageInfo? =
        withContext(Dispatchers.IO) {
            val body =
                runCatching {
                    execute(Request.Builder().url("$BASE/organizations/${org()}/overage_spend_limit").claude().get().build())
                }.getOrNull() ?: return@withContext null
            val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return@withContext null
            OverageInfo(
                enabled = root.bool("is_enabled") ?: false,
                usedCredits = (root["used_credits"] as? JsonPrimitive)?.doubleOrNull,
                monthlyLimit =
                    (root["monthly_credit_limit"] as? JsonPrimitive)?.doubleOrNull
                        ?: (root["monthly_limit"] as? JsonPrimitive)?.doubleOrNull,
            )
        }

    // ── Connectors (remote MCP servers) ─────────────────────────────────────

    /**
     * Lists the account's connectors. Two sources are merged by uuid: the plain remote_servers list
     * (custom servers) and mcp/v2/bootstrap, an SSE stream whose events carry each server's uuid,
     * name, url, connected flag, auth status and tools.
     */
    suspend fun listConnectors(): List<Connector> =
        withContext(Dispatchers.IO) {
            val out = LinkedHashMap<String, Connector>()
            runCatching {
                execute(Request.Builder().url("$BASE/organizations/${org()}/mcp/remote_servers").claude().get().build())
            }.getOrNull()?.let { body ->
                runCatching { json.parseToJsonElement(body) }.getOrNull()?.let { collectConnectors(it, out) }
            }
            runCatching {
                execute(
                    Request.Builder()
                        .url("$BASE/organizations/${org()}/mcp/v2/bootstrap")
                        .claude(accept = "text/event-stream")
                        .get()
                        .build(),
                )
            }.getOrNull()?.let { body ->
                body.lineSequence()
                    .map { it.trim() }
                    .filter { it.startsWith("data:") }
                    .forEach { line ->
                        val data = line.removePrefix("data:").trim()
                        if (data.isNotEmpty() && data != "[DONE]") {
                            runCatching { json.parseToJsonElement(data) }.getOrNull()?.let { collectConnectors(it, out) }
                        }
                    }
            }
            out.values.toList()
        }

    private fun collectConnectors(
        node: kotlinx.serialization.json.JsonElement?,
        out: MutableMap<String, Connector>,
    ) {
        when (node) {
            is JsonObject -> {
                val uuid = node.str("uuid") ?: node.str("id")
                val name = node.str("name")
                val hasServerFields =
                    node.containsKey("url") || node.containsKey("connected") ||
                        node.containsKey("auth_status") || node.containsKey("authStatus") || node.containsKey("tools")
                if (uuid != null && name != null && hasServerFields) {
                    val existing = out[uuid]
                    out[uuid] =
                        Connector(
                            uuid = uuid,
                            name = name,
                            url = node.str("url") ?: existing?.url,
                            connected = node.bool("connected") ?: existing?.connected,
                            authStatus = node.str("auth_status") ?: node.str("authStatus") ?: existing?.authStatus,
                            toolCount = (node["tools"] as? JsonArray)?.size ?: existing?.toolCount,
                        )
                } else {
                    node.values.forEach { collectConnectors(it, out) }
                }
            }
            is JsonArray -> node.forEach { collectConnectors(it, out) }
            else -> Unit
        }
    }

    /** Adds a custom connector by URL. The server's OAuth sign-in still happens on claude.ai. */
    suspend fun addConnector(name: String, url: String): Connector =
        withContext(Dispatchers.IO) {
            val payload =
                buildJsonObject {
                    put("name", name)
                    put("url", url)
                    put("custom_oauth_client_id", JsonNull)
                    put("id_jag_config", JsonNull)
                    put("attestations", buildJsonArray {})
                }
            val body =
                execute(
                    Request.Builder()
                        .url("$BASE/organizations/${org()}/mcp/remote_servers")
                        .claude()
                        .post(payload.toString().toRequestBody(JSON_MEDIA))
                        .build(),
                )
            val obj = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            Connector(
                uuid = obj?.str("uuid") ?: "",
                name = obj?.str("name") ?: name,
                url = obj?.str("url") ?: url,
                connected = false,
                authStatus = obj?.str("auth_status"),
                toolCount = null,
            )
        }

    suspend fun deleteConnector(uuid: String) {
        withContext(Dispatchers.IO) {
            execute(
                Request.Builder()
                    .url("$BASE/organizations/${org()}/mcp/remote_servers/$uuid")
                    .claude()
                    .delete()
                    .build(),
            )
            Unit
        }
    }

    // ── Memory, styles, skills ──────────────────────────────────────────────

    suspend fun getMemorySettings(): MemorySettings =
        withContext(Dispatchers.IO) {
            val body =
                runCatching { execute(Request.Builder().url("$BASE/organizations/${org()}/memory/settings").claude().get().build()) }
                    .getOrNull() ?: return@withContext MemorySettings()
            val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return@withContext MemorySettings()
            MemorySettings(
                enabled = root.bool("enabled_saffron") ?: false,
                searchEnabled = root.bool("enabled_saffron_search") ?: false,
                melange = root.bool("enabled_melange") ?: false,
            )
        }

    /** The classic account memory: one Markdown summary of what Claude remembers. */
    suspend fun getMemory(): MemoryDoc? =
        withContext(Dispatchers.IO) {
            val body =
                runCatching { execute(Request.Builder().url("$BASE/organizations/${org()}/memory").claude().get().build()) }
                    .getOrNull() ?: return@withContext null
            val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return@withContext null
            val text = root.str("memory") ?: return@withContext null
            MemoryDoc(text = text, updatedAt = root.str("updated_at"))
        }

    /** The newer topic-based memory list (melange mode). POST with an empty JSON body. */
    suspend fun listMemoryTopics(): List<MemoryTopic> =
        withContext(Dispatchers.IO) {
            val body =
                runCatching {
                    execute(
                        Request.Builder()
                            .url("$BASE/organizations/${org()}/melange/list")
                            .claude()
                            .post("{}".toRequestBody(JSON_MEDIA))
                            .build(),
                    )
                }.getOrNull() ?: return@withContext emptyList()
            val el = runCatching { json.parseToJsonElement(body) }.getOrNull()
            val array =
                when (el) {
                    is JsonArray -> el
                    is JsonObject ->
                        (el["memories"] as? JsonArray) ?: (el["data"] as? JsonArray) ?: (el["items"] as? JsonArray)
                    else -> null
                } ?: return@withContext emptyList()
            array.mapNotNull { it as? JsonObject }.mapNotNull { o ->
                val path = o.str("path") ?: return@mapNotNull null
                MemoryTopic(
                    memoryId = o.str("memory_id") ?: path,
                    path = path,
                    displayName = o.str("display_name") ?: path.substringAfterLast('/'),
                    description = o.str("description"),
                    updatedAt = o.str("updated_at"),
                )
            }
        }

    suspend fun readMemoryTopic(path: String): String? =
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject { put("path", path) }
            val body =
                runCatching {
                    execute(
                        Request.Builder()
                            .url("$BASE/organizations/${org()}/melange/read")
                            .claude()
                            .post(payload.toString().toRequestBody(JSON_MEDIA))
                            .build(),
                    )
                }.getOrNull() ?: return@withContext null
            val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return@withContext null
            root.str("content") ?: root.str("text")
        }

    suspend fun listStyles(): List<StyleItem> =
        withContext(Dispatchers.IO) {
            val body =
                runCatching { execute(Request.Builder().url("$BASE/organizations/${org()}/styles").claude().get().build()) }
                    .getOrNull() ?: return@withContext emptyList()
            val el = runCatching { json.parseToJsonElement(body) }.getOrNull()
            val array =
                when (el) {
                    is JsonArray -> el
                    is JsonObject -> (el["styles"] as? JsonArray) ?: (el["data"] as? JsonArray)
                    else -> null
                } ?: return@withContext emptyList()
            array.mapNotNull { it as? JsonObject }.mapNotNull { o ->
                val name = o.str("name") ?: return@mapNotNull null
                StyleItem(
                    key = o.str("key") ?: o.str("uuid") ?: name,
                    name = name,
                    summary = o.str("summary") ?: o.str("description"),
                    prompt = o.str("prompt"),
                    isDefault = o.bool("isDefault") ?: o.bool("is_default") ?: false,
                )
            }
        }

    suspend fun listSkills(): List<SkillItem> =
        withContext(Dispatchers.IO) {
            val body =
                runCatching { execute(Request.Builder().url("$BASE/organizations/${org()}/skills/list-skills").claude().get().build()) }
                    .getOrNull() ?: return@withContext emptyList()
            val el = runCatching { json.parseToJsonElement(body) }.getOrNull()
            val array =
                when (el) {
                    is JsonArray -> el
                    is JsonObject -> (el["skills"] as? JsonArray) ?: (el["data"] as? JsonArray)
                    else -> null
                } ?: return@withContext emptyList()
            array.mapNotNull { it as? JsonObject }.mapNotNull { o ->
                val name = o.str("name") ?: o.str("display_name") ?: return@mapNotNull null
                SkillItem(
                    id = o.str("id") ?: o.str("skill_id") ?: o.str("uuid") ?: name,
                    name = name,
                    description = o.str("description"),
                    enabled = o.bool("enabled") ?: true,
                    source = o.str("source"),
                )
            }
        }

    companion object {
        private const val BASE = "https://claude.ai/api"
        const val NULL_UUID = "00000000-0000-4000-8000-000000000000"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Mobile Safari/537.36"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaTypeOrNull()
    }
}
