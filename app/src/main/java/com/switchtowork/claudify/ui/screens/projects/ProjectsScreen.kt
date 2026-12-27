package com.switchtowork.claudify.ui.screens.projects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.switchtowork.claudify.data.model.Project
import com.switchtowork.claudify.data.repo.ProjectsRepository
import com.switchtowork.claudify.ui.LocalAppGraph
import com.switchtowork.claudify.ui.components.ConfirmDialog
import com.switchtowork.claudify.ui.components.ErrorLine
import com.switchtowork.claudify.ui.components.NavBarSpacer
import com.switchtowork.claudify.ui.components.PebbleActionSheet
import com.switchtowork.claudify.ui.components.SheetAction
import com.switchtowork.claudify.ui.components.TextInputDialog
import com.switchtowork.claudify.ui.graphViewModel
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleDivider
import com.switchtowork.claudify.ui.pebble.PebbleEmpty
import com.switchtowork.claudify.ui.pebble.PebbleNavRow
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePill
import com.switchtowork.claudify.ui.pebble.PebbleRoundButton
import com.switchtowork.claudify.ui.pebble.PebbleSkeleton
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.launch

data class ProjectsUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val projects: List<Project> = emptyList(),
    val error: String? = null,
)

class ProjectsViewModel(private val repo: ProjectsRepository) : ViewModel() {
    var state by mutableStateOf(ProjectsUiState())
        private set

    private var accountEpoch = -1

    /** Called when the tab comes to the front; a new account starts from a clean slate. */
    fun onTabActive(epoch: Int) {
        if (epoch != accountEpoch) {
            accountEpoch = epoch
            state = ProjectsUiState()
        }
        refresh()
    }

    /** [user] is true only for the pull gesture: a silent refresh on returning to the tab shows no spinner. */
    fun refresh(user: Boolean = false) {
        viewModelScope.launch {
            state = state.copy(loading = state.projects.isEmpty(), refreshing = user, error = null)
            runCatching { repo.list() }
                .onSuccess { list -> state = state.copy(loading = false, refreshing = false, projects = list) }
                .onFailure { e ->
                    state = state.copy(loading = false, refreshing = false, error = e.message ?: "Could not load your projects.")
                }
        }
    }

    fun create(name: String, description: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            runCatching { repo.create(clean, description.trim()) }
                .onSuccess { project -> state = state.copy(projects = listOf(project) + state.projects) }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not create that project.") }
        }
    }

    fun delete(uuid: String) {
        val previous = state.projects
        state = state.copy(projects = previous.filterNot { it.uuid == uuid })
        viewModelScope.launch {
            runCatching { repo.delete(uuid) }
                .onFailure { e -> state = state.copy(projects = previous, error = e.message ?: "Could not delete that project.") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(
    onOpenProject: (String) -> Unit,
    active: Boolean = true,
) {
    val vm = graphViewModel { ProjectsViewModel(it.projects) }
    val state = vm.state

    val epoch = LocalAppGraph.current.settings.accountEpoch
    LaunchedEffect(active, epoch) { if (active) vm.onTabActive(epoch) }

    var showCreate by remember { mutableStateOf(false) }
    var createStep by remember { mutableStateOf(0) }
    var draftName by remember { mutableStateOf("") }
    var actionProject by remember { mutableStateOf<Project?>(null) }
    var deleteProject by remember { mutableStateOf<Project?>(null) }

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(
                title = "Projects",
                eyebrow = "Claudify",
                actions = {
                    PebbleRoundButton(
                        icon = PebblifyIcons.Add,
                        description = "New project",
                        onClick = { showCreate = true },
                        filled = true,
                    )
                },
            )

            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = { vm.refresh(user = true) },
                modifier = Modifier.fillMaxSize(),
            ) {
            when {
                state.loading && state.projects.isEmpty() -> {
                    Column(Modifier.padding(horizontal = PebbleDim.gutter, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(2) {
                            PebbleCard {
                                Column(Modifier.padding(PebbleDim.cardPad), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    PebbleSkeleton(Modifier.fillMaxWidth(0.6f), height = 18.dp)
                                    PebbleSkeleton(Modifier.fillMaxWidth(0.8f), height = 14.dp)
                                }
                            }
                        }
                    }
                }
                state.error != null && state.projects.isEmpty() -> {
                    Column(Modifier.padding(horizontal = PebbleDim.gutter, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ErrorLine(state.error)
                        PebblePill(text = "Try again", onClick = vm::refresh, icon = PebblifyIcons.Refresh)
                    }
                }
                state.projects.isEmpty() -> {
                    PebbleEmpty(
                        title = "No projects yet",
                        message = "A project keeps one set of instructions, its knowledge and its chats together.",
                        icon = PebblifyIcons.Folder,
                        actionLabel = "Create a project",
                        onAction = { showCreate = true },
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = PebbleDim.gutter, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(state.projects, key = { it.uuid }) { project ->
                            PebbleCard(modifier = Modifier.animateItem()) {
                                PebbleNavRow(
                                    title = project.name.ifBlank { "Untitled project" },
                                    subtitle = project.description?.takeIf { it.isNotBlank() } ?: "No description",
                                    icon = PebblifyIcons.Folder,
                                    chevron = true,
                                    onClick = { onOpenProject(project.uuid) },
                                    onLongClick = { actionProject = project },
                                )
                            }
                        }
                        if (state.error != null) {
                            item { ErrorLine(state.error) }
                        }
                        item { NavBarSpacer() }
                    }
                }
            }
            }
        }
    }

    if (showCreate) {
        if (createStep == 0) {
            TextInputDialog(
                title = "New project",
                initial = draftName,
                placeholder = "Project name",
                confirmLabel = "Next",
                onConfirm = {
                    draftName = it
                    createStep = 1
                },
                onDismiss = {
                    showCreate = false
                    createStep = 0
                    draftName = ""
                },
            )
        } else {
            TextInputDialog(
                title = "Describe it",
                initial = "",
                placeholder = "What is this project for? (optional)",
                confirmLabel = "Create",
                onConfirm = { description ->
                    vm.create(draftName, description)
                    showCreate = false
                    createStep = 0
                    draftName = ""
                },
                onDismiss = {
                    showCreate = false
                    createStep = 0
                    draftName = ""
                },
            )
        }
    }

    actionProject?.let { project ->
        PebbleActionSheet(
            title = project.name,
            subtitle = project.description,
            actions =
                listOf(
                    SheetAction("Open project", PebblifyIcons.Folder) { onOpenProject(project.uuid) },
                    SheetAction("Delete project", PebblifyIcons.Trash, danger = true) { deleteProject = project },
                ),
            onDismiss = { actionProject = null },
        )
    }

    deleteProject?.let { project ->
        ConfirmDialog(
            title = "Delete this project?",
            message = "“${project.name}” and its knowledge will be removed. Its chats stay in your chat list.",
            confirmLabel = "Delete",
            danger = true,
            onConfirm = { vm.delete(project.uuid) },
            onDismiss = { deleteProject = null },
        )
    }
}

/** Shared small heading for a project's sections. */
@Composable
fun ProjectSection(title: String, trailing: @Composable (() -> Unit)? = null) {
    Row(Modifier.padding(top = 6.dp)) {
        Text(title, style = PebbleType.section, color = pebble.muted, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun ProjectSectionSpacer() = Spacer(Modifier.height(4.dp))
