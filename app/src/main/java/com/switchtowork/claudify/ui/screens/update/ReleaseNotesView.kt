package com.switchtowork.claudify.ui.screens.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.switchtowork.claudify.data.update.ReleaseNote
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleDivider
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.pebble

/** A changelog drawn the Pebble way: a section label, then one card with a row per line. */
@Composable
fun ReleaseNotesList(note: ReleaseNote, modifier: Modifier = Modifier) {
    val pal = pebble
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        note.sections.forEach { section ->
            Text(
                text = section.title,
                style = PebbleType.section,
                color = pal.muted,
                modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 4.dp),
            )
            PebbleCard {
                section.items.forEachIndexed { index, item ->
                    if (index > 0) PebbleDivider(startInset = PebbleDim.cardPad)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = PebbleDim.cardPad, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        item.bold?.let { bold -> Text(bold, style = PebbleType.row, color = pal.ink) }
                        if (item.text.isNotBlank()) Text(item.text, style = PebbleType.body, color = pal.muted)
                    }
                }
            }
        }
    }
}
