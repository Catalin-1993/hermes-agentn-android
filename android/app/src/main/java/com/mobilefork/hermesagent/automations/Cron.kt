package com.mobilefork.hermesagent.automations

import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Five-field cron lines (minute hour day month weekday, 0 and 7 are Sunday) and the routine's three forms of time. */
object Cron {
    private val interval = Regex("^every\\s+([1-9]\\d*)\\s*(m|h|d|minutes?|hours?|days?|mins?)$", RegexOption.IGNORE_CASE)
    private val clock = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}$")
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val days = listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat")

    private class Line(val minutes: Set<Int>, val hours: Set<Int>, val days: Set<Int>, val months: Set<Int>, val weekdays: Set<Int>, val anyDay: Boolean, val anyWeekday: Boolean) {
        fun matchesDate(at: ZonedDateTime): Boolean {
            if (at.monthValue !in months) return false
            val day = at.dayOfMonth in days
            val weekday = at.dayOfWeek.value % 7 in weekdays
            // As cron reads it: when both day fields are given, either one is enough.
            return if (anyDay || anyWeekday) day && weekday else day || weekday
        }
    }

    private fun field(text: String, range: IntRange, names: List<String> = emptyList(), first: Int = 0): Set<Int>? {
        fun value(raw: String): Int? = names.indexOf(raw.lowercase()).takeIf { it >= 0 }?.plus(first) ?: raw.toIntOrNull()
        val found = mutableSetOf<Int>()
        for (part in text.split(',')) {
            val pieces = part.split('/')
            if (pieces.size > 2) return null
            val step = if (pieces.size == 2) pieces[1].toIntOrNull()?.takeIf { it > 0 } ?: return null else 1
            val ends = pieces[0].split('-')
            val span = when {
                pieces[0] == "*" -> range
                ends.size == 2 -> (value(ends[0]) ?: return null)..(value(ends[1]) ?: return null)
                ends.size == 1 -> value(ends[0])?.let { if (pieces.size == 2) it..range.last else it..it } ?: return null
                else -> return null
            }
            if (span.isEmpty() || span.first !in range || span.last !in range) return null
            found += span step step
        }
        return found
    }

    private fun parse(expression: String): Line? {
        val parts = expression.trim().split(Regex("\\s+"))
        if (parts.size != 5) return null
        return Line(
            minutes = field(parts[0], 0..59) ?: return null,
            hours = field(parts[1], 0..23) ?: return null,
            days = field(parts[2], 1..31) ?: return null,
            months = field(parts[3], 1..12, months, first = 1) ?: return null,
            weekdays = (field(parts[4], 0..7, days) ?: return null).map { it % 7 }.toSet(),
            anyDay = parts[2].startsWith("*"),
            anyWeekday = parts[4].startsWith("*"),
        )
    }

    /** "cron_missing", "cron_invalid", or null when the line is one that can come round. */
    fun problem(expression: String): String? = when {
        expression.isBlank() -> "cron_missing"
        parse(expression) == null || next(expression, ZonedDateTime.now()) == null -> "cron_invalid"
        else -> null
    }

    /** The first time after [from] the line names, or null when it never does (30 February). */
    fun next(expression: String, from: ZonedDateTime): ZonedDateTime? {
        val line = parse(expression) ?: return null
        var date = from.toLocalDate()
        repeat(366 * 5) {
            val start = date.atStartOfDay(from.zone)
            if (line.matchesDate(start)) {
                for (hour in line.hours.sorted()) for (minute in line.minutes.sorted()) {
                    val local = date.atTime(hour, minute)
                    // In the hour a clock change skips, the run happens at the first moment after it.
                    val at = local.atZone(from.zone)
                    if (at.isAfter(from)) return at
                }
            }
            date = date.plusDays(1)
        }
        return null
    }

    /** The line for a workflow trigger's schedule, whose weekdays count from Monday = 0. */
    fun expression(schedule: Map<String, Any?>): String {
        val (hour, minute) = (schedule["time"] as? String ?: "09:00").split(':').map { it.toInt() }
        val weekday = (schedule["weekday"] as? Number)?.toInt() ?: 0
        return when (schedule["mode"]) {
            "weekdays" -> "$minute $hour * * 1-5"
            "weekly" -> "$minute $hour * * ${(weekday + 1) % 7}"
            "hourly" -> "${(schedule["minute"] as? Number)?.toInt() ?: 0} * * * *"
            "cron" -> (schedule["cron"] as? String).orEmpty()
            else -> "$minute $hour * * *"
        }
    }

    /** A routine's schedule as it is stored ("every 2h", "2026-01-31T09:00" or a cron line), or "" when it is none. */
    fun scheduleText(raw: String): String {
        val text = raw.trim().split(Regex("\\s+")).joinToString(" ")
        interval.matchEntire(text)?.let { return "every ${it.groupValues[1]}${it.groupValues[2].first().lowercase()}" }
        if (clock.matches(text.take(16))) return if (moment(text.take(16)) != null) text.take(16) else ""
        return if (problem(text) == null) text else ""
    }

    private fun moment(text: String): LocalDateTime? = try {
        LocalDateTime.parse(text)
    } catch (_: DateTimeException) {
        null
    }

    fun isOnce(schedule: String): Boolean = clock.matches(schedule)

    fun intervalOf(schedule: String): Pair<Int, Char>? =
        interval.matchEntire(schedule)?.let { (it.groupValues[1].toIntOrNull() ?: return null) to it.groupValues[2].first().lowercaseChar() }

    /** When a routine runs next after [after]; [anchor] is when an interval last began counting. Null: never again. */
    fun nextRoutineRun(schedule: String, after: Long, anchor: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        intervalOf(schedule)?.let { (count, unit) ->
            val length = when (unit) {
                'm' -> Duration.ofMinutes(count.toLong())
                'h' -> Duration.ofHours(count.toLong())
                else -> Duration.ofDays(count.toLong())
            }.toMillis()
            val passed = (after - anchor).coerceAtLeast(0) / length
            return anchor + (passed + 1) * length
        }
        if (isOnce(schedule)) return moment(schedule)?.atZone(zone)?.toInstant()?.toEpochMilli()?.takeIf { it > after }
        return next(schedule, Instant.ofEpochMilli(after).atZone(zone))?.toInstant()?.toEpochMilli()
    }
}
