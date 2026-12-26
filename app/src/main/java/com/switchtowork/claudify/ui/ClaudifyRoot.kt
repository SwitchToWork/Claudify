package com.switchtowork.claudify.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.switchtowork.claudify.ClaudifyApp
import com.switchtowork.claudify.ui.nav.ClaudifyNav
import com.switchtowork.claudify.ui.pebble.pebble
import com.switchtowork.claudify.ui.theme.AccentOptions
import com.switchtowork.claudify.ui.theme.ClaudifyTheme

/** The app's only composable entry point: theme, graph, then the navigation host. */
@Composable
fun ClaudifyRoot() {
    val context = LocalContext.current
    val graph = remember { (context.applicationContext as ClaudifyApp).graph }
    val settings = graph.settings
    val accent = AccentOptions.getOrElse(settings.accentIndex) { AccentOptions.first() }.color

    ClaudifyTheme(
        themeMode = settings.themeMode,
        pitchBlack = settings.pitchBlack,
        accent = accent,
    ) {
        CompositionLocalProvider(LocalAppGraph provides graph) {
            Surface(modifier = Modifier.fillMaxSize(), color = pebble.bg) {
                ClaudifyNav(graph)
            }
        }
    }
}
