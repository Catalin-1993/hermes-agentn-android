package com.mobilefork.hermesagent.ui.calendar

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.calendar.EventPhrases
import com.mobilefork.hermesagent.calendar.EventReminders
import com.mobilefork.hermesagent.calendar.Reach
import com.mobilefork.hermesagent.calendar.Repeat
import com.mobilefork.hermesagent.calendar.RepeatUnit
import com.mobilefork.hermesagent.calendar.calendarEventFrom
import com.mobilefork.hermesagent.calendar.toJson
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellChipRow
import com.mobilefork.hermesagent.ui.shell.ShellChoiceChip
import com.mobilefork.hermesagent.ui.shell.ShellChoiceRow
import com.mobilefork.hermesagent.ui.shell.ShellClockSheet
import com.mobilefork.hermesagent.ui.shell.ShellDaySheet
import com.mobilefork.hermesagent.ui.shell.ShellEntryArea
import com.mobilefork.hermesagent.ui.shell.ShellEntryField
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellRowValue
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.shell.ShellSheetPages
import com.mobilefork.hermesagent.ui.shell.ShellSwitchRow
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.sheetFieldGround
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.json.JSONObject

private enum class FormPage { Event, Repeat, Reminder, Reach }

internal val EventSaver = Saver<CalendarEvent, String>(save = { it.toJson().toString() }, restore = { calendarEventFrom(JSONObject(it)) })

private val REMINDERS = listOf(0, 5, 10, 30, 60, 60 * 24, 60 * 24 * 7)
private val REPEATS = listOf(null, Repeat(RepeatUnit.Daily), Repeat(RepeatUnit.Weekdays), Repeat(RepeatUnit.Weekly), Repeat(RepeatUnit.Weekly, 2), Repeat(RepeatUnit.Monthly), Repeat(RepeatUnit.Yearly))
internal val CATEGORIES = listOf("Work", "Personal", "Meeting", URGENT, "Holiday")

/**
 * Makes an event or changes one. The title may say when it is ("Dentist tomorrow at 15:00"): what it says is
 * read at once into the rows below, and leaves the title when the event is saved.
 */
