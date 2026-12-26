package com.switchtowork.claudify.ui.screens.signin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.switchtowork.claudify.data.settings.AuthMode
import com.switchtowork.claudify.ui.LocalAppGraph
import com.switchtowork.claudify.ui.components.ErrorLine
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePrimaryButton
import com.switchtowork.claudify.ui.pebble.PebbleSegmented
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.launch

@Composable
fun SignInScreen(onDone: () -> Unit) {
    val graph = LocalAppGraph.current
    val pal = pebble
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(AuthMode.COOKIE) }
    var cookie by rememberSaveable { mutableStateOf("") }
    var apiKey by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    PebblePage {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PebbleDim.gutter),
        ) {
            Spacer(Modifier.height(44.dp))
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(pal.soft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(PebblifyIcons.AutoAwesome, null, tint = pal.accent, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text("Claudify", style = PebbleType.title, color = pal.ink)
            Spacer(Modifier.height(4.dp))
            Text(
                "A Claude client for Android, in Pebble's design language. Sign in the way PebbleTube signs in to YouTube: paste the session your browser already has.",
                style = PebbleType.body,
                color = pal.muted,
            )

            Spacer(Modifier.height(22.dp))
            PebbleSegmented(
                options = listOf("claude.ai cookie", "Anthropic API key"),
                selected = mode.ordinal,
                onSelect = {
                    mode = AuthMode.entries[it]
                    error = null
                },
            )

            Spacer(Modifier.height(18.dp))
            if (mode == AuthMode.COOKIE) {
                Text("How to get your cookie", style = PebbleType.section, color = pal.ink)
                Spacer(Modifier.height(6.dp))
                Text(
                    "1. Open claude.ai in a browser and sign in.\n" +
                        "2. Open developer tools → Application → Cookies → https://claude.ai.\n" +
                        "3. Copy the value of sessionKey, or right-click any request → Copy → Copy as cURL and paste the whole Cookie header here.",
                    style = PebbleType.body,
                    color = pal.muted,
                )
                Spacer(Modifier.height(12.dp))
                SignInField(
                    value = cookie,
                    onValueChange = { cookie = it },
                    placeholder = "sessionKey=sk-ant-sid01-…",
                    singleLine = false,
                    minLines = 4,
                )
            } else {
                Text("Use your own Anthropic API key", style = PebbleType.section, color = pal.ink)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Create a key at console.anthropic.com → API keys. Chats are then stored on this device, and Projects stay unavailable until you sign in with a claude.ai cookie.",
                    style = PebbleType.body,
                    color = pal.muted,
                )
                Spacer(Modifier.height(12.dp))
                SignInField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    placeholder = "sk-ant-api03-…",
                    singleLine = true,
                    minLines = 1,
                )
            }

            if (error != null) {
                Spacer(Modifier.height(12.dp))
                ErrorLine(error ?: "")
            }

            Spacer(Modifier.height(20.dp))
            PebblePrimaryButton(
                text =
                    when {
                        busy -> "Checking…"
                        mode == AuthMode.COOKIE -> "Connect to Claude"
                        else -> "Connect with API key"
                    },
                enabled = !busy && (if (mode == AuthMode.COOKIE) cookie.isNotBlank() else apiKey.isNotBlank()),
                onClick = {
                    scope.launch {
                        busy = true
                        error = null
                        runCatching {
                            if (mode == AuthMode.COOKIE) {
                                graph.signInWithCookie(cookie)
                            } else {
                                graph.signInWithApiKey(apiKey)
                            }
                        }.onSuccess {
                            busy = false
                            onDone()
                        }.onFailure { e ->
                            busy = false
                            error = e.message ?: "Could not sign in."
                        }
                    }
                },
            )

            Spacer(Modifier.height(18.dp))
            Text(
                "Claudify is unofficial and not affiliated with Anthropic. The cookie sign-in uses the same private endpoints claude.ai's website uses, so it can break without notice and may be against Claude's terms of service. Use it on your own account, at your own risk.",
                style = PebbleType.caption,
                color = pal.muted,
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SignInField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean,
    minLines: Int,
) {
    val pal = pebble
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PebbleDim.tile))
            .background(pal.card)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (value.isEmpty()) {
            Text(placeholder, style = PebbleType.body.copy(fontSize = 14.sp), color = pal.muted)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            textStyle = PebbleType.body.copy(fontSize = 14.sp, color = pal.ink),
            cursorBrush = SolidColor(pal.accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
