package com.mobilefork.hermesagent.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.calendar.Occurrence
import com.mobilefork.hermesagent.calendar.on
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** The names of the week's days over the grid. */
@Composable
internal fun WeekdayNames(first: DayOfWeek, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        repeat(7) { i ->
            Text(
                first.plus(i.toLong()).getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = LocalHermesGlassTokens.current.mutedText,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

/** A month straight on the page: the chosen day in the accent, today in its colour, a dot for each event up to three. */
@Composable
internal fun MonthGrid(month: LocalDate, first: DayOfWeek, chosen: LocalDate, today: LocalDate, occurrences: List<Occurrence>, onDay: (LocalDate) -> Unit) {
    val days = remember(month, first) { monthDays(month, first) }
    val byDay = remember(days, occurrences) { days.associateWith { occurrences.on(it) } }
    Column(Modifier.fillMaxWidth()) {
        days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    DayCell(
                        day = day,
                        inMonth = day.month == month.month,
                        chosen = day == chosen,
                        today = day == today,
                        events = byDay.getValue(day),
                        onClick = { onDay(day) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
internal fun DayCell(day: LocalDate, inMonth: Boolean, chosen: Boolean, today: Boolean, events: List<Occurrence>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val ink = when {
        chosen -> scheme.onPrimary
        today -> scheme.primary
        inMonth -> scheme.onBackground
        else -> LocalHermesGlassTokens.current.mutedText.copy(alpha = 0.55f)
    }
    val said = CalendarWords.day(day) + if (events.isEmpty()) "" else ", " + if (events.size == 1) "1 event" else "${events.size} events"
    Column(
        modifier
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = said; selected = chosen }
            .testTag("HermesCalendarDay_$day")
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(if (chosen) scheme.primary else Color.Transparent), contentAlignment = Alignment.Center) {
            Text("${day.dayOfMonth}", style = MaterialTheme.typography.bodyLarge, fontWeight = if (chosen || today) FontWeight.SemiBold else FontWeight.Normal, color = ink)
        }
        Row(Modifier.height(8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            events.take(3).forEach { Box(Modifier.size(4.dp).background(eventTone(it.event).copy(alpha = if (inMonth) 1f else 0.5f), CircleShape)) }
        }
    }
}
