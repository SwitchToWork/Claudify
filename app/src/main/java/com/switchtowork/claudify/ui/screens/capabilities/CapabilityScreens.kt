package com.switchtowork.claudify.ui.screens.capabilities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.switchtowork.claudify.data.model.MemoryDoc
import com.switchtowork.claudify.data.model.MemorySettings
import com.switchtowork.claudify.data.model.MemoryTopic
import com.switchtowork.claudify.data.model.SkillItem
import com.switchtowork.claudify.data.model.StyleItem
import com.switchtowork.claudify.data.repo.AccountRepository
import com.switchtowork.claudify.ui.components.ErrorLine
import com.switchtowork.claudify.ui.components.MarkdownText
import com.switchtowork.claudify.ui.components.relativeTime
import com.switchtowork.claudify.ui.graphViewModel
import com.switchtowork.claudify.ui.pebble.PebbleBadge
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleDivider
import com.switchtowork.claudify.ui.pebble.PebbleEmpty
import com.switchtowork.claudify.ui.pebble.PebbleNavRow
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePill
import com.switchtowork.claudify.ui.pebble.PebbleRoundButton
import com.switchtowork.claudify.ui.pebble.PebbleSheetHeader
import com.switchtowork.claudify.ui.pebble.PebbleTone
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.launch

// ── Memory ──────────────────────────────────────────────────────────────────

data class MemoryUiState(
    val loading: Boolean = true,
    val settings: MemorySettings = MemorySettings(),
    val doc: MemoryDoc? = null,
    val topics: List<MemoryTopic> = emptyList(),
    val error: String? = null,
    val topicTitle: String? = null,
    val topicContent: String? = null,
    val topicLoading: Boolean = false,
)

class MemoryViewModel(private val repo: AccountRepository) : ViewModel() {
    var state by mutableStateOf(MemoryUiState())
        private set

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            runCatching {
                val settings = repo.memorySettings()
                val doc = runCatching { repo.memory() }.getOrNull()
                val topics =
                    if (settings.melange) runCatching { repo.memoryTopics() }.getOrDefault(emptyList()) else emptyList()
                Triple(settings, doc, topics)
            }.onSuccess { (settings, doc, topics) ->
                state = state.copy(loading = false, settings = settings, doc = doc, topics = topics)
            }.onFailure { e ->
                state = state.copy(loading = false, error = e.message ?: "Could not load memory.")
            }
        }
    }

    fun openTopic(topic: MemoryTopic) {
        state = state.copy(topicTitle = topic.displayName, topicContent = null, topicLoading = true)
        viewModelScope.launch {
            val content = runCatching { repo.readMemoryTopic(topic.path) }.getOrNull()
            state = state.copy(topicLoading = false, topicContent = content ?: "Could not read this memory topic.")
        }
    }

    fun closeTopic() {
        state = state.copy(topicTitle = null, topicContent = null, topicLoading = false)
    }
}

