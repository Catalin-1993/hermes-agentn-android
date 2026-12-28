package com.mobilefork.hermesagent.ui.calendar

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.calendar.EventReminders
import com.mobilefork.hermesagent.calendar.Reach
import com.mobilefork.hermesagent.ui.shell.ShellActionRow
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellSheetClose
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.shell.ShellSheetPages
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens

/** What a tap on an event opens: what is known about it, and what can be done with it. */
internal class EventActions(
    val onEdit: () -> Unit,
    val onPage: () -> Unit,
    val onPrepare: () -> Unit,
    val onShare: () -> Unit,
    val onDuplicate: () -> Unit,
    val onDelete: (Reach) -> Unit,
    val onOpenInPhone: () -> Unit,
)

@Composable
internal fun EventDetails(event: CalendarEvent, pageTitle: String?, actions: EventActions, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val twentyFour = LocalTwentyFourHours.current
    val muted = LocalHermesGlassTokens.current.mutedText
    var choosing by rememberSaveable { mutableStateOf(false) }
    ShellSheet(onDismiss, "HermesEventDetails") {
        ShellSheetPages(choosing, depth = { if (it) 1 else 0 }) { which ->
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (which) {
                    ReachChoices(CalendarWords.whichGo, onBack = { choosing = false }, onChoose = actions.onDelete)
                    return@Column
                }
                ShellSheetHeader(event.title, trailing = if (event.fromPhone) null else ({
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = actions.onEdit, modifier = Modifier.testTag("HermesEventEdit")) {
                            Icon(painterResource(R.drawable.ic_ui_edit), contentDescription = CalendarWords.edit, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
                        }
                        ShellSheetClose(onDismiss)
                    }
                }))
                Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    @Composable
                    fun line(text: String, strong: Boolean = false, modifier: Modifier = Modifier) = Text(
                        text, modifier,
                        style = if (strong) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                        color = if (strong) MaterialTheme.colorScheme.onSurface else muted,
                    )
                    line(CalendarWords.whenLine(event, twentyFour), strong = true)
                    if (event.repeat != null) line(CalendarWords.repeat(event.repeat))
                    if (event.reminders.isNotEmpty() && EventReminders.available(context)) {
                        line(CalendarWords.reminder + ": " + CalendarWords.reminders(event.reminders).lowercase())
                        if (!EventReminders.allowed(context)) line(CalendarWords.remindersOff)
                    }
                    if (event.location.isNotBlank()) line(event.location, strong = true, modifier = Modifier.clickable(onClickLabel = CalendarWords.location) { openPlace(context, event.location) }.padding(vertical = 4.dp).testTag("HermesEventPlace"))
                    if (event.fromPhone) line(CalendarWords.fromPhone(event.category))
                }
                if (event.notes.isNotBlank()) SelectionContainer(Modifier.padding(horizontal = 4.dp)) { Text(event.notes, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface) }
                ShellGroup {
                    if (event.fromPhone) {
                        ShellActionRow(CalendarWords.openInPhone, R.drawable.ic_action_external, Modifier.testTag("HermesEventInPhone"), onClick = actions.onOpenInPhone)
                    } else {
                        ShellActionRow(if (pageTitle == null) CalendarWords.addPage else CalendarWords.openPage, R.drawable.ic_tab_note, Modifier.testTag("HermesEventPage"), subtitle = pageTitle ?: CalendarWords.addPageNote, onClick = actions.onPage)
                    }
                    ShellActionRow(CalendarWords.prepare, R.drawable.ic_menu_sparkle, Modifier.testTag("HermesEventPrepare"), onClick = actions.onPrepare)
                    ShellActionRow(CalendarWords.share, R.drawable.ic_agent_share, Modifier.testTag("HermesEventShare"), onClick = actions.onShare)
                    ShellActionRow(if (event.fromPhone) CalendarWords.copyHere else CalendarWords.duplicate, R.drawable.ic_agent_copy, Modifier.testTag("HermesEventDuplicate"), onClick = actions.onDuplicate)
                    if (!event.fromPhone) {
                        ShellActionRow(CalendarWords.delete, R.drawable.ic_action_trash, Modifier.testTag("HermesEventDelete"), destructive = true) {
                            if (event.repeat == null) actions.onDelete(Reach.Every) else choosing = true
                        }
                    }
                }
            }
        }
    }
}

/** An address opens the map; a link, such as that of a video call, opens itself. */
private fun openPlace(context: android.content.Context, place: String) {
    val link = Regex("https?://\\S+").find(place)?.value
    val uri = if (link != null) Uri.parse(link) else Uri.parse("geo:0,0?q=" + Uri.encode(place))
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
