package com.mobilefork.hermesagent.ui.calendar

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.mobilefork.hermesagent.calendar.Occurrence
import com.mobilefork.hermesagent.calendar.on
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val HourHeight = 56.dp
private val Gutter = 46.dp
private const val DAY_MINUTES = 24 * 60

/** Where an event stands on the timeline of one day; events at the same time share the width. */
internal data class Placed(val occurrence: Occurrence, val from: Int, val to: Int, val column: Int, val columns: Int)

/** The events of [day] with hours, side by side where they meet. Those of whole days stand above the timeline. */
internal fun placeOn(day: LocalDate, occurrences: List<Occurrence>): List<Placed> {
    val midnight = day.atStartOfDay()
    val timed = occurrences.on(day).filter { !it.event.allDay }.map { o ->
        val from = ChronoUnit.MINUTES.between(midnight, o.event.start).coerceIn(0, DAY_MINUTES.toLong() - 1).toInt()
        val to = ChronoUnit.MINUTES.between(midnight, o.event.end).coerceIn(0, DAY_MINUTES.toLong()).toInt()
        // A very short event still gets enough height to be read and touched.
        Triple(o, from, maxOf(to, from + 25).coerceAtMost(DAY_MINUTES))
    }.sortedWith(compareBy({ it.second }, { -it.third }))
    val placed = mutableListOf<Placed>()
    var group = mutableListOf<Placed>()
    var groupEnd = 0
    fun close() {
        val columns = (group.maxOfOrNull { it.column } ?: 0) + 1
        placed += group.map { it.copy(columns = columns) }
        group = mutableListOf()
    }
    timed.forEach { (o, from, to) ->
        if (from >= groupEnd) close()
        val taken = group.filter { it.to > from }.map { it.column }.toSet()
        group += Placed(o, from, to, generateSequence(0) { it + 1 }.first { it !in taken }, 1)
        groupEnd = if (group.size == 1) to else maxOf(groupEnd, to)
    }
    close()
    return placed
}

/**
 * One day or a week by its hours. A touch on an empty place starts an event there; holding an event and
 * dragging it moves it.
 */
