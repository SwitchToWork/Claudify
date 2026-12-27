package com.switchtowork.claudify.ui.screens.connectors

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.switchtowork.claudify.data.model.Connector
import com.switchtowork.claudify.data.repo.AccountRepository
import com.switchtowork.claudify.ui.components.ConfirmDialog
import com.switchtowork.claudify.ui.components.ErrorLine
import com.switchtowork.claudify.ui.components.RowIconButton
import com.switchtowork.claudify.ui.components.TextInputDialog
import com.switchtowork.claudify.ui.graphViewModel
import com.switchtowork.claudify.ui.pebble.PebbleBadge
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleEmpty
import com.switchtowork.claudify.ui.pebble.PebbleNavRow
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePill
import com.switchtowork.claudify.ui.pebble.PebbleRoundButton
import com.switchtowork.claudify.ui.pebble.PebbleTone
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.launch

data class ConnectorsUiState(
    val loading: Boolean = true,
    val connectors: List<Connector> = emptyList(),
    val error: String? = null,
    val working: Boolean = false,
)

class ConnectorsViewModel(private val repo: AccountRepository) : ViewModel() {
    var state by mutableStateOf(ConnectorsUiState())
        private set

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            state = state.copy(loading = state.connectors.isEmpty(), error = null)
            runCatching { repo.connectors() }
                .onSuccess { list -> state = state.copy(loading = false, connectors = list) }
                .onFailure { e -> state = state.copy(loading = false, error = e.message ?: "Could not load your connectors.") }
        }
    }

    fun add(name: String, url: String) {
        val cleanName = name.trim()
        val cleanUrl = url.trim()
        if (cleanName.isEmpty() || cleanUrl.isEmpty()) return
        state = state.copy(working = true, error = null)
        viewModelScope.launch {
            runCatching {
                repo.addConnector(cleanName, cleanUrl)
                repo.connectors()
            }.onSuccess { list -> state = state.copy(working = false, connectors = list) }
                .onFailure { e -> state = state.copy(working = false, error = e.message ?: "Could not add that connector.") }
        }
    }

    fun delete(uuid: String) {
        viewModelScope.launch {
            runCatching {
                repo.deleteConnector(uuid)
                repo.connectors()
            }.onSuccess { list -> state = state.copy(connectors = list) }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not remove that connector.") }
        }
    }
}

/** Connectors: the remote MCP servers on the account — list, add by URL, remove. */
@Composable
fun ConnectorsScreen(onBack: () -> Unit) {
    val vm = graphViewModel { ConnectorsViewModel(it.account) }
    val state = vm.state
    val pal = pebble

    var showAdd by remember { mutableStateOf(false) }
    var addStep by remember { mutableStateOf(0) }
    var draftName by remember { mutableStateOf("") }
    var connectorToDelete by remember { mutableStateOf<Connector?>(null) }

    fun closeAdd() {
        showAdd = false
        addStep = 0
        draftName = ""
    }

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(
                title = "Connectors",
                eyebrow = "Settings",
                onBack = onBack,
                actions = {
                    PebbleRoundButton(
                        icon = PebblifyIcons.Add,
                        description = "Add connector",
                        onClick = { showAdd = true },
                        filled = true,
                    )
                },
            )

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PebbleDim.gutter)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.error != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ErrorLine(state.error)
                        PebblePill(text = "Try again", onClick = vm::refresh, icon = PebblifyIcons.Refresh)
                    }
                }

                when {
                    state.loading && state.connectors.isEmpty() -> {
                        Text("Loading connectors…", style = PebbleType.body, color = pal.muted, modifier = Modifier.padding(vertical = 12.dp))
                    }
                    state.connectors.isEmpty() && state.error == null -> {
                        PebbleEmpty(
                            title = "No connectors yet",
                            message = "A connector is a remote MCP server Claude can use in chats — Notion, Slack, or a custom server of your own. Add one by its URL.",
                            icon = PebblifyIcons.Link,
                            actionLabel = "Add connector",
                            onAction = { showAdd = true },
                        )
                    }
                    else -> {
                        state.connectors.forEach { connector ->
                            ConnectorCard(
                                connector = connector,
                                onDelete = { connectorToDelete = connector },
                            )
                        }
                    }
                }

                Text(
                    "Adding a connector registers its URL on your Claude account. If the server asks for a sign-in (OAuth), finish that step at claude.ai → Settings → Connectors, then refresh this page.",
                    style = PebbleType.caption,
                    color = pal.muted,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp),
                )
            }
        }
    }

    if (showAdd) {
        if (addStep == 0) {
            TextInputDialog(
                title = "Add connector",
                initial = draftName,
                placeholder = "Name (e.g. Notion)",
                confirmLabel = "Next",
                onConfirm = {
                    draftName = it.trim()
                    addStep = 1
                },
                onDismiss = { closeAdd() },
            )
        } else {
            TextInputDialog(
                title = "Server URL",
                initial = "",
                placeholder = "https://mcp.example.com/mcp",
                confirmLabel = if (state.working) "Adding…" else "Add",
                onConfirm = { url ->
                    vm.add(draftName, url)
                    closeAdd()
                },
                onDismiss = { closeAdd() },
            )
        }
    }

    connectorToDelete?.let { connector ->
        ConfirmDialog(
            title = "Remove this connector?",
            message = "“${connector.name}” will be removed from your Claude account. Chats that used its tools are not affected.",
            confirmLabel = "Remove",
            danger = true,
            onConfirm = { vm.delete(connector.uuid) },
            onDismiss = { connectorToDelete = null },
        )
    }
}

@Composable
private fun ConnectorCard(connector: Connector, onDelete: () -> Unit) {
    val pal = pebble
    val tone =
        when {
            connector.connected == true -> PebbleTone.Ok
            connector.needsSignIn -> PebbleTone.Warn
            else -> PebbleTone.Quiet
        }
    PebbleCard {
        PebbleNavRow(
            title = connector.name,
            subtitle =
                listOfNotNull(
                    connector.url?.takeIf { it.isNotBlank() },
                    connector.toolCount?.let { count -> if (count == 1) "1 tool" else "$count tools" },
                ).joinToString(" · ").ifBlank { "Connector" },
            leading = {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(pal.soft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(PebblifyIcons.Link, null, tint = pal.accentDeep, modifier = Modifier.size(20.dp))
                }
            },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PebbleBadge(connector.statusLabel, tone = tone)
                    RowIconButton(
                        icon = PebblifyIcons.Trash,
                        description = "Remove connector",
                        onClick = onDelete,
                    )
                }
            },
        )
    }
}
