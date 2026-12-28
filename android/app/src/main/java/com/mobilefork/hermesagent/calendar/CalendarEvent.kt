package com.mobilefork.hermesagent.calendar

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** How often an event comes back. [every] on [Repeat] counts these: two weeks is Weekly, every 2. */
enum class RepeatUnit(val key: String) {
    Daily("daily"), Weekdays("weekdays"), Weekly("weekly"), Monthly("monthly"), Yearly("yearly");

    companion object {
        fun of(key: String): RepeatUnit? = entries.firstOrNull { it.key == key.trim().lowercase() }
    }
}

data class Repeat(val unit: RepeatUnit, val every: Int = 1, val until: LocalDate? = null)

/**
 * One event of the calendar. [end] is when it is over; an event of whole days starts at midnight of its first
 * day and ends at midnight of its last one, so [lastDay] is always the last day it stands on.
 */
data class CalendarEvent(
    val id: String = "e-" + UUID.randomUUID().toString().take(8),
    val title: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val allDay: Boolean = false,
    val repeat: Repeat? = null,
    /** Days on which a repeating event was taken out or changed on its own. */
    val skipped: Set<LocalDate> = emptySet(),
    /** Minutes before the start at which the phone says so; 0 is at the start. */
    val reminders: List<Int> = emptyList(),
    val category: String = DEFAULT_CATEGORY,
    val location: String = "",
    val notes: String = "",
    /** The page of the library that belongs to it. */
    val pageId: String? = null,
    val holiday: Boolean = false,
    /** Read from the phone's own calendar: shown here, changed there. */
    val fromPhone: Boolean = false,
) {
    val firstDay: LocalDate get() = start.toLocalDate()

    /** An event that ends at midnight does not stand on the day that begins then. */
    val lastDay: LocalDate get() {
        val day = end.toLocalDate()
        return if (!allDay && day > firstDay && end.toLocalTime() == LocalTime.MIDNIGHT) day.minusDays(1) else maxOf(day, firstDay)
    }

    val minutes: Long get() = ChronoUnit.MINUTES.between(start, end)

    /** The same event, moved so that it starts on [day]. */
    fun on(day: LocalDate): CalendarEvent {
        val by = ChronoUnit.DAYS.between(firstDay, day)
        return if (by == 0L) this else copy(start = start.plusDays(by), end = end.plusDays(by))
    }

    /** "10:30 - 11:15", or that it takes the whole day. */
    fun clock(allDayWord: String = ALL_DAY): String =
        if (allDay) allDayWord else "%02d:%02d - %02d:%02d".format(java.util.Locale.ROOT, start.hour, start.minute, end.hour, end.minute)

    fun matches(query: String): Boolean =
        listOf(title, location, notes, category).any { it.contains(query, ignoreCase = true) }

    companion object {
        const val DEFAULT_CATEGORY = "Work"
        const val ALL_DAY = "All day"

        fun allDay(title: String, first: LocalDate, last: LocalDate = first) =
            CalendarEvent(title = title, start = first.atStartOfDay(), end = maxOf(first, last).atStartOfDay(), allDay = true)
    }
}

/** An event on one of the days it happens: [event] already carries that day's times. */
data class Occurrence(val event: CalendarEvent) {
    val day: LocalDate get() = event.firstDay
    val key: String get() = "${event.id}@$day"
}

/** Every time an event happens that touches [from]..[to], in order. */
fun occurrencesOf(events: List<CalendarEvent>, from: LocalDate, to: LocalDate): List<Occurrence> =
    events.flatMap { it.occurrences(from, to) }.sortedWith(OCCURRENCE_ORDER)

/** Whole days first, then by the clock; the same time by name, so the order never flickers. */
val OCCURRENCE_ORDER: Comparator<Occurrence> =
    compareBy<Occurrence>({ it.day }, { !it.event.allDay }, { it.event.start }, { it.event.title.lowercase() })

fun CalendarEvent.occurrences(from: LocalDate, to: LocalDate): List<Occurrence> {
    val length = ChronoUnit.DAYS.between(firstDay, lastDay)
    val rule = repeat ?: return if (firstDay <= to && lastDay >= from) listOf(Occurrence(this)) else emptyList()
    val last = rule.until?.let { minOf(it, to) } ?: to
    val found = mutableListOf<Occurrence>()
    var step = firstStep(from.minusDays(length), rule)
    while (true) {
        val day = dayOfStep(step, rule)
        step++
        // A month without a 31st, or a year without a 29 February, is passed over.
        if (day == null) continue
        if (day > last) break
        if (day.plusDays(length) < from || day in skipped) continue
        found += Occurrence(on(day))
    }
    return found
}