@Composable
internal fun EventForm(
    initial: CalendarEvent,
    isNew: Boolean,
    clashes: (CalendarEvent) -> List<CalendarEvent>,
    onSave: (CalendarEvent, Reach) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val twentyFour = LocalTwentyFourHours.current
    val muted = LocalHermesGlassTokens.current.mutedText
    var page by rememberSaveable { mutableStateOf(FormPage.Event) }
    var draft by rememberSaveable(stateSaver = EventSaver) { mutableStateOf(initial) }
    var line by rememberSaveable { mutableStateOf(initial.title) }
    val phrase = remember(line) { if (line.trim() == initial.title.trim()) null else EventPhrases.read(line).takeIf { it.saysWhen && it.title.isNotBlank() } }
    val event = (phrase?.applyTo(draft) ?: draft).copy(title = phrase?.title ?: line.trim())

    /** Once a row is set by hand, what the title said is taken over and the row has the last word. */
    fun set(change: (CalendarEvent) -> CalendarEvent) {
        val title = event.title
        draft = change(event)
        if (phrase != null) line = title
        focus.clearFocus()
    }

    val askNotices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun save(reach: Reach) {
        if (event.reminders.isNotEmpty() && Build.VERSION.SDK_INT >= 33 && EventReminders.available(context) && !EventReminders.allowed(context)) {
            askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (isNew && !event.allDay) EventReminders.saveUsual(context, event.reminders)
        onSave(event, reach)
    }

    var picking by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    fun pickDay(title: String, from: LocalDate, then: (LocalDate) -> Unit) {
        focus.clearFocus()
        picking = { ShellDaySheet(title, from, onPick = then, onDismiss = { picking = null }) }
    }

    fun pickClock(title: String, from: LocalTime, then: (LocalTime) -> Unit) {
        focus.clearFocus()
        picking = { ShellClockSheet(title, from, twentyFour, onPick = then, onDismiss = { picking = null }) }
    }

    val saveButton: @Composable ColumnScope.() -> Unit = {
        ShellMainButton(if (isNew) CalendarWords.create else CalendarWords.save, Modifier.testTag("HermesEventSave"), enabled = event.title.isNotBlank()) {
            // Changing how it repeats is about all of them; anything else is asked.
            if (initial.repeat != null && !isNew) page = FormPage.Reach else save(Reach.Every)
        }
    }
    ShellSheet(onDismiss, "HermesEventForm", footer = saveButton.takeIf { page == FormPage.Event }) {
        ShellSheetPages(page, depth = { it.ordinal.coerceAtMost(1) }) { shown ->
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (shown) {
                    FormPage.Event -> {
                        ShellSheetHeader(if (isNew) CalendarWords.add else CalendarWords.editTitle)
                        ShellEntryArea {
                            ShellEntryField(line, { line = it }, CalendarWords.titleHint, "HermesEventTitle", primary = true, autoFocus = isNew && initial.title.isBlank(), onDone = { focus.clearFocus() })
                            ShellEntryField(draft.notes, { draft = draft.copy(notes = it) }, CalendarWords.notes, "HermesEventNotes", minLines = 1)
                        }
                        ShellGroup {
                            ShellSwitchRow(CalendarWords.allDay, event.allDay, { on ->
                                set {
                                    if (on) it.copy(start = it.firstDay.atStartOfDay(), end = it.lastDay.atStartOfDay(), allDay = true, reminders = emptyList())
                                    else it.copy(start = it.firstDay.atTime(nextHour()), end = it.lastDay.atTime(nextHour()).plusHours(1), allDay = false)
                                }
                            }, switchTag = "HermesEventAllDay", leading = { ShellRowIcon(R.drawable.ic_form_clock) })
                            MomentRow(CalendarWords.starts, event.start, event.allDay, "HermesEventStart", onDay = { pickDay(CalendarWords.starts, event.firstDay) { day -> set { it.on(day) } } }) {
                                pickClock(CalendarWords.starts, event.start.toLocalTime()) { time ->
                                    set { val start = it.firstDay.atTime(time); it.copy(start = start, end = start.plusMinutes(it.minutes)) }
                                }
                            }
                            MomentRow(CalendarWords.ends, event.end, event.allDay, "HermesEventEnd", onDay = {
                                pickDay(CalendarWords.ends, event.end.toLocalDate()) { day -> set { it.withEnd(day.atTime(it.end.toLocalTime())) } }
                            }) { pickClock(CalendarWords.ends, event.end.toLocalTime()) { time -> set { it.withEnd(it.end.toLocalDate().atTime(time)) } } }
                            ValueRow(CalendarWords.repeat, CalendarWords.repeat(event.repeat), R.drawable.ic_form_repeat, "HermesEventRepeat") { focus.clearFocus(); page = FormPage.Repeat }
                            if (EventReminders.available(context)) ValueRow(CalendarWords.reminder, CalendarWords.reminders(event.reminders), R.drawable.ic_form_bell, "HermesEventReminder") { focus.clearFocus(); page = FormPage.Reminder }
                            Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                ShellRowIcon(R.drawable.ic_form_place)
                                ShellEntryField(draft.location, { draft = draft.copy(location = it) }, CalendarWords.location, "HermesEventLocation", minLines = 1, maxLines = 1)
                            }
                        }
                        ShellChipRow {
                            (CATEGORIES + event.category).distinct().forEach { name ->
                                ShellChoiceChip(name, event.category == name, { set { it.copy(category = name) } }, "HermesEventCategory_$name")
                            }
                        }
                        val same = remember(event.start, event.end, event.allDay) { clashes(event) }
                        if (same.isNotEmpty()) {
                            Text(
                                CalendarWords.sameTime + ": " + same.take(2).joinToString(", ") { "${it.title}, ${CalendarWords.hours(it, twentyFour)}" },
                                Modifier.padding(horizontal = 4.dp).testTag("HermesEventClash"), style = MaterialTheme.typography.bodyMedium, color = muted,
                            )
                        }
                    }

                    FormPage.Repeat -> {
                        ShellSheetHeader(CalendarWords.repeat, onBack = { page = FormPage.Event })
                        val until = event.repeat?.until
                        ShellGroup {
                            (REPEATS + event.repeat?.copy(until = null)).distinct().forEach { rule ->
                                ShellChoiceRow(CalendarWords.repeat(rule), event.repeat?.copy(until = null) == rule, { set { it.copy(repeat = rule?.copy(until = until)) } }, Modifier.testTag("HermesRepeat_${rule?.unit?.key ?: "none"}${rule?.every ?: ""}"))
                            }
                        }
                        if (event.repeat != null) {
                            ShellGroup {
                                ShellListRow(
                                    CalendarWords.repeatEnds,
                                    Modifier.testTag("HermesRepeatUntil"),
                                    onClick = { pickDay(CalendarWords.repeatEnds, until ?: event.firstDay.plusMonths(3)) { day -> set { it.copy(repeat = it.repeat?.copy(until = maxOf(day, it.firstDay))) } } },
                                    trailing = { ShellRowValue(until?.let { CalendarWords.shortDay(it) } ?: CalendarWords.never) },
                                )
                                if (until != null) ShellListRow(CalendarWords.never, onClick = { set { it.copy(repeat = it.repeat?.copy(until = null)) } })
                            }
                        }
                    }

                    FormPage.Reminder -> {
                        ShellSheetHeader(CalendarWords.reminder, onBack = { page = FormPage.Event })
                        ShellGroup {
                            ShellChoiceRow(CalendarWords.none, event.reminders.isEmpty(), { set { it.copy(reminders = emptyList()) } }, Modifier.testTag("HermesReminder_none"))
                            (REMINDERS + event.reminders).distinct().sorted().forEach { minutes ->
                                ShellChoiceRow(CalendarWords.reminder(minutes), minutes in event.reminders, {
                                    set { it.copy(reminders = if (minutes in it.reminders) it.reminders - minutes else (it.reminders + minutes).sorted()) }
                                }, Modifier.testTag("HermesReminder_$minutes"))
                            }
                        }
                    }

                    FormPage.Reach -> ReachChoices(CalendarWords.whichOnes, onBack = { page = FormPage.Event }) { save(it) }
                }
            }
        }
    }
    picking?.invoke()
}

/** For which times of a repeating event a change is. */
@Composable
internal fun ReachChoices(title: String, onBack: () -> Unit, onChoose: (Reach) -> Unit) {
    ShellSheetHeader(title, onBack = onBack)
    ShellGroup {
        Reach.entries.forEach { reach -> ShellListRow(CalendarWords.reach(reach), Modifier.testTag("HermesReach_$reach"), onClick = { onChoose(reach) }) }
    }
}

/** An end before the start moves the start along with it. */
private fun CalendarEvent.withEnd(end: LocalDateTime): CalendarEvent = when {
    allDay -> copy(end = maxOf(end, start))
    end > start -> copy(end = end)
    else -> copy(start = end.minusMinutes(minutes.coerceAtLeast(15)), end = end)
}

internal fun nextHour(now: LocalTime = LocalTime.now()): LocalTime = LocalTime.of((now.hour + 1).coerceIn(8, 22), 0)

@Composable
private fun MomentRow(label: String, at: LocalDateTime, allDay: Boolean, tag: String, onDay: () -> Unit, onClock: () -> Unit) {
    // The label stands under the words above it, whose row carries the clock.
    ShellListRow(label, contentPadding = PaddingValues(start = 54.dp, end = 16.dp, top = 4.dp, bottom = 4.dp), trailing = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Tappable(CalendarWords.shortDay(at.toLocalDate()), "${tag}Day", onDay)
            if (!allDay) Tappable(CalendarWords.clock(at.toLocalTime(), LocalTwentyFourHours.current), "${tag}Clock", onClock)
        }
    })
}

@Composable
private fun Tappable(text: String, tag: String, onClick: () -> Unit) = Text(
    text,
    Modifier.clip(RoundedCornerShape(12.dp)).background(sheetFieldGround()).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp).testTag(tag),
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurface,
    maxLines = 1,
    softWrap = false,
)

@Composable
private fun ValueRow(label: String, value: String, @DrawableRes iconRes: Int, tag: String, onClick: () -> Unit) = ShellListRow(label, Modifier.testTag(tag), onClick = onClick, leading = { ShellRowIcon(iconRes) }, trailing = {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        ShellRowValue(value)
        ShellChevron()
    }
})
