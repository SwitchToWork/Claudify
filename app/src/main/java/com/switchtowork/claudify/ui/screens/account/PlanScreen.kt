package com.switchtowork.claudify.ui.screens.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.switchtowork.claudify.data.model.OverageInfo
import com.switchtowork.claudify.data.model.SubscriptionInfo
import com.switchtowork.claudify.data.model.UsageInfo
import com.switchtowork.claudify.data.model.UsageLimit
import com.switchtowork.claudify.data.repo.AccountRepository
import com.switchtowork.claudify.data.settings.AuthMode
import com.switchtowork.claudify.data.settings.SettingsStore
import com.switchtowork.claudify.ui.components.ErrorLine
import com.switchtowork.claudify.ui.components.formatDay
import com.switchtowork.claudify.ui.components.resetIn
import com.switchtowork.claudify.ui.graphViewModel
import com.switchtowork.claudify.ui.pebble.PebbleBadge
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleDivider
import com.switchtowork.claudify.ui.pebble.PebbleEmpty
import com.switchtowork.claudify.ui.pebble.PebbleGroup
import com.switchtowork.claudify.ui.pebble.PebbleNavRow
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebbleRoundButton
import com.switchtowork.claudify.ui.pebble.PebbleSectionLabel
import com.switchtowork.claudify.ui.pebble.PebbleTone
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class PlanUiState(
    val loading: Boolean = true,
    val planLabel: String? = null,
    val subscription: SubscriptionInfo? = null,
    val usage: UsageInfo? = null,
    val overage: OverageInfo? = null,
    val error: String? = null,
)

class PlanViewModel(
    private val repo: AccountRepository,
    private val settings: SettingsStore,
) : ViewModel() {
    val isWeb: Boolean get() = settings.authMode == AuthMode.COOKIE

    var state by mutableStateOf(PlanUiState())
        private set

    init {
        load()
    }

    fun load() {
        if (!isWeb) {
            state = state.copy(loading = false)
            return
        }
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            val details = runCatching { repo.account() }.getOrNull()
            val membership =
                details?.memberships?.firstOrNull { it.orgUuid == settings.orgUuid }
                    ?: details?.memberships?.firstOrNull()
            val subscription = runCatching { repo.subscription() }.getOrNull()
            val usage = runCatching { repo.usage() }.getOrNull()
            val overage = runCatching { repo.overage() }.getOrNull()
            state =
                PlanUiState(
                    loading = false,
                    planLabel = membership?.planLabel,
                    subscription = subscription,
                    usage = usage,
                    overage = overage,
                    error = if (usage == null && subscription == null) "Could not load plan usage from claude.ai." else null,
                )
        }
    }
}

/** Plan & usage: the subscription and the live usage windows, from claude.ai's own usage page. */
@Composable
fun PlanScreen(onBack: () -> Unit) {
    val vm = graphViewModel { PlanViewModel(it.account, it.settings) }
    val state = vm.state
    val pal = pebble

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(
                title = "Plan & usage",
                eyebrow = "Settings",
                onBack = onBack,
                actions = {
                    PebbleRoundButton(
                        icon = PebblifyIcons.Refresh,
                        description = "Refresh usage",
                        onClick = vm::load,
                        size = 40.dp,
                        iconSize = 18.dp,
                    )
                },
            )

            if (!vm.isWeb) {
                PebbleEmpty(
                    title = "Usage lives in the Anthropic Console",
                    message = "With an API key, usage and billing are at console.anthropic.com → Usage and Billing. Sign in with claude.ai to see subscription usage here.",
                    icon = PebblifyIcons.Gauge,
                )
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = PebbleDim.gutter)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val sub = state.subscription
                    PebbleCard {
                        Column(Modifier.padding(PebbleDim.cardPad)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = if (state.loading && state.planLabel == null) "Loading…" else "Claude ${state.planLabel ?: "plan"}",
                                        style = PebbleType.sheetTitle,
                                        color = pal.ink,
                                    )
                                    Text(
                                        text = subscriptionLine(sub),
                                        style = PebbleType.body,
                                        color = pal.muted,
                                    )
                                }
                                sub?.status?.takeIf { it.isNotBlank() }?.let { status ->
                                    PebbleBadge(
                                        text = status.replaceFirstChar { it.uppercase() },
                                        tone = if (status.lowercase() == "active") PebbleTone.Ok else PebbleTone.Warn,
                                    )
                                }
                            }
                            if (sub != null) {
                                Spacer(Modifier.height(10.dp))
                                PebbleDivider()
                                PlanFact("Renews", sub.renewsAt?.let { formatDay(it) } ?: sub.planEndsAt?.let { "Ends ${formatDay(it)}" } ?: "—")
                                sub.billingInterval?.takeIf { it.isNotBlank() }?.let { PlanFact("Billing", it.replaceFirstChar { c -> c.uppercase() }) }
                                sub.paymentBrand?.takeIf { it.isNotBlank() }?.let { PlanFact("Payment", it.replaceFirstChar { c -> c.uppercase() }) }
                            }
                        }
                    }

                    if (state.error != null) {
                        Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ErrorLine(state.error)
                        }
                    }

                    PebbleSectionLabel("Usage")
                    val five = state.usage?.fiveHour
                    val week = state.usage?.sevenDay
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        UsageCard(
                            label = "5-hour window",
                            percent = five?.utilization,
                            resetsAt = five?.resetsAt,
                            modifier = Modifier.weight(1f),
                        )
                        UsageCard(
                            label = "Weekly · all models",
                            percent = week?.utilization,
                            resetsAt = week?.resetsAt,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    val scoped = state.usage?.limits?.filter { it.kind == "weekly_scoped" }.orEmpty()
                    if (scoped.isNotEmpty()) {
                        PebbleSectionLabel("Model limits")
                        PebbleCard {
                            scoped.forEachIndexed { index, limit ->
                                if (index > 0) PebbleDivider(startInset = PebbleDim.cardPad)
                                ScopedLimitRow(limit)
                            }
                        }
                    }

                    state.overage?.takeIf { it.enabled }?.let { overage ->
                        PebbleGroup(header = "Extra usage") {
                            PebbleNavRow(
                                title = "Extra usage",
                                subtitle = overageLine(overage),
                                icon = PebblifyIcons.AccountBalanceWallet,
                            )
                        }
                    }

                    Text(
                        "Figures come from claude.ai's usage page — they refresh when you open this screen or tap the refresh button. " +
                            "Manage or cancel your plan at claude.ai → Settings → Billing.",
                        style = PebbleType.caption,
                        color = pal.muted,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 14.dp),
                    )
                }
            }
        }
    }
}

