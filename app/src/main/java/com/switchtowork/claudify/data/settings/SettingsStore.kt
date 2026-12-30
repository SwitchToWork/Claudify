package com.switchtowork.claudify.data.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.switchtowork.claudify.BuildConfig
import com.switchtowork.claudify.data.model.ModelCatalog
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** How Claudify talks to Claude. */
enum class AuthMode { COOKIE, API_KEY }

/**
 * Everything the app remembers between launches, held as Compose state so a change in Settings
 * redraws the screen that is on top without a restart.
 */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("claudify_settings", Context.MODE_PRIVATE)

    var themeMode by mutableStateOf(runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "") }.getOrDefault(ThemeMode.SYSTEM))
        private set

    var pitchBlack by mutableStateOf(prefs.getBoolean(KEY_PITCH, false))
        private set

    var accentIndex by mutableStateOf(prefs.getInt(KEY_ACCENT, 0))
        private set

    var authMode by mutableStateOf(runCatching { AuthMode.valueOf(prefs.getString(KEY_AUTH_MODE, null) ?: "") }.getOrDefault(AuthMode.COOKIE))
        private set

    var cookie by mutableStateOf(prefs.getString(KEY_COOKIE, null).orEmpty())
        private set

    var apiKey by mutableStateOf(prefs.getString(KEY_API_KEY, null).orEmpty())
        private set

    var orgUuid by mutableStateOf(prefs.getString(KEY_ORG_UUID, null).orEmpty())
        private set

    var orgName by mutableStateOf(prefs.getString(KEY_ORG_NAME, null).orEmpty())
        private set

    var defaultModel by mutableStateOf(prefs.getString(KEY_DEFAULT_MODEL, null) ?: ModelCatalog.defaultModel)
        private set

    var incognitoByDefault by mutableStateOf(prefs.getBoolean(KEY_INCOGNITO, false))
        private set

    /** The live notification that follows a reply (step + thinking) in the status bar / Now Bar. */
    var liveNotificationEnabled by mutableStateOf(prefs.getBoolean(KEY_LIVE_NOTIFY, true))
        private set

    /** True when the chosen sign-in has what it needs. */
    val isSignedIn: Boolean
        get() =
            when (authMode) {
                AuthMode.COOKIE -> cookie.isNotBlank() && orgUuid.isNotBlank()
                AuthMode.API_KEY -> apiKey.isNotBlank()
            }

    // ── Accounts ─────────────────────────────────────────────────────────────

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /**
     * Every connected account, the active one included. The live [cookie], [apiKey], [orgUuid],
     * [orgName] and [authMode] above always mirror the active account, so the clients that read
     * them need to know nothing about the list.
     */
    val accounts: SnapshotStateList<ClaudeAccount> = mutableStateListOf<ClaudeAccount>().also { list ->
        val saved =
            runCatching {
                json.decodeFromString(ListSerializer(ClaudeAccount.serializer()), prefs.getString(KEY_ACCOUNTS, null) ?: "[]")
            }.getOrDefault(emptyList())
        list.addAll(saved)
        // A build that predates the list: turn the single saved sign-in into the first account.
        if (list.isEmpty() && (prefs.getString(KEY_COOKIE, null).orEmpty().isNotBlank() || prefs.getString(KEY_API_KEY, null).orEmpty().isNotBlank())) {
            list.add(currentAsAccount())
        }
    }

    var activeAccountId by mutableStateOf(prefs.getString(KEY_ACTIVE_ACCOUNT, null) ?: accounts.firstOrNull()?.id)
        private set

    /** Bumped on every account switch or sign-in, so the tab screens know to reload their data. */
    var accountEpoch by mutableStateOf(0)
        private set

    val activeAccount: ClaudeAccount?
        get() = accounts.firstOrNull { it.id == activeAccountId } ?: accounts.firstOrNull()

    /** The live sign-in fields as an account entry (used to seed the list from a pre-list build). */
    private fun currentAsAccount(): ClaudeAccount {
        val cookieMode = authMode == AuthMode.COOKIE
        return ClaudeAccount(
            id = if (cookieMode) "cookie:${orgUuid.ifBlank { cookie.hashCode().toString() }}" else "api:${apiKey.takeLast(8)}",
            mode = authMode.name,
            label = if (cookieMode) orgName.ifBlank { "Claude account" } else "Anthropic API key",
            detail = if (cookieMode) orgName else "…${apiKey.takeLast(4)}",
            cookie = cookie,
            apiKey = apiKey,
            orgUuid = orgUuid,
            orgName = orgName,
        )
    }

    /** Adds a freshly signed-in account (or replaces the same one) and makes it the active account. */
    fun addAccount(account: ClaudeAccount) {
        val index = accounts.indexOfFirst { it.id == account.id }
        if (index >= 0) accounts[index] = account else accounts.add(account)
        activeAccountId = account.id
        applyAccount(account)
        persistAccounts()
        accountEpoch += 1
    }

    /** Switches the app to another connected account; everything after this reads its session. */
    fun switchTo(id: String) {
        if (id == activeAccountId) return
        val target = accounts.firstOrNull { it.id == id } ?: return
        // Save what the live fields hold back into the account they belong to first.
        val current = activeAccount
        if (current != null) {
            val index = accounts.indexOfFirst { it.id == current.id }
            if (index >= 0) {
                accounts[index] =
                    current.copy(cookie = cookie, apiKey = apiKey, orgUuid = orgUuid, orgName = orgName, mode = authMode.name)
            }
        }
        activeAccountId = id
        applyAccount(target)
        persistAccounts()
        accountEpoch += 1
    }

    /** Removes one account. Removing the active one switches to the next, or signs out entirely. */
    fun removeAccount(id: String) {
        val wasActive = id == activeAccountId
        accounts.removeAll { it.id == id }
        if (wasActive) {
            val next = accounts.firstOrNull()
            if (next != null) {
                activeAccountId = next.id
                applyAccount(next)
            } else {
                clearLive()
            }
            accountEpoch += 1
        }
        persistAccounts()
    }

    private fun applyAccount(account: ClaudeAccount) {
        authMode = account.authMode
        cookie = account.cookie
        apiKey = account.apiKey
        orgUuid = account.orgUuid
        orgName = account.orgName
        prefs
            .edit()
            .putString(KEY_AUTH_MODE, account.mode)
            .putString(KEY_COOKIE, account.cookie)
            .putString(KEY_API_KEY, account.apiKey)
            .putString(KEY_ORG_UUID, account.orgUuid)
            .putString(KEY_ORG_NAME, account.orgName)
            .putString(KEY_ACTIVE_ACCOUNT, account.id)
            .apply()
    }

    private fun persistAccounts() {
        prefs
            .edit()
            .putString(KEY_ACCOUNTS, json.encodeToString(ListSerializer(ClaudeAccount.serializer()), accounts.toList()))
            .putString(KEY_ACTIVE_ACCOUNT, activeAccountId)
            .apply()
    }

    private fun clearLive() {
        authMode = AuthMode.COOKIE
        cookie = ""
        apiKey = ""
        orgUuid = ""
        orgName = ""
        activeAccountId = null
        prefs
            .edit()
            .remove(KEY_COOKIE)
            .remove(KEY_API_KEY)
            .remove(KEY_ORG_UUID)
            .remove(KEY_ORG_NAME)
            .remove(KEY_ACTIVE_ACCOUNT)
            .apply()
    }

    /** The live sign-in fields, for a sign-in attempt that must not disturb the current account on failure. */
    data class LiveAuth(
        val authMode: AuthMode,
        val cookie: String,
        val apiKey: String,
        val orgUuid: String,
        val orgName: String,
    )

    fun snapshotLive(): LiveAuth = LiveAuth(authMode, cookie, apiKey, orgUuid, orgName)

    fun restoreLive(live: LiveAuth) {
        authMode = live.authMode
        cookie = live.cookie
        apiKey = live.apiKey
        orgUuid = live.orgUuid
        orgName = live.orgName
        prefs
            .edit()
            .putString(KEY_AUTH_MODE, live.authMode.name)
            .putString(KEY_COOKIE, live.cookie)
            .putString(KEY_API_KEY, live.apiKey)
            .putString(KEY_ORG_UUID, live.orgUuid)
            .putString(KEY_ORG_NAME, live.orgName)
            .apply()
    }

    fun updateThemeMode(value: ThemeMode) {
        themeMode = value
        prefs.edit().putString(KEY_THEME, value.name).apply()
    }

    fun updatePitchBlack(value: Boolean) {
        pitchBlack = value
        prefs.edit().putBoolean(KEY_PITCH, value).apply()
    }

    fun updateAccentIndex(value: Int) {
        accentIndex = value
        prefs.edit().putInt(KEY_ACCENT, value).apply()
    }

    fun updateAuthMode(value: AuthMode) {
        authMode = value
        prefs.edit().putString(KEY_AUTH_MODE, value.name).apply()
    }

    fun updateCookie(value: String) {
        cookie = value
        prefs.edit().putString(KEY_COOKIE, value).apply()
    }

    fun updateApiKey(value: String) {
        apiKey = value
        prefs.edit().putString(KEY_API_KEY, value).apply()
    }

    fun setOrganization(uuid: String, name: String) {
        orgUuid = uuid
        orgName = name
        prefs.edit().putString(KEY_ORG_UUID, uuid).putString(KEY_ORG_NAME, name).apply()
    }

    fun updateDefaultModel(value: String) {
        defaultModel = value
        prefs.edit().putString(KEY_DEFAULT_MODEL, value).apply()
    }

    fun updateIncognitoByDefault(value: Boolean) {
        incognitoByDefault = value
        prefs.edit().putBoolean(KEY_INCOGNITO, value).apply()
    }

    fun updateLiveNotificationEnabled(value: Boolean) {
        liveNotificationEnabled = value
        prefs.edit().putBoolean(KEY_LIVE_NOTIFY, value).apply()
    }

    // ── What's New ──────────────────────────────────────────────────────────

    /** The version code whose What's New page was already shown. -1 until the page has run once. */
    var whatsNewSeenCode by mutableStateOf(prefs.getInt(KEY_WHATS_NEW_SEEN, -1))
        private set

    /** True on the first launch of a new build — that is when the What's New page opens. */
    fun needsWhatsNew(): Boolean = whatsNewSeenCode != BuildConfig.VERSION_CODE

    /** Opening the page counts as having seen it, so backing out does not bring it back. */
    fun markWhatsNewSeen() {
        whatsNewSeenCode = BuildConfig.VERSION_CODE
        prefs.edit().putInt(KEY_WHATS_NEW_SEEN, BuildConfig.VERSION_CODE).apply()
    }

    /**
     * Forgets the active account only — any other connected account stays and becomes active.
     * Appearance preferences are kept: they are the listener's, not Claude's.
     */
    fun signOut() {
        val current = activeAccount
        if (current != null) {
            accounts.removeAll { it.id == current.id }
            val next = accounts.firstOrNull()
            if (next != null) {
                activeAccountId = next.id
                applyAccount(next)
            } else {
                clearLive()
            }
            accountEpoch += 1
            persistAccounts()
        } else {
            clearLive()
        }
    }

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_PITCH = "pitch_black"
        const val KEY_ACCENT = "accent_index"
        const val KEY_AUTH_MODE = "auth_mode"
        const val KEY_COOKIE = "cookie"
        const val KEY_API_KEY = "api_key"
        const val KEY_ORG_UUID = "org_uuid"
        const val KEY_ORG_NAME = "org_name"
        const val KEY_DEFAULT_MODEL = "default_model"
        const val KEY_INCOGNITO = "incognito_default"
        const val KEY_WHATS_NEW_SEEN = "whats_new_seen_code"
        const val KEY_LIVE_NOTIFY = "live_notification"
        const val KEY_ACCOUNTS = "accounts"
        const val KEY_ACTIVE_ACCOUNT = "active_account"
    }
}
