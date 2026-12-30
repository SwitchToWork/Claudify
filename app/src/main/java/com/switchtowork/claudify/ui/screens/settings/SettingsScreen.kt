package com.switchtowork.claudify.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.switchtowork.claudify.BuildConfig
import com.switchtowork.claudify.data.model.ModelCatalog
import com.switchtowork.claudify.data.model.ModelInfo
import com.switchtowork.claudify.data.settings.AuthMode
import com.switchtowork.claudify.data.settings.ThemeMode
import com.switchtowork.claudify.ui.LocalAppGraph
import com.switchtowork.claudify.ui.components.ConfirmDialog
import com.switchtowork.claudify.ui.components.ModelPickerSheet
import com.switchtowork.claudify.ui.components.NavBarSpacer
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleDivider
import com.switchtowork.claudify.ui.pebble.PebbleGroup
import com.switchtowork.claudify.ui.pebble.PebbleNavRow
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePalette
import com.switchtowork.claudify.ui.pebble.PebbleSegmented
import com.switchtowork.claudify.ui.pebble.PebbleToggleRow
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import com.switchtowork.claudify.ui.graphViewModel
import com.switchtowork.claudify.ui.theme.AccentOptions
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    active: Boolean = true,
    onSignedOut: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenPlan: () -> Unit,
    onOpenConnectors: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenStyles: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDeveloper: () -> Unit,
    onOpenUpdate: () -> Unit,
    onOpenWhatsNew: () -> Unit,
) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val settings = graph.settings
    val pal = pebble
    val summaryVm = graphViewModel { SettingsSummaryViewModel(it) }
    val summary = summaryVm.summary

    val epoch = LocalAppGraph.current.settings.accountEpoch
    LaunchedEffect(active, epoch) { if (active) summaryVm.refresh() }

    var showModel by remember { mutableStateOf(false) }
    var showSignOut by remember { mutableStateOf(false) }
    var apiModels by remember { mutableStateOf<List<ModelInfo>>(emptyList()) }

    LaunchedEffect(showModel) {
        if (showModel && settings.authMode == AuthMode.API_KEY && apiModels.isEmpty()) {
            apiModels = runCatching { graph.api.listModels() }.getOrDefault(emptyList())
        }
    }

    val models = if (settings.authMode == AuthMode.API_KEY && apiModels.isNotEmpty()) apiModels else ModelCatalog.webModels

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(title = "Settings", eyebrow = "Claudify")
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = PebbleDim.gutter, end = PebbleDim.gutter, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    val planSubtitle =
                        when {
                            settings.authMode != AuthMode.COOKIE -> "Billed in the Anthropic Console"
                            summary.planLabel != null ->
                                "Claude ${summary.planLabel}" +
                                    (summary.weeklyPercent?.let { " · ${it.roundToInt()}% weekly" } ?: "")
                            else -> "Subscription and usage"
                        }
                    val connectorsSubtitle =
                        when {
                            settings.authMode != AuthMode.COOKIE -> "Needs the claude.ai sign-in"
                            summary.connectorCount != null ->
                                if (summary.connectorCount == 1) "1 connector" else "${summary.connectorCount} connectors"
                            else -> "MCP servers on your account"
                        }
                    val accountSubtitle =
                        when (settings.authMode) {
                            AuthMode.COOKIE -> summary.email ?: settings.orgName.ifBlank { "Claude account" }
                            AuthMode.API_KEY -> "Anthropic API key · stored on this device"
                        }

                    PebbleGroup(header = "Claude account") {
                        PebbleNavRow(
                            title = "Account",
                            subtitle = accountSubtitle,
                            icon = PebblifyIcons.AccountCircle,
                            chevron = true,
                            onClick = onOpenAccount,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "Plan & usage",
                            subtitle = planSubtitle,
                            icon = PebblifyIcons.Gauge,
                            chevron = true,
                            onClick = onOpenPlan,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "Connectors",
                            subtitle = connectorsSubtitle,
                            icon = PebblifyIcons.Link,
                            chevron = true,
                            onClick = onOpenConnectors,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "Sign out",
                            icon = PebblifyIcons.Logout,
                            onClick = { showSignOut = true },
                        )
                    }
                }

                item {
                    PebbleGroup(header = "Capabilities") {
                        PebbleNavRow(
                            title = "Memory",
                            subtitle = "What Claude remembers about you",
                            icon = PebblifyIcons.Memory,
                            chevron = true,
                            onClick = onOpenMemory,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "Styles",
                            subtitle = "How Claude writes — Normal, Formal, Concise…",
                            icon = PebblifyIcons.Palette,
                            chevron = true,
                            onClick = onOpenStyles,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "Skills",
                            subtitle = "Reusable tasks installed on your account",
                            icon = PebblifyIcons.Build,
                            chevron = true,
                            onClick = onOpenSkills,
                        )
                    }
                }

                item {
                    PebbleGroup(header = "Appearance") {
                        Column(Modifier.padding(horizontal = PebbleDim.cardPad, vertical = 12.dp)) {
                            Text("Theme", style = PebbleType.row, color = pal.ink)
                            Spacer(Modifier.height(10.dp))
                            PebbleSegmented(
                                options = listOf("System", "Light", "Dark"),
                                selected = settings.themeMode.ordinal,
                                onSelect = { settings.updateThemeMode(ThemeMode.entries[it]) },
                            )
                        }
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleToggleRow(
                            icon = PebblifyIcons.Bedtime,
                            title = "Pitch black",
                            subtitle = "A true black page on OLED screens",
                            checked = settings.pitchBlack,
                            onCheckedChange = settings::updatePitchBlack,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        Column(Modifier.padding(horizontal = PebbleDim.cardPad, vertical = 12.dp)) {
                            Text("Accent", style = PebbleType.row, color = pal.ink)
                            Spacer(Modifier.height(10.dp))
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AccentOptions.forEachIndexed { index, option ->
                                    val selected = settings.accentIndex == index
                                    val fill = option.color ?: PebblePalette.sage(false).accent
                                    Box(
                                        Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(fill)
                                            .then(
                                                if (selected) Modifier.border(2.dp, pal.ink, CircleShape) else Modifier,
                                            )
                                            .clickable { settings.updateAccentIndex(index) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (selected) {
                                            Text(
                                                "✓",
                                                style = PebbleType.pill,
                                                color = if (option.color == null) pal.onAccent else pal.card,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    PebbleGroup(header = "Chat") {
                        PebbleNavRow(
                            title = "Default model",
                            subtitle = ModelCatalog.labelFor(settings.defaultModel),
                            icon = PebblifyIcons.AutoAwesome,
                            chevron = true,
                            onClick = { showModel = true },
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleToggleRow(
                            icon = PebblifyIcons.Hidden,
                            title = "Incognito by default",
                            subtitle = "New chats are deleted from Claude when you leave them",
                            checked = settings.incognitoByDefault,
                            onCheckedChange = settings::updateIncognitoByDefault,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleToggleRow(
                            icon = PebblifyIcons.Campaign,
                            title = "Live notification",
                            subtitle = "Follows a reply in the status bar, lock screen and Now Bar — the step and the thinking",
                            checked = settings.liveNotificationEnabled,
                            onCheckedChange = { value ->
                                settings.updateLiveNotificationEnabled(value)
                                if (!value) graph.liveNotify.stop()
                            },
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "Test live notification",
                            subtitle = "Posts a sample live notification for a few seconds",
                            icon = PebblifyIcons.Campaign,
                            chevron = true,
                            onClick = { graph.liveNotify.test() },
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "Live notification settings",
                            subtitle = "System page: allow live updates / live alerts for Claudify",
                            icon = PebblifyIcons.Settings,
                            chevron = true,
                            onClick = { openLiveNotificationSettings(context) },
                        )
                        if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) {
                            PebbleDivider(startInset = PebbleDim.cardPad)
                            PebbleNavRow(
                                title = "Samsung: allow live notifications",
                                subtitle = "Developer options → “Live notifications for all apps” — One UI needs it for third-party apps",
                                icon = PebblifyIcons.Settings,
                                chevron = true,
                                onClick = { openDeveloperOptions(context) },
                            )
                        }
                    }
                }

                item {
                    PebbleGroup(
                        header = "About",
                        footer =
                            "Claudify is an unofficial, open-source Claude client for Android, drawn in PebbleTube's design language. " +
                                "It is not affiliated with Anthropic. The claude.ai sign-in uses the same private endpoints the website does, " +
                                "so it can break without notice — if that happens, update the app or paste a fresh cookie.",
                    ) {
                        PebbleNavRow(
                            title = "About Claudify",
                            subtitle = "Version, creator, channels, licence",
                            icon = PebblifyIcons.Info,
                            chevron = true,
                            onClick = onOpenAbout,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "Developer",
                            subtitle = "BonkerUnkil (Bonki) · Telegram channel",
                            icon = PebblifyIcons.Person,
                            chevron = true,
                            onClick = onOpenDeveloper,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "Update",
                            subtitle = "Check GitHub for a newer build",
                            icon = PebblifyIcons.Refresh,
                            chevron = true,
                            onClick = onOpenUpdate,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "What's new",
                            subtitle = "What changed in ${BuildConfig.VERSION_NAME}",
                            icon = PebblifyIcons.AutoAwesome,
                            chevron = true,
                            onClick = onOpenWhatsNew,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "Version",
                            subtitle = "${BuildConfig.VERSION_NAME} · ${BuildConfig.APPLICATION_ID}",
                            icon = PebblifyIcons.Info,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "Design",
                            subtitle = "Pebble design language by Convx Project · from PebbleTube",
                            icon = PebblifyIcons.Palette,
                        )
                        PebbleDivider(startInset = PebbleDim.cardPad)
                        PebbleNavRow(
                            title = "Licence",
                            subtitle = "GPL-3.0 · free software, source on GitHub",
                            icon = PebblifyIcons.MenuBook,
                        )
                    }
                }

                item { NavBarSpacer() }
            }
        }
    }

    if (showModel) {
        ModelPickerSheet(
            models = models,
            selected = settings.defaultModel,
            onSelect = settings::updateDefaultModel,
            onDismiss = { showModel = false },
        )
    }

    if (showSignOut) {
        ConfirmDialog(
            title = "Sign out?",
            message =
                "Claudify will forget the saved cookie or API key. Your chats stay on Claude's side" +
                    if (settings.authMode == AuthMode.API_KEY) " — but chats stored on this device are kept until you clear the app." else ".",
            confirmLabel = "Sign out",
            danger = true,
            onConfirm = {
                settings.signOut()
                // With several connected accounts, signing out of one just switches to the next.
                if (settings.isSignedIn) summaryVm.refresh() else onSignedOut()
            },
            onDismiss = { showSignOut = false },
        )
    }
}

/** The system page where Live Updates / Live Alerts / Live notifications are allowed for this app. */
private fun openLiveNotificationSettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents =
        buildList {
            if (Build.VERSION.SDK_INT >= 36) {
                add(
                    Intent("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS")
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
            add(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
        }
    for (intent in intents) {
        if (runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}

/** One UI gates third-party live notifications behind Developer options → Live notifications for all apps. */
private fun openDeveloperOptions(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
