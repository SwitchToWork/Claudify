package com.switchtowork.claudify.di

import android.content.Context
import com.switchtowork.claudify.data.notify.LiveActivityNotifier
import com.switchtowork.claudify.data.remote.AnthropicClient
import com.switchtowork.claudify.data.remote.ClaudeException
import com.switchtowork.claudify.data.remote.ClaudeWebClient
import com.switchtowork.claudify.data.repo.AccountRepository
import com.switchtowork.claudify.data.repo.ChatRepository
import com.switchtowork.claudify.data.repo.LocalChatStore
import com.switchtowork.claudify.data.repo.ProjectsRepository
import com.switchtowork.claudify.data.update.UpdateRepository
import com.switchtowork.claudify.data.settings.AuthMode
import com.switchtowork.claudify.data.settings.ClaudeAccount
import com.switchtowork.claudify.data.settings.SettingsStore
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** The app's hand-wired dependency graph. One instance per process, created in [com.switchtowork.claudify.ClaudifyApp]. */
class AppGraph(context: Context) {
    val settings = SettingsStore(context)

    val http: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS) // an answer can stream for minutes
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

    val web = ClaudeWebClient(settings, http)
    val api = AnthropicClient(settings, http)
    val local = LocalChatStore(context)
    val chats = ChatRepository(settings, web, api, local)
    val projects = ProjectsRepository(settings, web)
    val account = AccountRepository(settings, web)
    val liveNotify = LiveActivityNotifier(context.applicationContext, settings)

    val updates = UpdateRepository(context.applicationContext, http)

    /**
     * Validates the pasted cookie against claude.ai, then adds (or refreshes) the account it belongs
     * to and makes it active. A failure restores the previous sign-in, so adding a second account
     * can never break the one already connected.
     */
    suspend fun signInWithCookie(raw: String) {
        val cookie = normalizeCookie(raw)
        if (!cookie.contains("sessionKey=")) {
            throw ClaudeException("That does not look like a claude.ai cookie. It should contain sessionKey=…")
        }
        val before = settings.snapshotLive()
        settings.updateCookie(cookie)
        try {
            val info = web.connect()
            // The email names the account in the list; the account call needs only the cookie.
            val email = runCatching { web.getAccount().email }.getOrNull()
            settings.addAccount(
                ClaudeAccount(
                    id = "cookie:${info.orgUuid}",
                    mode = AuthMode.COOKIE.name,
                    label = email?.takeIf { it.isNotBlank() } ?: info.orgName.ifBlank { "Claude account" },
                    detail = info.orgName.ifBlank { email.orEmpty() },
                    cookie = cookie,
                    orgUuid = info.orgUuid,
                    orgName = info.orgName,
                ),
            )
        } catch (e: Exception) {
            settings.restoreLive(before)
            throw e
        }
    }

    /** Validates the API key with the cheapest call there is and adds it as an account. */
    suspend fun signInWithApiKey(raw: String) {
        val key = raw.trim()
        if (key.isEmpty()) throw ClaudeException("Paste an Anthropic API key first.")
        val before = settings.snapshotLive()
        settings.updateApiKey(key)
        try {
            api.validate()
            settings.addAccount(
                ClaudeAccount(
                    id = "api:${key.takeLast(8)}",
                    mode = AuthMode.API_KEY.name,
                    label = "Anthropic API key",
                    detail = "…${key.takeLast(4)}",
                    apiKey = key,
                ),
            )
        } catch (e: Exception) {
            settings.restoreLive(before)
            throw e
        }
    }

    companion object {
        /**
         * Turns whatever the user copied into a Cookie header value: a DevTools "Copy value" string,
         * a whole "Cookie: …" header, or a cookie line from a cURL command.
         */
        fun normalizeCookie(raw: String): String {
            var text = raw.trim()
            val start = text.indexOf("sessionKey=")
            if (start >= 0) text = text.substring(start)
            text = text.removePrefix("Cookie:").trim().trim('"', '\'')
            // A cURL line often ends the header with a quote or a backslash; cut there.
            val end = text.indexOfAny(charArrayOf('"', '\'', '\n', '\r'))
            if (end >= 0) text = text.substring(0, end)
            return text.trim()
        }
    }
}
