package com.switchtowork.claudify.data.update

import android.content.Context
import com.switchtowork.claudify.data.remote.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** A GitHub release of Claudify: its version, notes, and the APK asset if the release carries one. */
data class AppRelease(
    val version: String,
    val tag: String,
    val notes: String,
    val publishedAt: String? = null,
    val apkUrl: String? = null,
    val apkSize: Long? = null,
    val pageUrl: String = UpdateRepository.RELEASES_PAGE,
)

/** Reads Claudify's own GitHub releases and its bundled changelogs. */
class UpdateRepository(
    private val context: Context,
    private val http: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** The newest published release, or null when the repo has none yet or GitHub is unreachable. */
    suspend fun latest(): AppRelease? =
        withContext(Dispatchers.IO) {
            val request =
                Request
                    .Builder()
                    .url(LATEST_API)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Claudify")
                    .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return@use null
                val tag = root.str("tag_name") ?: return@use null
                val assets = (root["assets"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                val apk = assets.firstOrNull { (it.str("name") ?: "").endsWith(".apk") }
                AppRelease(
                    version = tag.removePrefix("v"),
                    tag = tag,
                    notes = root.str("body") ?: "",
                    publishedAt = root.str("published_at"),
                    apkUrl = apk?.str("browser_download_url"),
                    apkSize = (apk?.get("size") as? JsonPrimitive)?.longOrNull,
                    pageUrl = root.str("html_url") ?: RELEASES_PAGE,
                )
            }
        }

    /** The bundled changelog for a version: assets/changelog/v<version>.txt. */
    fun changelog(version: String): String? =
        runCatching {
            context.assets.open("changelog/v$version.txt").bufferedReader().use { it.readText() }
        }.getOrNull()

    companion object {
        private const val LATEST_API = "https://api.github.com/repos/SwitchToWork/Claudify/releases/latest"
        const val RELEASES_PAGE = "https://github.com/SwitchToWork/Claudify/releases"
    }
}
