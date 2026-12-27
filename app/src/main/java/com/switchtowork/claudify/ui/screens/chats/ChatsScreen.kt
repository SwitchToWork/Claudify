package com.switchtowork.claudify.ui.screens.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.switchtowork.claudify.data.model.ConversationSummary
import com.switchtowork.claudify.data.model.ModelCatalog
import com.switchtowork.claudify.ui.LocalAppGraph
import com.switchtowork.claudify.ui.components.ConfirmDialog
import com.switchtowork.claudify.ui.components.ErrorLine
import com.switchtowork.claudify.ui.components.NavBarSpacer
import com.switchtowork.claudify.ui.components.PebbleActionSheet
import com.switchtowork.claudify.ui.components.SheetAction
import com.switchtowork.claudify.ui.components.TextInputDialog
import com.switchtowork.claudify.ui.components.dayBucket
import com.switchtowork.claudify.ui.components.relativeTime
import com.switchtowork.claudify.ui.graphViewModel
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleDivider
import com.switchtowork.claudify.ui.pebble.PebbleEmpty
import com.switchtowork.claudify.ui.pebble.PebbleNavRow
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePill
import com.switchtowork.claudify.ui.pebble.PebbleRoundButton
import com.switchtowork.claudify.ui.pebble.PebbleSearchField
import com.switchtowork.claudify.ui.pebble.PebbleSectionLabel
import com.switchtowork.claudify.ui.pebble.PebbleSkeleton
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble

private val bucketOrder = listOf("Today", "Yesterday", "Previous 7 days", "Previous 30 days", "Older")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(
    onOpenChat: (String) -> Unit,
    onNewChat: () -> Unit,
    active: Boolean = true,
) {
    val vm = graphViewModel { ChatsViewModel(it.chats) }
    val state = vm.state
    val pal = pebble

    // The tab stays composed; every time it comes back to the front it refreshes silently, and a
    // switch of account resets it before that.
    val epoch = LocalAppGraph.current.settings.accountEpoch
    LaunchedEffect(active, epoch) { if (active) vm.onTabActive(epoch) }

    var actionChat by remember { mutableStateOf<ConversationSummary?>(null) }
    var renameChat by remember { mutableStateOf<ConversationSummary?>(null) }
    var deleteChat by remember { mutableStateOf<ConversationSummary?>(null) }

    val query = state.query.trim()
    // Filtering and day-bucketing only run when the data, the query or the filter changes — not on
    // every recomposition (each keystroke used to re-walk the whole list three times).
    val sections =
        remember(state.chats, query, state.starredOnly) {
            val filtered =
                state.chats
                    .filter { !state.starredOnly || it.isStarred }
                    .filter {
                        query.isEmpty() ||
                            it.name.contains(query, ignoreCase = true) ||
                            (it.summary ?: "").contains(query, ignoreCase = true)
                    }
            val grouped = filtered.groupBy { dayBucket(it.updatedAt) }
            bucketOrder.mapNotNull { bucket -> grouped[bucket]?.let { bucket to it } }
        }

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(
                title = "Chats",
                eyebrow = "Claudify",
                actions = {
                    PebbleRoundButton(
                        icon = PebblifyIcons.Add,
                        description = "New chat",
                        onClick = onNewChat,
                        filled = true,
                    )
                },
            )
            Column(Modifier.padding(horizontal = PebbleDim.gutter)) {
                PebbleSearchField(
                    value = state.query,
                    onValueChange = vm::setQuery,
                    placeholder = "Search chats",
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PebblePill(
                        text = "All",
                        selected = !state.starredOnly,
                        onClick = { vm.setStarredOnly(false) },
                    )
                    PebblePill(
                        text = "Starred",
                        selected = state.starredOnly,
                        onClick = { vm.setStarredOnly(true) },
                        icon = PebblifyIcons.Star,
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = { vm.refresh(user = true) },
                modifier = Modifier.fillMaxSize(),
            ) {
            when {
                state.loading && state.chats.isEmpty() -> {
                    Column(
                        Modifier.padding(horizontal = PebbleDim.gutter, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PebbleCard {
                            Column(Modifier.padding(PebbleDim.cardPad), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                PebbleSkeleton(Modifier.fillMaxWidth(0.7f), height = 18.dp)
                                PebbleSkeleton(Modifier.fillMaxWidth(0.45f), height = 14.dp)
                            }
                        }
                        PebbleCard {
                            Column(Modifier.padding(PebbleDim.cardPad), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                PebbleSkeleton(Modifier.fillMaxWidth(0.6f), height = 18.dp)
                                PebbleSkeleton(Modifier.fillMaxWidth(0.35f), height = 14.dp)
                            }
                        }
                    }
                }
                state.error != null && state.chats.isEmpty() -> {
                    Column(Modifier.padding(horizontal = PebbleDim.gutter, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ErrorLine(state.error)
                        PebblePill(text = "Try again", onClick = vm::refresh, icon = PebblifyIcons.Refresh)
                    }
                }
                sections.isEmpty() -> {
                    PebbleEmpty(
                        title = if (query.isNotEmpty() || state.starredOnly) "Nothing matches" else "No chats yet",
                        message =
                            if (query.isNotEmpty() || state.starredOnly) {
                                "Try a different search, or clear the Starred filter."
                            } else {
                                "Start a chat and it will show up here, grouped by the day you last spoke."
                            },
                        icon = if (state.starredOnly) PebblifyIcons.Star else PebblifyIcons.Forum,
                        actionLabel = if (query.isNotEmpty() || state.starredOnly) null else "Start a chat",
                        onAction = onNewChat,
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = PebbleDim.gutter, end = PebbleDim.gutter, top = 10.dp, bottom = 8.dp),
                    ) {
                        sections.forEach { (bucket, chats) ->
                            item(key = "h-$bucket") { PebbleSectionLabel(bucket) }
                            item(key = "c-$bucket") {
                                PebbleCard(modifier = Modifier.animateItem()) {
                                    chats.forEachIndexed { index, chat ->
                                        if (index > 0) PebbleDivider(startInset = PebbleDim.cardPad)
                                        ChatRow(
                                            chat = chat,
                                            onClick = { onOpenChat(chat.uuid) },
                                            onLongClick = { actionChat = chat },
                                        )
                                    }
                                }
                            }
                        }
                        item { NavBarSpacer() }
                    }
                }
            }
            }
        }
    }

    actionChat?.let { chat ->
        PebbleActionSheet(
            title = chat.name.ifBlank { "Untitled chat" },
            subtitle = ModelCatalog.labelFor(chat.model),
            actions =
                listOf(
                    SheetAction("Rename", PebblifyIcons.Edit) { renameChat = chat },
                    SheetAction(
                        if (chat.isStarred) "Remove star" else "Star",
                        if (chat.isStarred) PebblifyIcons.StarFilled else PebblifyIcons.Star,
                    ) { vm.setStarred(chat.uuid, !chat.isStarred) },
                    SheetAction("Delete chat", PebblifyIcons.Trash, danger = true) { deleteChat = chat },
                ),
            onDismiss = { actionChat = null },
        )
    }

    renameChat?.let { chat ->
        TextInputDialog(
            title = "Rename chat",
            initial = chat.name,
            confirmLabel = "Rename",
            onConfirm = { vm.rename(chat.uuid, it) },
            onDismiss = { renameChat = null },
        )
    }

    deleteChat?.let { chat ->
        ConfirmDialog(
            title = "Delete this chat?",
            message = "“${chat.name.ifBlank { "Untitled chat" }}” will be removed from your Claude account. This cannot be undone.",
            confirmLabel = "Delete",
            danger = true,
            onConfirm = { vm.delete(chat.uuid) },
            onDismiss = { deleteChat = null },
        )
    }
}

@Composable
private fun ChatRow(
    chat: ConversationSummary,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val subtitle =
        listOfNotNull(
            ModelCatalog.labelFor(chat.model).takeIf { it.isNotBlank() && it != "Claude" },
            relativeTime(chat.updatedAt).takeIf { it.isNotBlank() },
            "In a project".takeIf { chat.projectUuid != null },
        ).joinToString(" · ")
    PebbleNavRow(
        title = chat.name.ifBlank { "Untitled chat" },
        subtitle = subtitle.ifBlank { null },
        onClick = onClick,
        onLongClick = onLongClick,
        trailing =
            if (chat.isStarred) {
                {
                    Icon(PebblifyIcons.StarFilled, "Starred", tint = pebble.accent, modifier = Modifier.size(18.dp))
                }
            } else {
                null
            },
    )
}

/** The small line a chat row uses when there is no summary; kept for future use by search. */
@Composable
private fun SummaryLine(text: String) {
    Box(Modifier.fillMaxWidth()) {
        Text(text, style = PebbleType.caption, color = pebble.muted, maxLines = 2)
    }
}