private fun subscriptionLine(sub: SubscriptionInfo?): String {
    if (sub == null) return "Subscription details"
    val parts = buildList {
        sub.planName?.takeIf { it.isNotBlank() }?.let { add(it) }
        sub.billingInterval?.takeIf { it.isNotBlank() }?.let { add("billed ${it.lowercase()}") }
    }
    return parts.joinToString(" · ").ifBlank { "Subscription details" }
}

private fun overageLine(overage: OverageInfo): String {
    val used = overage.usedCredits
    val limit = overage.monthlyLimit
    val dollar = "$"
    return when {
        used != null && limit != null -> "$dollar${"%.2f".format(used)} used of $dollar${"%.2f".format(limit)} this month"
        used != null -> "$dollar${"%.2f".format(used)} used this month"
        else -> "Enabled"
    }
}

@Composable
private fun PlanFact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = PebbleType.body, color = pebble.muted, modifier = Modifier.weight(1f))
        Text(value, style = PebbleType.body, color = pebble.ink)
    }
}

/** One usage window: its name, the percentage, a bar, and when it resets. */
@Composable
private fun UsageCard(
    label: String,
    percent: Double?,
    resetsAt: String?,
    modifier: Modifier = Modifier,
) {
    val pal = pebble
    PebbleCard(modifier, radius = PebbleDim.panel) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 13.dp)) {
            Text(label, style = PebbleType.statLabel, color = pal.muted, maxLines = 2)
            Text(
                text = if (percent == null) "—" else "${percent.roundToInt()}%",
                style = PebbleType.stat,
                color = pal.ink,
            )
            Spacer(Modifier.height(6.dp))
            UsageBar(percent ?: 0.0)
            if (resetsAt != null) {
                Text(resetIn(resetsAt), style = PebbleType.caption, color = pal.muted, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun ScopedLimitRow(limit: UsageLimit) {
    val pal = pebble
    Column(Modifier.fillMaxWidth().padding(horizontal = PebbleDim.cardPad, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                limit.scope?.model?.displayName ?: "Model",
                style = PebbleType.row,
                color = pal.ink,
                modifier = Modifier.weight(1f),
            )
            Text("${(limit.percent ?: 0.0).roundToInt()}%", style = PebbleType.label, color = pal.muted)
        }
        Spacer(Modifier.height(8.dp))
        UsageBar(limit.percent ?: 0.0)
        if (limit.resetsAt != null) {
            Text(resetIn(limit.resetsAt), style = PebbleType.caption, color = pal.muted, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** A pill-shaped track filled to [percent], accent normally, warn near the limit, danger at the top. */
@Composable
fun UsageBar(percent: Double, modifier: Modifier = Modifier) {
    val pal = pebble
    val fraction = (percent / 100.0).coerceIn(0.0, 1.0).toFloat()
    val color =
        when {
            percent >= 90 -> pal.danger
            percent >= 70 -> pal.warn
            else -> pal.accent
        }
    Box(
        modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(50))
            .background(pal.seg),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(color),
        )
    }
}
