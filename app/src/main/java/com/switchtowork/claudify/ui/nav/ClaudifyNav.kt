package com.switchtowork.claudify.ui.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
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
import com.switchtowork.claudify.ui.pebble.pressScale
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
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
import com.switchtowork.claudify.ui.screens.projects.ProjectScreen
import com.switchtowork.claudify.ui.screens.projects.ProjectsScreen
import com.switchtowork.claudify.ui.screens.settings.SettingsScreen
import com.switchtowork.claudify.ui.screens.signin.SignInScreen
import com.switchtowork.claudify.ui.screens.signin.WebLoginScreen
import com.switchtowork.claudify.ui.screens.update.UpdateScreen
import com.switchtowork.claudify.ui.screens.whatsnew.WhatsNewScreen

private const val ROUTE_SIGN_IN = "signin"
private const val ROUTE_WEB_LOGIN = "web_login"
private const val ROUTE_CHATS = "chats"
private const val ROUTE_CHAT = "chat/{uuid}"
private const val ROUTE_PROJECTS = "projects"
private const val ROUTE_PROJECT = "project/{uuid}"
private const val ROUTE_ARTIFACT = "artifact/{id}"
private const val ROUTE_SETTINGS = "settings"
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

@Composable
fun ClaudifyNav(graph: AppGraph) {
    val nav = rememberNavController()
    val backStackEntry by nav.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route.orEmpty()
    val showBar = route == ROUTE_CHATS || route == ROUTE_PROJECTS || route == ROUTE_SETTINGS

    // The What's New page opens once, the first time a new build lands on the chat list.
    LaunchedEffect(route) {
        if (route == ROUTE_CHATS && graph.settings.needsWhatsNew()) {
            nav.navigate(ROUTE_WHATS_NEW) { launchSingleTop = true }
        }
    }

    Box(Modifier.fillMaxSize()) {
        NavHost(
            navController = nav,
            startDestination = if (graph.settings.isSignedIn) ROUTE_CHATS else ROUTE_SIGN_IN,
            // PebbleTube's transitions: a page slides in from the edge over the page it came from,
            // and a switch between the three tabs is a fade-through (old out in the first 30%).
            enterTransition = {
                if (isTabSwitch()) fadeIn(tween(TAB_FADE_IN_MS)) else slideIntoContainer(SlideDirection.Start, PebbleMotion.PageSlide)
            },
            exitTransition = {
                if (isTabSwitch()) {
                    fadeOut(tween(TAB_FADE_OUT_MS))
                } else {
                    slideOutOfContainer(SlideDirection.Start, PebbleMotion.PageSlide) { it / UNDERNEATH_SHARE }
                }
            },
            popEnterTransition = {
                if (isTabSwitch()) {
                    fadeIn(tween(TAB_FADE_IN_MS))
                } else {
                    slideIntoContainer(SlideDirection.End, PebbleMotion.PageSlide) { it / UNDERNEATH_SHARE }
                }
            },
            popExitTransition = {
                if (isTabSwitch()) fadeOut(tween(TAB_FADE_OUT_MS)) else slideOutOfContainer(SlideDirection.End, PebbleMotion.PageSlide)
            },
        ) {
            composable(ROUTE_SIGN_IN) {
                SignInScreen(
                    onDone = {
                        nav.navigate(ROUTE_CHATS) {
                            popUpTo(nav.graph.id) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onOpenWebLogin = { nav.navigate(ROUTE_WEB_LOGIN) },
                )
            }

            // claude.ai's own login page in a WebView: the session cookie is read from the
            // WebView's jar once the page is back on claude.ai, then confirmed and saved.
            composable(ROUTE_WEB_LOGIN) {
                WebLoginScreen(
                    onBack = { nav.popBackStack() },
                    onSignedIn = {
                        nav.navigate(ROUTE_CHATS) {
                            popUpTo(nav.graph.id) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable(ROUTE_CHATS) {
                ChatsScreen(
                    onOpenChat = { id -> nav.navigate("chat/$id") },
                    onNewChat = { nav.navigate("chat/new") },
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
                                initializer { ChatViewModel(graph.chats, graph.settings, uuid) }
                            },
                    )
                ChatScreen(
                    vm = vm,
                    onBack = { nav.popBackStack() },
                    onOpenArtifact = { id -> nav.navigate("artifact/$id") },
                    onNewChat = {
                        val currentId = entry.destination.id
                        nav.navigate("chat/new") {
                            popUpTo(currentId) { inclusive = true }
                        }
                    },
                )
            }

            composable(ROUTE_PROJECTS) {
                ProjectsScreen(onOpenProject = { id -> nav.navigate("project/$id") })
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

            composable(ROUTE_SETTINGS) {
                SettingsScreen(
                    onSignedOut = {
                        nav.navigate(ROUTE_SIGN_IN) {
                            popUpTo(nav.graph.id) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onOpenAccount = { nav.navigate(ROUTE_ACCOUNT) },
                    onOpenPlan = { nav.navigate(ROUTE_PLAN) },
                    onOpenConnectors = { nav.navigate(ROUTE_CONNECTORS) },
                    onOpenMemory = { nav.navigate(ROUTE_MEMORY) },
                    onOpenStyles = { nav.navigate(ROUTE_STYLES) },
                    onOpenSkills = { nav.navigate(ROUTE_SKILLS) },
                    onOpenAbout = { nav.navigate(ROUTE_ABOUT) },
                    onOpenDeveloper = { nav.navigate(ROUTE_DEVELOPER) },
                    onOpenUpdate = { nav.navigate(ROUTE_UPDATE) },
                    onOpenWhatsNew = { nav.navigate(ROUTE_WHATS_NEW) },
                )
            }

            composable(ROUTE_UPDATE) { UpdateScreen(onBack = { nav.popBackStack() }) }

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
                    onSignedOut = {
                        nav.navigate(ROUTE_SIGN_IN) {
                            popUpTo(nav.graph.id) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable(ROUTE_PLAN) {
                PlanScreen(onBack = { nav.popBackStack() })
            }

            composable(ROUTE_CONNECTORS) {
                ConnectorsScreen(onBack = { nav.popBackStack() })
            }
        }

        if (showBar) {
            ClaudifyBottomBar(
                current = route,
                onSelect = { target ->
                    nav.navigate(target) {
                        // Tabs always stack on Chats, so Back from any tab lands on the chat list
                        // rather than walking through every tab visited before it.
                        popUpTo(ROUTE_CHATS) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

private const val UNDERNEATH_SHARE = 4

/** Tab switches cross-fade quickly with no blank gap; pages keep PebbleTube's slide. */
private const val TAB_FADE_IN_MS = 180
private const val TAB_FADE_OUT_MS = 120

private val tabRoutes = setOf(ROUTE_CHATS, ROUTE_PROJECTS, ROUTE_SETTINGS)

/** A switch between the three top-level tabs fades through; every other move is a page slide. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch(): Boolean =
    initialState.destination.route in tabRoutes && targetState.destination.route in tabRoutes

private data class NavTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val tabs =
    listOf(
        NavTab(ROUTE_CHATS, "Chats", PebblifyIcons.Forum),
        NavTab(ROUTE_PROJECTS, "Projects", PebblifyIcons.Folder),
        NavTab(ROUTE_SETTINGS, "Settings", PebblifyIcons.Settings),
    )

/**
 * Pebble's floating tab bar: one pill over the page, and a single highlight that travels between
 * tabs — the chosen tab is the accent fill with its name showing, the others are bare icons.
 */
@Composable
private fun ClaudifyBottomBar(
    current: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pal = pebble
    // Equal, fixed-width slots: a tab switch only recolours two pills, so the bar never re-measures
    // or re-lays-out mid-switch (PebbleTube's rule: set the width, do not animate it).
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp).navigationBarsPadding(),
        shape = RoundedCornerShape(PebbleDim.pill),
        color = pal.card,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                val selected = current == tab.route
                val bg by animateColorAsState(if (selected) pal.accent else Color.Transparent, tween(200), label = "tabBg")
                val fg by animateColorAsState(if (selected) pal.onAccent else pal.muted, tween(160), label = "tabFg")
                val interaction = remember { MutableInteractionSource() }
                Row(
                    Modifier
                        .weight(1f)
                        .pressScale(interaction, pressedScale = 0.96f)
                        .clip(RoundedCornerShape(PebbleDim.pill))
                        .background(bg)
                        .clickable(interactionSource = interaction, indication = null) { if (!selected) onSelect(tab.route) }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(tab.icon, contentDescription = tab.label, tint = fg, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tab.label, style = PebbleType.pill, color = fg, maxLines = 1)
                }
            }
        }
    }
}
