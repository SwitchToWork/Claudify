package com.switchtowork.claudify.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import com.switchtowork.claudify.R
import com.switchtowork.claudify.data.settings.ThemeMode
import com.switchtowork.claudify.ui.pebble.PebblePalette
import com.switchtowork.claudify.ui.pebble.ProvidePebblePal

/** One accent a listener can choose. A null [color] is Pebble's own sage. */
data class AccentOption(val name: String, val color: Color?)

val AccentOptions: List<AccentOption> = listOf(
    AccentOption("Sage", null),
    AccentOption("Clay", Color(0xFFC96442)),
    AccentOption("Violet", Color(0xFF6B5BD2)),
    AccentOption("Ocean", Color(0xFF2F7FB8)),
    AccentOption("Rose", Color(0xFFB8507A)),
    AccentOption("Amber", Color(0xFFB07A16)),
    AccentOption("Teal", Color(0xFF1F8A7A)),
)

/**
 * The app's face: OneGitSans, the face Pebble is set in. It is a variable font, so one file
 * carries every weight the type scale asks for.
 */
@OptIn(ExperimentalTextApi::class)
val ClaudifyFontFamily: FontFamily =
    FontFamily(
        listOf(400, 500, 600, 700, 800).map { weight ->
            Font(
                resId = R.font.onegit_sans,
                weight = FontWeight(weight),
                variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
            )
        },
    )

private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

/**
 * The whole app theme: Pebble's palette (sage, pitch black, or sage tinted with a chosen accent)
 * mapped into Material's colour roles, with Pebble's shapes and type scale on top.
 */
@Composable
fun ClaudifyTheme(
    themeMode: ThemeMode,
    pitchBlack: Boolean,
    accent: Color?,
    content: @Composable () -> Unit,
) {
    val dark =
        when (themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
    val pal =
        remember(dark, pitchBlack, accent) {
            val night = dark || pitchBlack
            if (accent == null) {
                PebblePalette.sage(dark = night, pitchBlack = pitchBlack)
            } else {
                PebblePalette.tinted(dark = night, pitchBlack = pitchBlack, accent = accent)
            }
        }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !pal.dark
            controller.isAppearanceLightNavigationBars = !pal.dark
        }
    }
    ProvidePebblePal(pal) {
        MaterialTheme(
            colorScheme = pal.toColorScheme(),
            shapes = pebbleShapes(),
            typography = pebbleTypography(ClaudifyFontFamily),
            content = content,
        )
    }
}