/** What Claude remembers about you: the on/off state, the summary (or topics) it keeps. Read-only. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen(onBack: () -> Unit) {
    val vm = graphViewModel { MemoryViewModel(it.account) }
    val state = vm.state
    val pal = pebble

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(
                title = "Memory",
                eyebrow = "Settings",
                onBack = onBack,
                actions = {
                    PebbleRoundButton(
                        icon = PebblifyIcons.Refresh,
                        description = "Refresh memory",
                        onClick = vm::load,
                        size = 40.dp,
                        iconSize = 18.dp,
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
                when {
                    state.loading && state.doc == null && state.topics.isEmpty() -> {
                        Text("Loading memory…", style = PebbleType.body, color = pal.muted, modifier = Modifier.padding(vertical = 12.dp))
                    }
                    state.error != null -> {
                        ErrorLine(state.error)
                        PebblePill(text = "Try again", onClick = vm::load, icon = PebblifyIcons.Refresh)
                    }
                    !state.settings.enabled -> {
                        PebbleEmpty(
                            title = "Memory is off",
                            message = "Claude's memory is turned off for this account. Turn it on at claude.ai → Settings → Capabilities → Memory.",
                            icon = PebblifyIcons.Memory,
                        )
                    }
                    else -> {
                        PebbleCard {
                            Row(
                                Modifier.fillMaxWidth().padding(PebbleDim.cardPad),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(pal.soft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(PebblifyIcons.Memory, null, tint = pal.accentDeep, modifier = Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Memory is on", style = PebbleType.row, color = pal.ink)
                                    Text(
                                        if (state.settings.searchEnabled) "Claude remembers across chats and can search past ones." else "Claude remembers across chats.",
                                        style = PebbleType.body,
                                        color = pal.muted,
                                    )
                                }
                                PebbleBadge("On", tone = PebbleTone.Ok)
                            }
                        }

                        if (state.topics.isNotEmpty()) {
                            Text("Topics Claude remembers", style = PebbleType.section, color = pal.muted, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
                            PebbleCard {
                                state.topics.forEachIndexed { index, topic ->
                                    if (index > 0) PebbleDivider(startInset = PebbleDim.cardPad)
                                    PebbleNavRow(
                                        title = topic.displayName,
                                        subtitle = topic.description?.takeIf { it.isNotBlank() }
                                            ?: relativeTime(topic.updatedAt).takeIf { it.isNotBlank() }?.let { "Updated $it" }
                                            ?: "Memory topic",
                                        icon = PebblifyIcons.Memory,
                                        chevron = true,
                                        onClick = { vm.openTopic(topic) },
                                    )
                                }
                            }
                        } else if (state.doc != null) {
                            Text("What Claude remembers", style = PebbleType.section, color = pal.muted, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
                            PebbleCard {
                                Column(Modifier.padding(PebbleDim.cardPad)) {
                                    MarkdownText(state.doc.text)
                                    val updated = relativeTime(state.doc.updatedAt)
                                    if (updated.isNotBlank()) {
                                        Text(
                                            "Updated $updated",
                                            style = PebbleType.caption,
                                            color = pal.muted,
                                            modifier = Modifier.padding(top = 10.dp),
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                "Claude has not written a memory summary yet. It regenerates each night.",
                                style = PebbleType.body,
                                color = pal.muted,
                            )
                        }

                        Text(
                            "Read-only here. Edit or clear memory at claude.ai → Settings → Capabilities → Memory.",
                            style = PebbleType.caption,
                            color = pal.muted,
                            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp),
                        )
                    }
                }
            }
        }
    }

    val title = state.topicTitle
    if (title != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = vm::closeTopic,
            sheetState = sheetState,
            containerColor = pal.bg,
            shape = RoundedCornerShape(topStart = PebbleDim.card, topEnd = PebbleDim.card),
            dragHandle = null,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.85f)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp),
            ) {
                PebbleSheetHeader(title = title, onClose = vm::closeTopic)
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = PebbleDim.gutter),
                ) {
                    if (state.topicLoading) {
                        Text("Loading…", style = PebbleType.body, color = pal.muted)
                    } else {
                        MarkdownText(state.topicContent ?: "Nothing here.")
                    }
                }
            }
        }
    }
}

// ── Styles ──────────────────────────────────────────────────────────────────

data class StylesUiState(
    val loading: Boolean = true,
    val styles: List<StyleItem> = emptyList(),
    val error: String? = null,
)

class StylesViewModel(private val repo: AccountRepository) : ViewModel() {
    var state by mutableStateOf(StylesUiState())
        private set

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            state = state.copy(loading = state.styles.isEmpty(), error = null)
            runCatching { repo.styles() }
                .onSuccess { list -> state = state.copy(loading = false, styles = list) }
                .onFailure { e -> state = state.copy(loading = false, error = e.message ?: "Could not load your styles.") }
        }
    }
}

/** The chat styles on the account (Normal, Formal, Concise…). Read-only: styles are edited on claude.ai. */
@Composable
fun StylesScreen(onBack: () -> Unit) {
    val vm = graphViewModel { StylesViewModel(it.account) }
    val state = vm.state
    val pal = pebble

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(title = "Styles", eyebrow = "Settings", onBack = onBack)
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PebbleDim.gutter)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    state.loading -> Text("Loading styles…", style = PebbleType.body, color = pal.muted, modifier = Modifier.padding(vertical = 12.dp))
                    state.error != null -> {
                        ErrorLine(state.error)
                        PebblePill(text = "Try again", onClick = vm::load, icon = PebblifyIcons.Refresh)
                    }
                    state.styles.isEmpty() -> {
                        PebbleEmpty(
                            title = "No styles found",
                            message = "Styles come from your claude.ai account. Create one at claude.ai → Settings → Styles.",
                            icon = PebblifyIcons.Palette,
                        )
                    }
                    else -> {
                        PebbleCard {
                            state.styles.forEachIndexed { index, style ->
                                if (index > 0) PebbleDivider(startInset = PebbleDim.cardPad)
                                PebbleNavRow(
                                    title = style.name,
                                    subtitle = style.summary?.takeIf { it.isNotBlank() } ?: "Chat style",
                                    icon = if (style.isDefault) PebblifyIcons.CheckCircle else PebblifyIcons.Palette,
                                    trailing = if (style.isDefault) {
                                        { PebbleBadge("Default", tone = PebbleTone.Accent) }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                        Text(
                            "Styles are created and edited at claude.ai → Settings → Styles. New chats in Claudify use the Normal style.",
                            style = PebbleType.caption,
                            color = pal.muted,
                            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

// ── Skills ──────────────────────────────────────────────────────────────────

data class SkillsUiState(
    val loading: Boolean = true,
    val skills: List<SkillItem> = emptyList(),
    val error: String? = null,
)

class SkillsViewModel(private val repo: AccountRepository) : ViewModel() {
    var state by mutableStateOf(SkillsUiState())
        private set

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            state = state.copy(loading = state.skills.isEmpty(), error = null)
            runCatching { repo.skills() }
                .onSuccess { list -> state = state.copy(loading = false, skills = list) }
                .onFailure { e -> state = state.copy(loading = false, error = e.message ?: "Could not load your skills.") }
        }
    }
}

/** Personal skills installed on the account. Read-only: skills are added and edited on claude.ai. */
@Composable
fun SkillsScreen(onBack: () -> Unit) {
    val vm = graphViewModel { SkillsViewModel(it.account) }
    val state = vm.state
    val pal = pebble

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(title = "Skills", eyebrow = "Settings", onBack = onBack)
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PebbleDim.gutter)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    state.loading -> Text("Loading skills…", style = PebbleType.body, color = pal.muted, modifier = Modifier.padding(vertical = 12.dp))
                    state.error != null -> {
                        ErrorLine(state.error)
                        PebblePill(text = "Try again", onClick = vm::load, icon = PebblifyIcons.Refresh)
                    }
                    state.skills.isEmpty() -> {
                        PebbleEmpty(
                            title = "No skills yet",
                            message = "A skill teaches Claude a reusable task. Add one at claude.ai → Settings → Capabilities → Skills.",
                            icon = PebblifyIcons.Build,
                        )
                    }
                    else -> {
                        PebbleCard {
                            state.skills.forEachIndexed { index, skill ->
                                if (index > 0) PebbleDivider(startInset = PebbleDim.cardPad)
                                PebbleNavRow(
                                    title = skill.name,
                                    subtitle = skill.description?.takeIf { it.isNotBlank() } ?: (skill.source ?: "Personal skill"),
                                    icon = PebblifyIcons.Build,
                                    trailing = {
                                        PebbleBadge(
                                            text = if (skill.enabled) "On" else "Off",
                                            tone = if (skill.enabled) PebbleTone.Ok else PebbleTone.Quiet,
                                        )
                                    },
                                )
                            }
                        }
                        Text(
                            "Skills are added, edited and enabled at claude.ai → Settings → Capabilities → Skills.",
                            style = PebbleType.caption,
                            color = pal.muted,
                            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
