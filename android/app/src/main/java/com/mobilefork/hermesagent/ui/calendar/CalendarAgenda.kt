package com.mobilefork.hermesagent.ui.calendar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.calendar.DayWeather
import com.mobilefork.hermesagent.calendar.Occurrence
import com.mobilefork.hermesagent.calendar.occurrences
import com.mobilefork.hermesagent.calendar.on
import com.mobilefork.hermesagent.ui.shell.ShellEmptyState
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRowBleed
import com.mobilefork.hermesagent.ui.shell.bleed
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.TextButton
import java.time.LocalDate

/** What comes, day after day; a day without events is left out, except today. */
@Composable
internal fun Agenda(occurrences: List<Occurrence>, from: LocalDate, today: LocalDate, weather: Map<LocalDate, DayWeather>, bottom: PaddingValues, onWeather: () -> Unit, onOpen: (Occurrence) -> Unit, onAdd: () -> Unit, onEarlier: () -> Unit, onLater: () -> Unit) {
    val days = remember(occurrences, from, today) {
        // One that began before the first day shown stands on that day; today also has what is still going on.
        val found = occurrences.groupBy { maxOf(it.day, from) }
        (found.keys + today).sorted().map { it to if (it == today) occurrences.on(today) else found[it].orEmpty() }
    }
    LazyColumn(Modifier.fillMaxSize().testTag("HermesCalendarAgenda"), contentPadding = PaddingValues(start = ShellPageMargin, end = ShellPageMargin, bottom = bottom.calculateBottomPadding())) {
        item("earlier") { QuietMore(CalendarWords.previous, "HermesAgendaEarlier", onEarlier) }
        days.forEach { (day, events) ->
            item("day-$day") { DayHeading(CalendarWords.day(day, today), weather = weather[day], onWeather = onWeather) }
            item("events-$day") { Box(Modifier.bleed(ShellRowBleed)) { DayEvents(day, events, onOpen, onAdd) } }
        }
        item("later") { QuietMore(CalendarWords.next, "HermesAgendaLater", onLater) }
    }
}

@Composable
private fun QuietMore(label: String, tag: String, onClick: () -> Unit) =
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag(tag)) { Text(label, color = LocalHermesGlassTokens.current.mutedText) }

/** One line of a search: the event on its next day, or its last one when all are past. */
internal fun searchEvents(events: List<CalendarEvent>, query: String, today: LocalDate): List<Occurrence> {
    if (query.isBlank()) return emptyList()
    val found = events.filter { it.matches(query.trim()) }.map { event ->
        val next = event.occurrences(today, today.plusYears(2)).firstOrNull()
        next ?: event.occurrences(event.firstDay, today).lastOrNull() ?: Occurrence(event)
    }
    val (coming, past) = found.partition { it.event.lastDay >= today }
    return coming.sortedBy { it.event.start } + past.sortedByDescending { it.event.start }
}

@Composable
internal fun SearchResults(query: String, found: List<Occurrence>, bottom: PaddingValues, onOpen: (Occurrence) -> Unit) {
    if (query.isBlank()) {
        Text(CalendarWords.searchHint, Modifier.fillMaxWidth().padding(24.dp), style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText, textAlign = TextAlign.Center)
        return
    }
    if (found.isEmpty()) {
        ShellEmptyState(R.drawable.ic_ui_search, CalendarWords.nothingFound)
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag("HermesCalendarResults"), contentPadding = PaddingValues(start = ShellPageMargin - ShellRowBleed, end = ShellPageMargin - ShellRowBleed, top = 8.dp, bottom = bottom.calculateBottomPadding())) {
        items(found, key = { it.key }) { EventRow(it.event, onClick = { onOpen(it) }, showDay = true) }
    }
}