@Composable
internal fun Timeline(
    days: List<LocalDate>,
    first: DayOfWeek,
    chosen: LocalDate,
    today: LocalDate,
    occurrences: List<Occurrence>,
    scroll: ScrollState,
    bottom: PaddingValues,
    onDay: (LocalDate) -> Unit,
    onOpen: (Occurrence) -> Unit,
    onAdd: (LocalDateTime) -> Unit,
    onMove: (Occurrence, LocalDateTime) -> Unit,
) {
    val twentyFour = LocalTwentyFourHours.current
    val muted = LocalHermesGlassTokens.current.mutedText
    val line = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val week = remember(days, first) { days.first().weekStart(first).let { from -> List(7) { from.plusDays(it.toLong()) } } }
    val density = LocalDensity.current
    val hour = with(density) { HourHeight.toPx() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = Gutter)) {
            WeekdayNames(first)
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    DayCell(day, inMonth = true, chosen = day == chosen, today = day == today, events = if (days.size == 1) occurrences.on(day) else emptyList(), onClick = { onDay(day) }, modifier = Modifier.weight(1f))
                }
            }
        }
        val whole = days.map { day -> occurrences.on(day).filter { it.event.allDay } }
        if (whole.any { it.isNotEmpty() }) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).testTag("HermesCalendarAllDay")) {
                Text(CalendarWords.allDay.lowercase(), Modifier.width(Gutter).padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, softWrap = false)
                whole.forEach { events ->
                    Column(Modifier.weight(1f).padding(horizontal = 1.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        events.take(if (events.size > 3) 2 else 3).forEach { AllDayMark(it, onOpen) }
                        if (events.size > 3) Text("+${events.size - 2}", style = MaterialTheme.typography.labelSmall, color = muted)
                    }
                }
            }
        }
        Row(
            Modifier
                .fillMaxSize()
                .drawBehind { drawLine(line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
                .verticalScroll(scroll)
                .padding(top = 8.dp, bottom = bottom.calculateBottomPadding(), end = bottom.calculateEndPadding(androidx.compose.ui.unit.LayoutDirection.Ltr))
                .height(HourHeight * 24),
        ) {
            Box(Modifier.width(Gutter).fillMaxHeight()) {
                (1..23).forEach { h ->
                    Text(CalendarWords.hour(h, twentyFour), Modifier.offset(y = HourHeight * h - 8.dp), style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, softWrap = false)
                }
            }
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxHeight().drawBehind {
                    (0..24).forEach { drawLine(line, Offset(0f, it * hour), Offset(size.width, it * hour), 1.dp.toPx()) }
                    val wide = size.width / days.size
                    (1 until days.size).forEach { drawLine(line, Offset(it * wide, 0f), Offset(it * wide, size.height), 1.dp.toPx()) }
                },
            ) {
                val wide = maxWidth / days.size
                val add by rememberUpdatedState(onAdd)
                days.forEachIndexed { index, day ->
                    Box(
                        Modifier.offset(x = wide * index).width(wide).fillMaxHeight()
                            .pointerInput(day) {
                                detectTapGestures { at ->
                                    val half = (at.y / hour * 2).toInt().coerceIn(0, 47)
                                    add(day.atStartOfDay().plusMinutes(half * 30L))
                                }
                            }
                            .testTag("HermesCalendarColumn_$day"),
                    ) {
                        placeOn(day, occurrences).forEach { placed ->
                            val part = wide / placed.columns
                            TimedMark(
                                placed = placed,
                                narrow = days.size > 1 || placed.columns > 2,
                                // A drag to the side goes to another day of the week.
                                dayWidth = if (days.size > 1) with(density) { wide.toPx() } else 0f,
                                hour = hour,
                                onOpen = onOpen,
                                onMove = { days, minutes -> onMove(placed.occurrence, placed.occurrence.event.start.plusDays(days).plusMinutes(minutes)) },
                                modifier = Modifier
                                    .offset(x = part * placed.column, y = HourHeight * (placed.from / 60f))
                                    .width(part)
                                    .height(HourHeight * ((placed.to - placed.from) / 60f)),
                            )
                        }
                        if (day == today) NowLine()
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        // It opens where the day is, not at midnight.
        if (scroll.value == 0) scroll.scrollTo(((LocalDateTime.now().hour - 2).coerceIn(7, 13) * hour).roundToInt())
    }
}

@Composable
private fun NowLine() {
    val now by produceState(LocalDateTime.now()) { while (true) { delay(30_000); value = LocalDateTime.now() } }
    val color = MaterialTheme.colorScheme.error
    Box(Modifier.zIndex(3f).offset(y = HourHeight * ((now.hour * 60 + now.minute) / 60f) - 4.dp).fillMaxWidth().height(8.dp), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(1.5.dp).background(color))
        Box(Modifier.offset(x = (-4).dp).size(8.dp).background(color, CircleShape))
    }
}

@Composable
private fun AllDayMark(occurrence: Occurrence, onOpen: (Occurrence) -> Unit) {
    val tone = eventTone(occurrence.event)
    Text(
        occurrence.event.title,
        Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(tone.copy(alpha = 0.16f)).clickable(role = Role.Button) { onOpen(occurrence) }.padding(horizontal = 5.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun TimedMark(placed: Placed, narrow: Boolean, dayWidth: Float, hour: Float, onOpen: (Occurrence) -> Unit, onMove: (days: Long, minutes: Long) -> Unit, modifier: Modifier) {
    val event = placed.occurrence.event
    val twentyFour = LocalTwentyFourHours.current
    val tone = eventTone(event)
    val haptic = LocalHapticFeedback.current
    val glass = LocalHermesGlassTokens.current
    var drag by remember(event) { mutableStateOf<Offset?>(null) }
    val move by rememberUpdatedState(onMove)
    fun steps(at: Offset): Pair<Long, Long> =
        (if (dayWidth > 0) (at.x / dayWidth).roundToInt().toLong() else 0L) to (at.y / hour * 4).roundToInt() * 15L
    val movable = !event.fromPhone
    Row(
        modifier
            .zIndex(if (drag != null) 2f else 1f)
            .offset {
                drag?.let { val (days, minutes) = steps(it); IntOffset((days * dayWidth).roundToInt(), (minutes / 60f * hour).roundToInt()) } ?: IntOffset.Zero
            }
            .padding(1.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(tone.copy(alpha = (if (glass.lightCanvas) 0.15f else 0.28f) + if (drag != null) 0.18f else 0f).compositeOver(glass.canvas))
            .clickable(role = Role.Button) { onOpen(placed.occurrence) }
            .then(
                if (!movable) Modifier else Modifier.pointerInput(event, dayWidth) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { drag = Offset.Zero; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                        onDrag = { change, by -> change.consume(); drag = (drag ?: Offset.Zero) + by },
                        onDragCancel = { drag = null },
                        onDragEnd = {
                            val (days, minutes) = steps(drag ?: Offset.Zero)
                            drag = null
                            if (days != 0L || minutes != 0L) move(days, minutes)
                        },
                    )
                },
            )
            .semantics(mergeDescendants = true) { contentDescription = "${event.title}, ${CalendarWords.hours(event, twentyFour)}" }
            .testTag("HermesCalendarTimed"),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(tone))
        Column(Modifier.padding(start = if (narrow) 3.dp else 8.dp, end = 2.dp, top = 3.dp)) {
            val shown = drag?.let { event.start.plusMinutes(steps(it).second) } ?: event.start
            Text(event.title, style = if (narrow) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, maxLines = if (placed.to - placed.from >= 60) 3 else 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start)
            if (drag != null || (!narrow && placed.to - placed.from >= 45)) {
                Text(
                    if (drag != null) CalendarWords.clock(shown.toLocalTime(), twentyFour) else listOf(CalendarWords.hours(event, twentyFour), event.location).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalHermesGlassTokens.current.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