/** A step close before [from], so that an event from years ago is not walked day by day. */
private fun CalendarEvent.firstStep(from: LocalDate, rule: Repeat): Long {
    if (from <= firstDay) return 0
    val every = rule.every.coerceAtLeast(1).toLong()
    val passed = when (rule.unit) {
        RepeatUnit.Daily, RepeatUnit.Weekdays -> ChronoUnit.DAYS.between(firstDay, from)
        RepeatUnit.Weekly -> ChronoUnit.WEEKS.between(firstDay, from)
        RepeatUnit.Monthly -> ChronoUnit.MONTHS.between(firstDay, from)
        RepeatUnit.Yearly -> ChronoUnit.YEARS.between(firstDay, from)
    }
    return (passed / (if (rule.unit == RepeatUnit.Weekdays) 1 else every) - 1).coerceAtLeast(0)
}

private fun CalendarEvent.dayOfStep(step: Long, rule: Repeat): LocalDate? {
    val by = step * rule.every.coerceAtLeast(1)
    return when (rule.unit) {
        RepeatUnit.Daily -> firstDay.plusDays(by)
        RepeatUnit.Weekdays -> firstDay.plusDays(step).takeIf { it.dayOfWeek.value <= 5 }
        RepeatUnit.Weekly -> firstDay.plusWeeks(by)
        RepeatUnit.Monthly -> firstDay.plusMonths(by).takeIf { it.dayOfMonth == firstDay.dayOfMonth }
        RepeatUnit.Yearly -> firstDay.plusYears(by).takeIf { it.dayOfMonth == firstDay.dayOfMonth }
    }
}

/** What stands on [day], also what began on a day before it. */
fun List<Occurrence>.on(day: LocalDate): List<Occurrence> = filter { day >= it.event.firstDay && day <= it.event.lastDay }

/** The other events at the same time as [event], on its first day. Whole days never clash. */
fun clashesWith(event: CalendarEvent, others: List<CalendarEvent>): List<CalendarEvent> {
    if (event.allDay) return emptyList()
    return occurrencesOf(others.filter { it.id != event.id && !it.allDay }, event.firstDay, event.lastDay)
        .map { it.event }
        .filter { it.start < event.end && it.end > event.start }
}

/** The stretches of [day] between [from] and [to] with nothing in them, of at least [minutes]. */
fun freeTimes(events: List<CalendarEvent>, day: LocalDate, from: LocalTime, to: LocalTime, minutes: Long): List<Pair<LocalDateTime, LocalDateTime>> {
    val close = day.atTime(to)
    val free = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
    var at = day.atTime(from)
    occurrencesOf(events, day, day).map { it.event }.filter { !it.allDay }.sortedBy { it.start }.forEach { busy ->
        if (busy.start > at) free += at to minOf(busy.start, close)
        if (busy.end > at) at = busy.end
    }
    if (at < close) free += at to close
    return free.filter { ChronoUnit.MINUTES.between(it.first, it.second) >= minutes.coerceAtLeast(1) }
}

// ---------------------------------------------------------------- as it is kept

fun CalendarEvent.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("title", title)
    .put("start", start.toString())
    .put("end", end.toString())
    .put("allDay", allDay)
    .put("category", category)
    .put("location", location)
    .put("notes", notes)
    .put("holiday", holiday)
    .put("reminders", JSONArray(reminders))
    .also { json ->
        pageId?.let { json.put("pageId", it) }
        repeat?.let {
            json.put("repeat", it.unit.key).put("every", it.every)
            it.until?.let { until -> json.put("until", until.toString()) }
        }
        if (skipped.isNotEmpty()) json.put("skipped", JSONArray(skipped.map { it.toString() }))
    }

/** Null for a record that no longer says when it is; the rest of the calendar is still read. */
fun calendarEventFrom(json: JSONObject): CalendarEvent? = runCatching {
    val start = LocalDateTime.parse(json.getString("start"))
    CalendarEvent(
        id = json.getString("id"),
        title = json.optString("title"),
        start = start,
        end = maxOf(LocalDateTime.parse(json.getString("end")), start),
        allDay = json.optBoolean("allDay"),
        repeat = RepeatUnit.of(json.optString("repeat"))?.let { unit ->
            Repeat(unit, json.optInt("every", 1).coerceAtLeast(1), json.optString("until").takeIf { it.isNotBlank() }?.let(LocalDate::parse))
        },
        skipped = json.optJSONArray("skipped").strings().map(LocalDate::parse).toSet(),
        reminders = json.optJSONArray("reminders").let { list -> (0 until (list?.length() ?: 0)).map { list!!.getInt(it) } },
        category = json.optString("category").ifBlank { CalendarEvent.DEFAULT_CATEGORY },
        location = json.optString("location"),
        notes = json.optString("notes"),
        pageId = json.optString("pageId").takeIf { it.isNotBlank() },
        holiday = json.optBoolean("holiday"),
    )
}.getOrNull()

private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }
