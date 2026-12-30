package com.switchtowork.claudify.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.switchtowork.claudify.di.AppGraph
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleMotion
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import com.switchtowork.claudify.ui.pebble.pressScale
import com.switchtowork.claudify.ui.screens.about.AboutScreen
import com.switchtowork.claudify.ui.screens.about.DeveloperScreen
import com.switchtowork.claudify.ui.screens.account.AccountScreen
import com.switchtowork.claudify.ui.screens.account.PlanScreen
import com.switchtowork.claudify.ui.screens.artifact.ArtifactScreen
import com.switchtowork.claudify.ui.screens.capabilities.MemoryScreen
import com.switchtowork.claudify.ui.screens.capabilities.SkillsScreen
import com.switchtowork.claudify.ui.screens.capabilities.StylesScreen
import com.switchtowork.claudify.ui.screens.chat.ChatScreen
import com.switchtowork.claudify.ui.screens.chat.ChatViewModel
import com.switchtowork.claudify.ui.screens.chats.ChatsScreen
import com.switchtowork.claudify.ui.screens.connectors.ConnectorsScreen
import com.switchtowork.claudify.ui.screens.fileviewer.FileViewerScreen
import com.switchtowork.claudify.ui.screens.projects.ProjectScreen
import com.switchtowork.claudify.ui.screens.projects.ProjectsScreen
import com.switchtowork.claudify.ui.screens.settings.SettingsScreen
import com.switchtowork.claudify.ui.screens.signin.SignInScreen
import com.switchtowork.claudify.ui.screens.signin.WebLoginScreen
import com.switchtowork.claudify.ui.screens.update.UpdateScreen
import com.switchtowork.claudify.ui.screens.whatsnew.WhatsNewScreen

// "add=true" is the Add-account flow from the Account page: after signing in the app pops back to
// the accounts list instead of going home.
private const val ROUTE_SIGN_IN = "signin?add={add}"
private const val ROUTE_WEB_LOGIN = "web_login?add={add}"

private fun signInRoute(add: Boolean = false) = "signin?add=$add"

private fun webLoginRoute(add: Boolean = false) = "web_login?add=$add"

/** The single destination that holds the three tabs. Tabs are not routes: the shell swaps them. */
private const val ROUTE_HOME = "home"

private const val ROUTE_CHAT = "chat/{uuid}"
private const val ROUTE_PROJECT = "project/{uuid}"
private const val ROUTE_ARTIFACT = "artifact/{id}"
private const val ROUTE_ACCOUNT = "account"
private const val ROUTE_PLAN = "plan"
private const val ROUTE_CONNECTORS = "connectors"
private const val ROUTE_MEMORY = "memory"
private const val ROUTE_STYLES = "styles"
private const val ROUTE_SKILLS = "skills"
private const val ROUTE_ABOUT = "about"
private const val ROUTE_DEVELOPER = "developer"
private const val ROUTE_UPDATE = "update"
private const val ROUTE_WHATS_NEW = "whats_new"
private const val ROUTE_FILE = "file_viewer"

/** Tab ids, in the order of the bottom bar. */
private const val TAB_CHATS = "tab_chats"
private const val TAB_PROJECTS = "tab_projects"
private const val TAB_SETTINGS = "tab_settings"

private val tabRoutes = listOf(TAB_CHATS, TAB_PROJECTS, TAB_SETTINGS)

@Composable
fun ClaudifyNav(graph: AppGraph) {
    val nav = rememberNavController()
    val backStackEntry by nav.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route.orEmpty()

    // The What's New page opens once, the first time a new build lands on the home shell.
    LaunchedEffect(route) {
        if (route == ROUTE_HOME && graph.settings.needsWhatsNew()) {
            nav.navigate(ROUTE_WHATS_NEW) { launchSingleTop = true }
        }
    }

    NavHost(
        navController = nav,
        startDestination = if (graph.settings.isSignedIn) ROUTE_HOME else signInRoute(false),
        // PebbleTube's page slide: the new page comes in from the edge and the old one drifts a
        // quarter of the way out underneath. Tab switches never go through the NavHost at all.
        enterTransition = { slideIntoContainer(SlideDirection.Start, PebbleMotion.PageSlide) },
        exitTransition = { slideOutOfContainer(SlideDirection.Start, PebbleMotion.PageSlide) { it / UNDERNEATH_SHARE } },
        popEnterTransition = { slideIntoContainer(SlideDirection.End, PebbleMotion.PageSlide) { it / UNDERNEATH_SHARE } },
        popExitTransition = { slideOutOfContainer(SlideDirection.End, PebbleMotion.PageSlide) },
    ) {
        composable(
            route = ROUTE_SIGN_IN,
            arguments = listOf(navArgument("add") { type = NavType.BoolType; defaultValue = false }),
        ) { entry ->
            val add = entry.arguments?.getBoolean("add") ?: false
            SignInScreen(
                onDone = { if (add) nav.popBackStack() else nav.toHome() },
                onOpenWebLogin = { nav.navigate(webLoginRoute(add)) },
            )
        }

        // claude.ai's own login page in a WebView: the session cookie is read from the
        // WebView's jar once the page is back on claude.ai, then confirmed and saved.
        composable(
            route = ROUTE_WEB_LOGIN,
            arguments = listOf(navArgument("add") { type = NavType.BoolType; defaultValue = false }),
        ) { entry ->
            val add = entry.arguments?.getBoolean("add") ?: false
            WebLoginScreen(
                onBack = { nav.popBackStack() },
                // Always start the WebView signed out: its jar may still hold a previous session
                // (from an earlier sign-in or a signed-out account), and claude.ai would just open
                // that account's home page instead of the login form.
                freshSession = true,
                onSignedIn = {
                    if (add) {
                        // Back past the sign-in page to the Account page it was opened from.
                        nav.popBackStack(ROUTE_SIGN_IN, inclusive = true)
                    } else {
                        nav.toHome()
                    }
                },
            )
        }

        composable(ROUTE_HOME) {
            ClaudifyHome(
                onOpenChat = { id -> nav.navigate("chat/$id") },
                onNewChat = { nav.navigate("chat/new") },
                onOpenProject = { id -> nav.navigate("project/$id") },
                onNavigate = { target -> nav.navigate(target) },
                onSignedOut = { nav.toSignIn() },
            )
        }

        composable(
            route = ROUTE_CHAT,
            arguments = listOf(navArgument("uuid") { type = NavType.StringType }),
        ) { entry ->
            val uuid = entry.arguments?.getString("uuid")
            val vm: ChatViewModel =
                viewModel(
                    factory =
                        viewModelFactory {
                            initializer { ChatViewModel(graph.chats, graph.settings, uuid, graph.liveNotify) }
                        },
                )
            ChatScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onOpenArtifact = { id -> nav.navigate("artifact/$id") },
                onOpenFile = { nav.navigate(ROUTE_FILE) },
                onNewChat = {
                    val currentId = entry.destination.id
                    nav.navigate("chat/new") {
                        popUpTo(currentId) { inclusive = true }
                    }
                },
            )
        }

        composable(
            route = ROUTE_PROJECT,
            arguments = listOf(navArgument("uuid") { type = NavType.StringType }),
        ) { entry ->
            ProjectScreen(
                uuid = entry.arguments?.getString("uuid").orEmpty(),
                onBack = { nav.popBackStack() },
                onOpenChat = { id -> nav.navigate("chat/$id") },
            )
        }

        composable(
            route = ROUTE_ARTIFACT,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) { entry ->
            ArtifactScreen(
                id = entry.arguments?.getString("id").orEmpty(),
                onBack = { nav.popBackStack() },
            )
        }

        composable(ROUTE_UPDATE) { UpdateScreen(onBack = { nav.popBackStack() }) }

        // The in-app file viewer: the file to show sits in FileViewerStore, set by the card tapped.
        composable(ROUTE_FILE) { FileViewerScreen(onBack = { nav.popBackStack() }) }

        composable(ROUTE_WHATS_NEW) { WhatsNewScreen(onDone = { nav.popBackStack() }) }

        composable(ROUTE_ABOUT) {
            AboutScreen(
                onBack = { nav.popBackStack() },
                onOpenDeveloper = { nav.navigate(ROUTE_DEVELOPER) },
            )
        }

        composable(ROUTE_DEVELOPER) { DeveloperScreen(onBack = { nav.popBackStack() }) }

        composable(ROUTE_MEMORY) { MemoryScreen(onBack = { nav.popBackStack() }) }

        composable(ROUTE_STYLES) { StylesScreen(onBack = { nav.popBackStack() }) }

        composable(ROUTE_SKILLS) { SkillsScreen(onBack = { nav.popBackStack() }) }

        composable(ROUTE_ACCOUNT) {
            AccountScreen(
                onBack = { nav.popBackStack() },
                onOpenPlan = { nav.navigate(ROUTE_PLAN) },
                onSignedOut = { nav.toSignIn() },
                onAddAccount = { nav.navigate(signInRoute(true)) },
            )
        }

        composable(ROUTE_PLAN) { PlanScreen(onBack = { nav.popBackStack() }) }

        composable(ROUTE_CONNECTORS) { ConnectorsScreen(onBack = { nav.popBackStack() }) }
    }
}

private fun androidx.navigation.NavHostController.toHome() {
    navigate(ROUTE_HOME) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

private fun androidx.navigation.NavHostController.toSignIn() {
    navigate(signInRoute(false)) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

/**
 * The three tabs, held alive in one place.
 *
 * They used to be three NavHost routes: every tap popped one screen and composed the next from
 * scratch (lists laid out again, ViewModels asked for data again), which is what made switching
 * stutter. Here each tab is composed the first time it is opened and then stays composed; a
 * switch only fades the entering tab in over the one it replaces — no composition, no layout, no
 * reload, and the old tab is still there underneath until the new one is fully drawn.
 */
@Composable
private fun ClaudifyHome(
    onOpenChat: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenProject: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onSignedOut: () -> Unit,
) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val visited = remember { mutableStateListOf(selected) }

    // Back from another tab lands on Chats (index 0); back on Chats leaves the app as before.
    BackHandler(enabled = selected != 0) { selected = 0 }

    Box(Modifier.fillMaxSize()) {
        visited.forEach { index ->
            key(index) {
                TabLayer(active = index == selected) {
                    when (index) {
                        0 -> {
                            ChatsScreen(
                                onOpenChat = onOpenChat,
                                onNewChat = onNewChat,
                                active = index == selected,
                            )
                        }
                        1 -> {
                            ProjectsScreen(
                                onOpenProject = onOpenProject,
                                active = index == selected,
                            )
                        }
                        else -> {
                            SettingsScreen(
                                active = index == selected,
                                onSignedOut = onSignedOut,
                                onOpenAccount = { onNavigate(ROUTE_ACCOUNT) },
                                onOpenPlan = { onNavigate(ROUTE_PLAN) },
                                onOpenConnectors = { onNavigate(ROUTE_CONNECTORS) },
                                onOpenMemory = { onNavigate(ROUTE_MEMORY) },
                                onOpenStyles = { onNavigate(ROUTE_STYLES) },
                                onOpenSkills = { onNavigate(ROUTE_SKILLS) },
                                onOpenAbout = { onNavigate(ROUTE_ABOUT) },
                                onOpenDeveloper = { onNavigate(ROUTE_DEVELOPER) },
                                onOpenUpdate = { onNavigate(ROUTE_UPDATE) },
                                onOpenWhatsNew = { onNavigate(ROUTE_WHATS_NEW) },
                            )
                        }
                    }
                }
            }
        }

        ClaudifyBottomBar(
            current = tabRoutes[selected],
            onSelect = { target ->
                val index = tabRoutes.indexOf(target)
                if (index >= 0 && index != selected) {
                    selected = index
                    if (index !in visited) visited.add(index)
                }
            },
            // Above the tab layers: the active tab sits at zIndex 1, so without this the bar
            // would be drawn underneath it and disappear.
            modifier = Modifier.align(Alignment.BottomCenter).zIndex(2f),
        )
    }
}

/**
 * One tab's layer. The tab coming in fades from 0 to 1 on top of the tab it replaces, which stays
 * fully drawn underneath (so no frame is ever see-through); a hidden tab is opaque, out of the
 * z-order and blind to touches, so it costs nothing to keep.
 */
@Composable
private fun TabLayer(active: Boolean, content: @Composable () -> Unit) {
    val alpha = remember { Animatable(if (active) 0f else 1f) }
    LaunchedEffect(active) {
        if (active) {
            alpha.snapTo(0f)
            alpha.animateTo(1f, tween(TAB_FADE_MS))
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(if (active) 1f else 0f)
            .graphicsLayer { this.alpha = alpha.value }
            .background(pebble.bg)
            .then(if (active) Modifier else Modifier.blockPointerInput()),
    ) {
        content()
    }
}

/** A hidden tab must not receive touches meant for the visible one. */
private fun Modifier.blockPointerInput(): Modifier =
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            }
        }
    }

private const val UNDERNEATH_SHARE = 4

/** How long the entering tab takes to fade in over the one it replaces. */
private const val TAB_FADE_MS = 180

private data class NavTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val tabs =
    listOf(
        NavTab(TAB_CHATS, "Chats", PebblifyIcons.Forum),
        NavTab(TAB_PROJECTS, "Projects", PebblifyIcons.Folder),
        NavTab(TAB_SETTINGS, "Settings", PebblifyIcons.Settings),
    )

/**
 * Pebble's floating tab bar, animated the way PebbleGram animates its bottom tabs (MainTabsV2Helper):
 *
 * - the chosen tab is a pill holding icon + label, the rest are icon-only and [INACTIVE_TAB_WIDTH] wide;
 * - the pill's width animates to fit its label and back, so the bar's own width follows the tab rects;
 * - the label and the wash fade in on the same factor while the pill scales in from 90% width;
 * - the wash is the accent at 16% (PebbleNavigation.INDICATOR_ALPHA), so the ink stays readable.
 */
@Composable
private fun ClaudifyBottomBar(
    current: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pal = pebble
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    Surface(
        modifier = modifier.padding(horizontal = 24.dp, vertical = 14.dp).navigationBarsPadding(),
        shape = RoundedCornerShape(PebbleDim.pill),
        color = pal.card,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            Modifier.padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                val selected = current == tab.route
                // One factor drives the label, the wash and the appear-scale; the width has its own
                // dp animation with the same curve so the pill and its content move together.
                val factor by animateFloatAsState(
                    targetValue = if (selected) 1f else 0f,
                    animationSpec = tween(TAB_ANIM_MS, easing = FastOutSlowInEasing),
                    label = "tabFactor",
                )
                val labelStyle = PebbleType.pill
                val labelWidth =
                    remember(tab.label, labelStyle) {
                        with(density) { textMeasurer.measure(tab.label, labelStyle).size.width.toDp() }
                    }
                val activeWidth = TAB_SIDE_PADDING * 2 + TAB_ICON_SIZE + TAB_LABEL_GAP + labelWidth
                val width by animateDpAsState(
                    targetValue = if (selected) activeWidth else INACTIVE_TAB_WIDTH,
                    animationSpec = tween(TAB_ANIM_MS, easing = FastOutSlowInEasing),
                    label = "tabWidth",
                )
                val interaction = remember { MutableInteractionSource() }
                Row(
                    Modifier
                        .width(width)
                        .height(TAB_HEIGHT)
                        .pressScale(interaction, pressedScale = 0.96f)
                        .graphicsLayer { scaleX = lerp(TAB_PILL_APPEAR_SCALE, 1f, factor) }
                        .clip(RoundedCornerShape(PebbleDim.pill))
                        .background(pal.accent.copy(alpha = TAB_WASH_ALPHA * factor))
                        .clickable(interactionSource = interaction, indication = null) { if (!selected) onSelect(tab.route) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        tab.icon,
                        contentDescription = tab.label,
                        tint = if (selected) pal.accentDeep else pal.muted,
                        modifier = Modifier.size(TAB_ICON_SIZE),
                    )
                    if (factor > 0.01f) {
                        Spacer(Modifier.width(TAB_LABEL_GAP * factor))
                        Text(
                            text = tab.label,
                            style = PebbleType.pill,
                            color = pal.accentDeep,
                            maxLines = 1,
                            modifier = Modifier.graphicsLayer { alpha = factor },
                        )
                    }
                }
            }
        }
    }
}

// PebbleGram's bottom-tab numbers (MainTabsV2Helper / PebbleNavigation).
private val INACTIVE_TAB_WIDTH = 52.dp
private val TAB_HEIGHT = 44.dp
private val TAB_ICON_SIZE = 24.dp
private val TAB_LABEL_GAP = 6.dp
private val TAB_SIDE_PADDING = 16.dp
private const val TAB_WASH_ALPHA = 0.16f
private const val TAB_PILL_APPEAR_SCALE = 0.9f
private const val TAB_ANIM_MS = 220
