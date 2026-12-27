package com.switchtowork.claudify.ui.screens.about

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.switchtowork.claudify.BuildConfig
import com.switchtowork.claudify.R
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleDivider
import com.switchtowork.claudify.ui.pebble.PebbleGroup
import com.switchtowork.claudify.ui.pebble.PebbleNavRow
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble

// The developer block, copied from PebbleTube's About and Developer pages.
private const val CREATOR_NAME = "BonkerUnkil (Bonki)"
private const val CREATOR_ROLE = "Age 20 · Prompt Engineering · Android Debugging · UI/UX Designer"
private const val CREATOR_OWNER = "MockUpToAlive"
private const val CREATOR_URL = TELEGRAM_CHANNEL_URL
private const val GITHUB_PROFILE_URL = "https://github.com/SwitchToWork"
private const val REPO_URL = "https://github.com/SwitchToWork/Claudify"
private const val LICENSE_URL = "https://github.com/SwitchToWork/Claudify/blob/main/License"
private const val NOTICES_URL = "https://github.com/SwitchToWork/Claudify/blob/main/NOTICE"
private const val DEV_ABOUT =
    "Builds Android apps in Kotlin and Compose — prompt engineering, debugging and UI/UX design. Say hello on Telegram."
private val DEV_STACK = listOf("Kotlin", "Compose", "Gradle", "XML")

/** About Claudify: version, the support channels, the creator, and the links. */
@Composable
fun AboutScreen(onBack: () -> Unit, onOpenDeveloper: () -> Unit) {
    val pal = pebble
    val uri = LocalUriHandler.current
    val open: (String) -> Unit = { url -> runCatching { uri.openUri(url) } }

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(title = "About Claudify", eyebrow = "Settings", onBack = onBack)

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PebbleDim.gutter)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Header: mark, name, version.
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(pal.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(PebblifyIcons.AutoAwesome, null, tint = pal.onAccent, modifier = Modifier.size(36.dp))
                    }
                    Text("Claudify", style = PebbleType.title, color = pal.ink)
                    Text(
                        "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        style = PebbleType.caption,
                        color = pal.muted,
                    )
                }

                TelegramChannelCard(handle = TELEGRAM_CHANNEL, onJoin = { open(TELEGRAM_CHANNEL_URL) })
                TelegramChannelCard(handle = TELEGRAM_GROUP, onJoin = { open(TELEGRAM_GROUP_URL) })

                // Creator row: portrait, name, role; opens the Developer page.
                PebbleGroup(header = "Creator") {
                    PebbleNavRow(
                        title = CREATOR_NAME,
                        subtitle = CREATOR_ROLE,
                        leading = {
                            Box(
                                Modifier.size(44.dp).clip(CircleShape).background(pal.soft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.dev_avatar),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                                )
                            }
                        },
                        chevron = true,
                        onClick = onOpenDeveloper,
                    )
                }

                PebbleGroup(header = "Contact") {
                    PebbleNavRow(
                        title = "Telegram",
                        subtitle = "@$TELEGRAM_CHANNEL",
                        icon = PebblifyIcons.ChatBubble,
                        onClick = { open(CREATOR_URL) },
                    )
                    PebbleDivider(startInset = PebbleDim.cardPad)
                    PebbleNavRow(
                        title = "Owner",
                        subtitle = CREATOR_OWNER,
                        icon = PebblifyIcons.Person,
                        onClick = { open(GITHUB_PROFILE_URL) },
                    )
                    PebbleDivider(startInset = PebbleDim.cardPad)
                    PebbleNavRow(
                        title = "Website",
                        subtitle = "github.com/SwitchToWork/Claudify",
                        icon = PebblifyIcons.Globe,
                        onClick = { open(REPO_URL) },
                    )
                }

                PebbleGroup(header = "Legal") {
                    PebbleNavRow(
                        title = "License",
                        subtitle = "GNU GPL v3",
                        icon = PebblifyIcons.Article,
                        onClick = { open(LICENSE_URL) },
                    )
                    PebbleDivider(startInset = PebbleDim.cardPad)
                    PebbleNavRow(
                        title = "Open source notices",
                        subtitle = "PebbleTube, Material Symbols and the rest",
                        icon = PebblifyIcons.Info,
                        onClick = { open(NOTICES_URL) },
                    )
                }

                PebbleGroup(header = "Device") {
                    PebbleNavRow(
                        title = "Device",
                        subtitle = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
                        icon = PebblifyIcons.Info,
                    )
                }

                Text(
                    "Claudify is an unofficial Claude client for Android. Not affiliated with or endorsed by Anthropic.",
                    style = PebbleType.caption,
                    color = pal.muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp),
                )
            }
        }
    }
}

/** The Developer page: portrait hero, name and role, the live channel card, bio, stack and links. */
@Composable
fun DeveloperScreen(onBack: () -> Unit) {
    val pal = pebble
    val uri = LocalUriHandler.current
    val open: (String) -> Unit = { url -> runCatching { uri.openUri(url) } }

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(title = "Developer", eyebrow = "About", onBack = onBack)

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PebbleDim.gutter)
                    .padding(bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Spacer(Modifier.height(6.dp))
                Image(
                    painter = painterResource(R.drawable.dev_avatar),
                    contentDescription = "BonkerUnkil (Bonki)",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(180.dp).clip(RoundedCornerShape(52.dp)),
                )
                Spacer(Modifier.height(10.dp))
                Text("Maintained by", style = PebbleType.title, color = pal.ink, textAlign = TextAlign.Center)
                Text(
                    "Claudify is built by one person, and he reads the support channel.",
                    style = PebbleType.body,
                    color = pal.muted,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    CREATOR_NAME,
                    style = PebbleType.sheetTitle,
                    color = pal.ink,
                    textAlign = TextAlign.Center,
                )
                Text(CREATOR_ROLE, style = PebbleType.caption, color = pal.muted, textAlign = TextAlign.Center)
                Text(
                    "Owned by · $CREATOR_OWNER",
                    style = PebbleType.caption,
                    color = pal.muted,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(12.dp))
                TelegramChannelCard(handle = TELEGRAM_CHANNEL, onJoin = { open(TELEGRAM_CHANNEL_URL) })

                Spacer(Modifier.height(10.dp))
                PebbleCard {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(DEV_ABOUT, style = PebbleType.body, color = pal.muted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DEV_STACK.forEach { item ->
                                Text(
                                    text = item,
                                    style = PebbleType.caption,
                                    color = pal.accentDeep,
                                    modifier =
                                        Modifier
                                            .clip(RoundedCornerShape(percent = 50))
                                            .background(pal.soft)
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SocialPill(PebblifyIcons.Star, "Star") { open(REPO_URL) }
                            SocialPill(PebblifyIcons.PersonAdd, "Follow") { open(GITHUB_PROFILE_URL) }
                            SocialPill(PebblifyIcons.ChatBubble, "Join") { open(TELEGRAM_CHANNEL_URL) }
                        }
                        Text("@$TELEGRAM_CHANNEL", style = PebbleType.caption, color = pal.accentDeep)
                    }
                }
            }
        }
    }
}

@Composable
private fun SocialPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    val pal = pebble
    Row(
        modifier =
            Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(pal.chip)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = pal.accentDeep, modifier = Modifier.size(18.dp))
        Text(label, style = PebbleType.label, fontWeight = FontWeight.SemiBold, color = pal.ink, maxLines = 1)
    }
}
