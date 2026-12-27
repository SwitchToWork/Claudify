package com.switchtowork.claudify.ui.screens.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.switchtowork.claudify.data.model.AccountDetails
import com.switchtowork.claudify.data.model.SubscriptionInfo
import com.switchtowork.claudify.data.repo.AccountRepository
import com.switchtowork.claudify.data.settings.AuthMode
import com.switchtowork.claudify.data.settings.SettingsStore
import com.switchtowork.claudify.ui.components.ConfirmDialog
import com.switchtowork.claudify.ui.components.ErrorLine
import com.switchtowork.claudify.ui.components.RowIconButton
import com.switchtowork.claudify.ui.graphViewModel
import com.switchtowork.claudify.ui.pebble.PebbleBadge
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleDivider
import com.switchtowork.claudify.ui.pebble.PebbleGroup
import com.switchtowork.claudify.ui.pebble.PebbleNavRow
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePill
import com.switchtowork.claudify.ui.pebble.PebbleTone
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.launch

data class AccountUiState(
    val loading: Boolean = true,
    val account: AccountDetails? = null,
    val subscription: SubscriptionInfo? = null,
    val error: String? = null,
)

class AccountViewModel(
    private val repo: AccountRepository,
    private val settings: SettingsStore,
) : ViewModel() {
    val isWeb: Boolean get() = settings.authMode == AuthMode.COOKIE

    var state by mutableStateOf(AccountUiState())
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
            runCatching {
                val account = repo.account()
                val subscription = runCatching { repo.subscription() }.getOrNull()
                account to subscription
            }.onSuccess { (account, subscription) ->
                state = state.copy(loading = false, account = account, subscription = subscription)
            }.onFailure { e ->
                state = state.copy(loading = false, error = e.message ?: "Could not load your account.")
            }
        }
    }
}

