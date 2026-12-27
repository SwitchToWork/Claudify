package com.switchtowork.claudify.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The signed-in Claude account, from claude.ai's /api/account. */
data class AccountDetails(
    val uuid: String? = null,
    val email: String? = null,
    val fullName: String? = null,
    val memberships: List<Membership> = emptyList(),
)

data class Membership(
    val orgUuid: String? = null,
    val orgName: String? = null,
    val role: String? = null,
    val capabilities: List<String> = emptyList(),
    val billingType: String? = null,
) {
    /** "Max", "Pro", "Team", "Enterprise" or "Free", read from the organization's capabilities. */
    val planLabel: String
        get() {
            val caps = capabilities.map { it.lowercase() }
            return when {
                caps.any { it.contains("max") } -> "Max"
                caps.any { it.contains("enterprise") } -> "Enterprise"
                caps.any { it.contains("team") } -> "Team"
                caps.any { it.contains("pro") } -> "Pro"
                else -> "Free"
            }
        }
}

/** Subscription state from /api/organizations/{org}/subscription_details. */
data class SubscriptionInfo(
    val status: String? = null,
    val billingInterval: String? = null,
    val renewsAt: String? = null,
    val planEndsAt: String? = null,
    val paymentBrand: String? = null,
    val planName: String? = null,
)

/** One usage window from /api/organizations/{org}/usage: utilization is 0–100. */
@Serializable
data class UsageWindow(
    val utilization: Double? = null,
    @SerialName("resets_at") val resetsAt: String? = null,
)

@Serializable
data class ScopedModel(val id: String? = null, @SerialName("display_name") val displayName: String? = null)

@Serializable
data class LimitScope(val model: ScopedModel? = null, val surface: String? = null)

@Serializable
data class UsageLimit(
    val kind: String? = null,
    val group: String? = null,
    val percent: Double? = null,
    @SerialName("resets_at") val resetsAt: String? = null,
    val scope: LimitScope? = null,
)

@Serializable
data class UsageInfo(
    @SerialName("five_hour") val fiveHour: UsageWindow? = null,
    @SerialName("seven_day") val sevenDay: UsageWindow? = null,
    val limits: List<UsageLimit>? = null,
)

/** Extra usage (metered overage) from /api/organizations/{org}/overage_spend_limit. */
data class OverageInfo(
    val enabled: Boolean = false,
    val usedCredits: Double? = null,
    val monthlyLimit: Double? = null,
)

/** A connector (remote MCP server) on the account, as the connectors page lists it. */
data class Connector(
    val uuid: String,
    val name: String,
    val url: String? = null,
    val connected: Boolean? = null,
    val authStatus: String? = null,
    val toolCount: Int? = null,
) {
    val needsSignIn: Boolean
        get() = connected != true && authStatus != null && authStatus != "authenticated"

    val statusLabel: String
        get() =
            when {
                connected == true -> "Connected"
                needsSignIn -> "Needs sign-in"
                else -> "Not connected"
            }
}
