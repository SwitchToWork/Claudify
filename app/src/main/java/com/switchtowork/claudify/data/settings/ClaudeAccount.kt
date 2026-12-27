package com.switchtowork.claudify.data.settings

import kotlinx.serialization.Serializable

/**
 * One connected Claude account. Every account carries its own session (a claude.ai cookie + the
 * organization that cookie can chat in, or an Anthropic API key), so any number of them can live
 * side by side in the app; [SettingsStore.activeAccountId] picks which one the screens read.
 */
@Serializable
data class ClaudeAccount(
    val id: String,
    /** [AuthMode] name: "COOKIE" or "API_KEY". */
    val mode: String = AuthMode.COOKIE.name,
    /** Shown in the accounts list — the account email, or "Anthropic API key". */
    val label: String = "Claude account",
    /** A second line: the organization name, or the key's last characters. */
    val detail: String = "",
    val cookie: String = "",
    val apiKey: String = "",
    val orgUuid: String = "",
    val orgName: String = "",
) {
    val authMode: AuthMode
        get() = runCatching { AuthMode.valueOf(mode) }.getOrDefault(AuthMode.COOKIE)
}
