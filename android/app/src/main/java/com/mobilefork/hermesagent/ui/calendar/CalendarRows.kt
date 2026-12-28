package com.mobilefork.hermesagent.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.calendar.CalendarWeather
import com.mobilefork.hermesagent.calendar.DayWeather
import com.mobilefork.hermesagent.calendar.Occurrence
import com.mobilefork.hermesagent.ui.shell.ShellRowRadius
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import java.time.LocalDate

/** Whether the phone writes 15:00 or 3:00 PM. */
internal val LocalTwentyFourHours = compositionLocalOf { true }

internal const val URGENT = "Urgent"

/** The only colours of the calendar: the accent for the person's own events, a warning for urgent ones, grey for the rest. */
@Composable
internal fun eventTone(event: CalendarEvent): Color = when {
    event.category == URGENT -> MaterialTheme.colorScheme.error
    event.fromPhone || event.holiday -> LocalHermesGlassTokens.current.mutedText
    else -> MaterialTheme.colorScheme.primary
}

/** One event of a list: its hours on the left, a line in its tone, what it is. [showDay] where the list mixes days. */
@Composable
internal fun EventRow(event: CalendarEvent, onClick: () -> Unit, modifier: Modifier = Modifier, day: LocalDate = event.firstDay, showDay: Boolean = false) {
    val muted = LocalHermesGlassTokens.current.mutedText
    val twentyFour = LocalTwentyFourHours.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ShellRowRadius))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .height(IntrinsicSize.Min)
            .testTag("HermesCalendarEvent"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(if (showDay) 88.dp else if (twentyFour) 52.dp else 72.dp)) {
            val (first, second) = when {
                showDay -> CalendarWords.shortDay(day) to if (event.allDay) CalendarWords.allDay else CalendarWords.clock(event.start.toLocalTime(), twentyFour)
                event.allDay -> CalendarWords.allDay to ""
                // On its middle days it has neither beginning nor end.
                day != event.firstDay && day != event.lastDay -> CalendarWords.allDay to ""
                day != event.firstDay -> "until" to CalendarWords.clock(event.end.toLocalTime(), twentyFour)
                else -> CalendarWords.clock(event.start.toLocalTime(), twentyFour) to CalendarWords.clock(event.end.toLocalTime(), twentyFour)
            }
            Text(first, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
            if (second.isNotEmpty()) Text(second, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, softWrap = false)
        }
        Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(eventTone(event)))
        Column(Modifier.weight(1f)) {
            Text(event.title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val under = event.location.ifBlank { event.notes.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty() }
            if (under.isNotBlank()) Text(under, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (event.pageId != null) Icon(painterResource(R.drawable.ic_tab_note), contentDescription = CalendarWords.openPage, tint = muted, modifier = Modifier.size(18.dp))
    }
}

/** The name of a day over its events, with that day's weather where it is known. */
@Composable
internal fun DayHeading(text: String, modifier: Modifier = Modifier, weather: DayWeather? = null, onWeather: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (weather != null) {
            Text(
                weatherLine(weather),
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onWeather)
                    .padding(vertical = 4.dp)
                    .testTag("HermesCalendarWeather"),
                style = MaterialTheme.typography.bodySmall,
                color = LocalHermesGlassTokens.current.mutedText,
                maxLines = 1,
            )
        }
    }
}

internal fun weatherLine(weather: DayWeather): String {
    fun degrees(value: Int) = "${if (value < 0) "−" else ""}${kotlin.math.abs(value)}°"
    val range = "${degrees(weather.high)} / ${degrees(weather.low)}"
    return listOf(CalendarWeather.words(weather.code), weather.now?.let { "${degrees(it)} now" }, range).filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")
}

/** The events of one day, or the quiet line that a day without any has. */
@Composable
internal fun DayEvents(day: LocalDate, events: List<Occurrence>, onOpen: (Occurrence) -> Unit, onAdd: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        events.forEach { EventRow(it.event, onClick = { onOpen(it) }, day = day) }
        if (events.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(ShellRowRadius)).clickable(role = Role.Button, onClick = onAdd).padding(horizontal = 12.dp, vertical = 12.dp).testTag("HermesCalendarEmptyDay"),
            ) {
                Text(CalendarWords.nothing, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(CalendarWords.nothingNote, style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
            }
        }
    }
}