/** The Account page: who is signed in, which organization, which plan — and sign out. */
@Composable
fun AccountScreen(
    onBack: () -> Unit,
    onOpenPlan: () -> Unit,
    onSignedOut: () -> Unit,
    onAddAccount: () -> Unit,
) {
    val pal = pebble
    val vm = graphViewModel { AccountViewModel(it.account, it.settings) }
    val state = vm.state
    val graph = com.switchtowork.claudify.ui.LocalAppGraph.current
    val settings = graph.settings

    var showSignOut by remember { mutableStateOf(false) }

    // Switching accounts swaps the live session; reload this page for the new one.
    LaunchedEffect(settings.activeAccountId) { vm.load() }

    val account = state.account
    val orgUuid = settings.orgUuid
    val membership =
        account?.memberships?.firstOrNull { it.orgUuid == orgUuid }
            ?: account?.memberships?.firstOrNull()
    val displayName = account?.fullName?.takeIf { it.isNotBlank() } ?: account?.email?.substringBefore('@')
    val initial = displayName?.firstOrNull()?.uppercaseChar()?.toString() ?: "C"

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(title = "Account", eyebrow = "Settings", onBack = onBack)

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PebbleDim.gutter)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PebbleCard {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(64.dp).clip(CircleShape).background(pal.soft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(initial, style = PebbleType.title, color = pal.accentDeep)
                        }
                        if (displayName != null) {
                            Text(
                                displayName,
                                style = PebbleType.sheetTitle,
                                color = pal.ink,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                        Text(
                            text = account?.email ?: if (vm.isWeb) "claude.ai account" else "Anthropic API key",
                            style = PebbleType.body,
                            color = pal.muted,
                            textAlign = TextAlign.Center,
                        )
                        if (membership != null) {
                            PebbleBadge(
                                text = "Claude ${membership.planLabel}",
                                tone = PebbleTone.Accent,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                    }
                }

                if (state.error != null) {
                    Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ErrorLine(state.error)
                        PebblePill(text = "Try again", onClick = vm::load, icon = PebblifyIcons.Refresh)
                    }
                }

                PebbleGroup(header = "Account") {
                    PebbleNavRow(
                        title = "Email",
                        subtitle = account?.email ?: if (vm.isWeb) (if (state.loading) "Loading…" else "Not available") else "Not applicable with an API key",
                        icon = PebblifyIcons.AccountCircle,
                    )
                    PebbleDivider(startInset = PebbleDim.cardPad)
                    PebbleNavRow(
                        title = "Organization",
                        subtitle = membership?.orgName?.takeIf { it.isNotBlank() } ?: settings.orgName.ifBlank { "Personal" },
                        icon = PebblifyIcons.BusinessCenter,
                    )
                    PebbleDivider(startInset = PebbleDim.cardPad)
                    PebbleNavRow(
                        title = "Plan",
                        subtitle =
                            when {
                                membership != null -> "Claude ${membership.planLabel}" + (state.subscription?.status?.let { " · $it" } ?: "")
                                !vm.isWeb -> "Billed in the Anthropic Console"
                                state.loading -> "Loading…"
                                else -> "Tap to see usage"
                            },
                        icon = PebblifyIcons.Spark,
                        chevron = true,
                        onClick = onOpenPlan,
                    )
                    PebbleDivider(startInset = PebbleDim.cardPad)
                    PebbleNavRow(
                        title = "Signed in with",
                        subtitle = if (vm.isWeb) "claude.ai cookie" else "Anthropic API key (stored on this device)",
                        icon = PebblifyIcons.Key,
                    )
                }

                val accounts = settings.accounts
                PebbleGroup(
                    header = "Accounts",
                    footer = "Every connected account keeps its own session. Switching changes the chats, projects, plan and connectors you see; the others stay connected.",
                ) {
                    accounts.forEachIndexed { index, entry ->
                        if (index > 0) PebbleDivider(startInset = PebbleDim.cardPad)
                        val active = entry.id == settings.activeAccountId
                        PebbleNavRow(
                            title = entry.label,
                            subtitle =
                                entry.detail.ifBlank {
                                    if (entry.authMode == AuthMode.API_KEY) "Anthropic API key" else "claude.ai"
                                },
                            icon = if (entry.authMode == AuthMode.API_KEY) PebblifyIcons.Key else PebblifyIcons.Person,
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (active) {
                                        PebbleBadge("Active", tone = PebbleTone.Accent)
                                    } else {
                                        RowIconButton(
                                            icon = PebblifyIcons.Trash,
                                            description = "Remove account",
                                            onClick = { settings.removeAccount(entry.id) },
                                        )
                                        PebblePill(text = "Switch", onClick = { settings.switchTo(entry.id) })
                                    }
                                }
                            },
                        )
                    }
                    if (accounts.isNotEmpty()) PebbleDivider(startInset = PebbleDim.cardPad)
                    PebbleNavRow(
                        title = "Add account",
                        subtitle = "Sign in with another claude.ai account or API key",
                        icon = PebblifyIcons.Add,
                        chevron = true,
                        onClick = onAddAccount,
                    )
                }

                PebbleGroup(
                    header = "Session",
                    footer =
                        if (vm.isWeb) {
                            "Signing out forgets the saved cookie on this device. Your chats and projects stay on your Claude account."
                        } else {
                            "Signing out forgets the saved API key on this device. Chats stored on this device are kept until you clear the app."
                        },
                ) {
                    PebbleNavRow(
                        title = "Sign out",
                        icon = PebblifyIcons.Logout,
                        onClick = { showSignOut = true },
                    )
                }
            }
        }
    }

    if (showSignOut) {
        ConfirmDialog(
            title = "Sign out?",
            message =
                if (settings.accounts.size > 1) {
                    "Claudify will forget this account on this device and switch to the next connected one."
                } else {
                    "Claudify will forget the saved sign-in on this device."
                },
            confirmLabel = "Sign out",
            danger = true,
            onConfirm = {
                settings.signOut()
                if (settings.isSignedIn) vm.load() else onSignedOut()
            },
            onDismiss = { showSignOut = false },
        )
    }
}
