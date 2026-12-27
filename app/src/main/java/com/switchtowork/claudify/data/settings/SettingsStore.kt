package com.switchtowork.claudify.data.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.switchtowork.claudify.BuildConfig
import com.switchtowork.claudify.data.model.ModelCatalog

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

    /** True when the chosen sign-in has what it needs. */
    val isSignedIn: Boolean
        get() =
            when (authMode) {
                AuthMode.COOKIE -> cookie.isNotBlank() && orgUuid.isNotBlank()
                AuthMode.API_KEY -> apiKey.isNotBlank()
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

    /** Forget the account. Appearance preferences are kept: they are the listener's, not Claude's. */
    fun signOut() {
        cookie = ""
        apiKey = ""
        orgUuid = ""
        orgName = ""
        prefs.edit()
            .remove(KEY_COOKIE)
            .remove(KEY_API_KEY)
            .remove(KEY_ORG_UUID)
            .remove(KEY_ORG_NAME)
            .apply()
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
    }
}
