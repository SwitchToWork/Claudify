package com.switchtowork.claudify.ui.screens.whatsnew

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import com.switchtowork.claudify.BuildConfig
import com.switchtowork.claudify.data.settings.SettingsStore
import com.switchtowork.claudify.data.update.ReleaseNote
import com.switchtowork.claudify.data.update.UpdateRepository
import com.switchtowork.claudify.data.update.parseReleaseNotes
import com.switchtowork.claudify.ui.graphViewModel
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePrimaryButton
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import com.switchtowork.claudify.ui.screens.update.ReleaseNotesList

class WhatsNewViewModel(repo: UpdateRepository, settings: SettingsStore) : ViewModel() {
    val version: String = BuildConfig.VERSION_NAME

    var note by mutableStateOf<ReleaseNote?>(null)
        private set

    init {
        note = repo.changelog(BuildConfig.VERSION_NAME)?.let(::parseReleaseNotes)
        // Opening the page counts as having seen it — backing out must not bring it back on every launch.
        settings.markWhatsNewSeen()
    }
}

/** What changed in this build, with the app mark on top and one card per line, PebbleTube style. */
@Composable
fun WhatsNewScreen(onDone: () -> Unit) {
    val vm = graphViewModel { WhatsNewViewModel(it.updates, it.settings) }
    val pal = pebble
    val note = vm.note

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PebbleDim.gutter),
            ) {
                Spacer(Modifier.height(26.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(pal.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(PebblifyIcons.AutoAwesome, null, tint = pal.onAccent, modifier = Modifier.size(36.dp))
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = "What's new in ${vm.version}",
                        style = PebbleType.title,
                        color = pal.ink,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Everything that arrived in this build of Claudify.",
                        style = PebbleType.body,
                        color = pal.muted,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (note != null && note.sections.isNotEmpty()) {
                    ReleaseNotesList(note)
                } else {
                    Text(
                        text = "No release notes for this build.",
                        style = PebbleType.body,
                        color = pal.muted,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
                Spacer(Modifier.height(20.dp))
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = PebbleDim.gutter, vertical = 10.dp),
            ) {
                PebblePrimaryButton(text = "Done", onClick = onDone)
            }
        }
    }
}
