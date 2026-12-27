package com.switchtowork.claudify.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.switchtowork.claudify.data.model.ModelInfo
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleDivider
import com.switchtowork.claudify.ui.pebble.PebbleNavRow
import com.switchtowork.claudify.ui.pebble.PebbleSheetHeader
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Reads an ISO timestamp however claude.ai wrote it: with a Z, an offset, or no zone at all. */
fun parseInstant(iso: String?): Instant? {
    if (iso.isNullOrBlank()) return null
    return runCatching { Instant.parse(iso) }.getOrNull()
        ?: runCatching { java.time.OffsetDateTime.parse(iso).toInstant() }.getOrNull()
        ?: runCatching { java.time.LocalDateTime.parse(iso).atZone(ZoneId.systemDefault()).toInstant() }.getOrNull()
}

/** "Resets in 2h 10m" — the line under a usage bar. */
fun resetIn(iso: String?): String {
    val instant = parseInstant(iso) ?: return ""
    val diff = Duration.between(Instant.now(), instant)
    if (diff.isNegative) return "Resetting now"
    val hours = diff.toHours()
    val minutes = diff.toMinutes() % 60
    return when {
        diff.toDays() >= 1 -> "Resets in ${diff.toDays()}d ${hours % 24}h"
        hours >= 1 -> "Resets in ${hours}h ${minutes}m"
        else -> "Resets in ${minutes}m"
    }
}

/** "3 Jan 2027" for a renewal or expiry date. */
fun formatDay(iso: String?): String {
    val instant = parseInstant(iso) ?: return iso.orEmpty()
    return DateTimeFormatter.ofPattern("d MMM yyyy").withZone(ZoneId.systemDefault()).format(instant)
}

/** "Today", "Yesterday", "Previous 7 days"… the heading a chat list groups under. */
fun dayBucket(iso: String?): String {
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return "Older"
    val zone = ZoneId.systemDefault()
    val date = instant.atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.isAfter(today.minusDays(7)) -> "Previous 7 days"
        date.isAfter(today.minusDays(30)) -> "Previous 30 days"
        else -> "Older"
    }
}

/** "5m ago", "3h ago", "12 Nov" — the quiet line under a chat's name. */
fun relativeTime(iso: String?): String {
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    val diff = Duration.between(instant, Instant.now())
    return when {
        diff.isNegative -> "just now"
        diff.toMinutes() < 1 -> "just now"
        diff.toMinutes() < 60 -> "${diff.toMinutes()}m ago"
        diff.toHours() < 24 -> "${diff.toHours()}h ago"
        diff.toDays() < 7 -> "${diff.toDays()}d ago"
        else -> DateTimeFormatter.ofPattern("d MMM").withZone(ZoneId.systemDefault()).format(instant)
    }
}

/** One row in a bottom action sheet. */
data class SheetAction(
    val label: String,
    val icon: ImageVector,
    val danger: Boolean = false,
    val onClick: () -> Unit,
)

/** A Pebble bottom sheet: rounded top, the handle and title, and a card of rows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PebbleActionSheet(
    title: String,
    subtitle: String? = null,
    actions: List<SheetAction>,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = pebble.bg,
        shape = RoundedCornerShape(topStart = PebbleDim.card, topEnd = PebbleDim.card),
        dragHandle = null,
    ) {
        Column(Modifier.padding(bottom = 20.dp).navigationBarsPadding()) {
            PebbleSheetHeader(title = title, subtitle = subtitle, onClose = onDismiss)
            Box(Modifier.padding(horizontal = PebbleDim.gutter)) {
                PebbleCard {
                    actions.forEachIndexed { index, action ->
                        if (index > 0) PebbleDivider(startInset = 54.dp)
                        PebbleNavRow(
                            title = action.label,
                            icon = action.icon,
                            onClick = {
                                onDismiss()
                                action.onClick()
                            },
                        )
                    }
                }
            }
        }
    }
}

/** A model picker: a card of models, the chosen one marked by its accent name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerSheet(
    models: List<ModelInfo>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = pebble.bg,
        shape = RoundedCornerShape(topStart = PebbleDim.card, topEnd = PebbleDim.card),
        dragHandle = null,
    ) {
        Column(Modifier.padding(bottom = 20.dp).navigationBarsPadding()) {
            PebbleSheetHeader(
                title = "Model",
                subtitle = "Which Claude answers this chat",
                onClose = onDismiss,
            )
            Box(Modifier.padding(horizontal = PebbleDim.gutter)) {
                PebbleCard {
                    models.forEachIndexed { index, model ->
                        if (index > 0) PebbleDivider(startInset = 54.dp)
                        val on = model.id == selected
                        PebbleNavRow(
                            title = model.label,
                            subtitle = listOfNotNull(model.note.takeIf { it.isNotBlank() }, model.tag).joinToString(" · ").ifBlank { null },
                            icon = if (on) PebblifyIcons.CheckCircle else PebblifyIcons.Circle,
                            trailing = if (on) {
                                { Text("In use", style = PebbleType.label, color = pebble.accent) }
                            } else {
                                null
                            },
                            onClick = {
                                onSelect(model.id)
                                onDismiss()
                            },
                        )
                    }
                }
            }
        }
    }
}

/** A two-button confirmation, in Pebble's card shape. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = pebble.card,
        shape = RoundedCornerShape(PebbleDim.card),
        title = { Text(title, style = PebbleType.sheetTitle, color = pebble.ink) },
        text = { Text(message, style = PebbleType.body, color = pebble.muted) },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) {
                Text(confirmLabel, style = PebbleType.pill, color = if (danger) pebble.danger else pebble.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = PebbleType.pill, color = pebble.muted)
            }
        },
    )
}

/** A one-field dialog: rename, project name, instructions, a knowledge document. */
@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
) {
    var value by remember { mutableStateOf(initial) }
    val pal = pebble
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = pal.card,
        shape = RoundedCornerShape(PebbleDim.card),
        title = { Text(title, style = PebbleType.sheetTitle, color = pal.ink) },
        text = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(PebbleDim.tile))
                    .background(pal.panel)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = PebbleType.body, color = pal.muted)
                }
                BasicTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = singleLine,
                    minLines = if (singleLine) 1 else minLines,
                    textStyle = PebbleType.body.copy(color = pal.ink),
                    cursorBrush = SolidColor(pal.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value) },
                enabled = value.isNotBlank(),
            ) {
                Text(confirmLabel, style = PebbleType.pill, color = pal.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = PebbleType.pill, color = pal.muted)
            }
        },
    )
}

/** A tiny inline error line, the way Pebble shows a failed action. */
@Composable
fun ErrorLine(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PebbleDim.tile))
            .background(pebble.danger.copy(alpha = 0.12f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(PebblifyIcons.Alert, null, tint = pebble.danger, modifier = Modifier.size(18.dp))
        Text(text, style = PebbleType.body, color = pebble.danger, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

/** A clickable icon, quiet, for row trailing positions. */
@Composable
fun RowIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    tint: Color = pebble.muted,
    size: Int = 20,
) {
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(PebbleDim.pill))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(size.dp))
    }
}

/** A gap the size of the floating nav bar, so a scrolling page can end above it. */
@Composable
fun NavBarSpacer() {
    Spacer(Modifier.height(PebbleDim.navClearance + 12.dp))
}
