package com.mobilefork.hermesagent.calendar

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** The calendar file every other calendar reads and writes (.ics). */
object CalendarIcs {
    private val DAY = DateTimeFormatter.BASIC_ISO_DATE
    private val TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    fun write(events: List<CalendarEvent>, zone: ZoneId = ZoneId.systemDefault()): String = buildString {
        fun line(text: String) { append(fold(text)).append("\r\n") }
        line("BEGIN:VCALENDAR")
        line("VERSION:2.0")
        line("PRODID:-//Hermes Agent//Calendar//EN")
        events.forEach { event ->
            line("BEGIN:VEVENT")
            line("UID:${event.id}@hermes-agent")
            line("DTSTAMP:" + TIME.format(LocalDateTime.now(ZoneOffset.UTC)) + "Z")
            if (event.allDay) {
                line("DTSTART;VALUE=DATE:" + DAY.format(event.firstDay))
                // Its end is the first day it no longer stands on.
                line("DTEND;VALUE=DATE:" + DAY.format(event.lastDay.plusDays(1)))
            } else if (event.repeat != null) {
                // A repeating hour stays the same through summer time, so it is written with its zone.
                line("DTSTART;TZID=${zone.id}:" + TIME.format(event.start))
                line("DTEND;TZID=${zone.id}:" + TIME.format(event.end))
            } else {
                line("DTSTART:" + utc(event.start, zone))
                line("DTEND:" + utc(event.end, zone))
            }
            line("SUMMARY:" + escape(event.title))
            if (event.location.isNotBlank()) line("LOCATION:" + escape(event.location))
            if (event.notes.isNotBlank()) line("DESCRIPTION:" + escape(event.notes))
            line("CATEGORIES:" + escape(event.category))
            event.repeat?.let { line("RRULE:" + rule(it, event, zone)) }
            event.skipped.sorted().forEach { day ->
                line(if (event.allDay) "EXDATE;VALUE=DATE:" + DAY.format(day) else "EXDATE;TZID=${zone.id}:" + TIME.format(day.atTime(event.start.toLocalTime())))
            }
            event.reminders.forEach { before ->
                line("BEGIN:VALARM")
                line("ACTION:DISPLAY")
                line("DESCRIPTION:" + escape(event.title))
                line("TRIGGER:-PT${before}M")
                line("END:VALARM")
            }
            line("END:VEVENT")
        }
        line("END:VCALENDAR")
    }

    /** The events of a calendar file; one that cannot be read is left out. */
    fun read(text: String, zone: ZoneId = ZoneId.systemDefault()): List<CalendarEvent> {
        val lines = text.replace("\r\n", "\n").replace(Regex("\n[ \t]"), "").split('\n')
        val events = mutableListOf<CalendarEvent>()
        var fields: MutableList<Field>? = null
        var alarm = false
        lines.forEach { raw ->
            when (raw.trim().uppercase()) {
                "BEGIN:VEVENT" -> fields = mutableListOf()
                "END:VEVENT" -> {
                    fields?.let { runCatching { eventOf(it, zone) }.getOrNull() }?.let(events::add)
                    fields = null
                }
                "BEGIN:VALARM" -> alarm = true
                "END:VALARM" -> alarm = false
                else -> fieldOf(raw)?.let { if (!alarm || it.name == "TRIGGER") fields?.add(it) }
            }
        }
        return events
    }

    private class Field(val name: String, val params: Map<String, String>, val value: String)

    private fun fieldOf(line: String): Field? {
        val colon = line.indexOf(':').takeIf { it > 0 } ?: return null
        val head = line.substring(0, colon).split(';')
        val params = head.drop(1).associate { it.substringBefore('=').uppercase() to it.substringAfter('=', "").trim('"') }
        return Field(head.first().uppercase(), params, line.substring(colon + 1))
    }

    private fun eventOf(fields: List<Field>, zone: ZoneId): CalendarEvent? {
        fun first(name: String) = fields.firstOrNull { it.name == name }
        fun words(name: String) = first(name)?.value?.let(::unescape)?.trim().orEmpty()
        val from = first("DTSTART") ?: return null
        val whole = from.params["VALUE"] == "DATE" || from.value.length == 8
        val start = momentOf(from, zone) ?: return null
        val until = first("DTEND")?.let { momentOf(it, zone) }
            ?: first("DURATION")?.let { runCatching { start.plus(java.time.Duration.parse(it.value)) }.getOrNull() }
        val end = when {
            whole -> until?.minusDays(1)?.takeIf { it > start } ?: start
            else -> until?.takeIf { it > start } ?: start.plusHours(1)
        }
        return CalendarEvent(
            title = words("SUMMARY").ifBlank { return null },
            start = start,
            end = end,
            allDay = whole,
            repeat = first("RRULE")?.let { ruleOf(it.value, start, zone) },
            skipped = fields.filter { it.name == "EXDATE" }.flatMap { field -> field.value.split(',').mapNotNull { momentOf(Field(field.name, field.params, it), zone)?.toLocalDate() } }.toSet(),
            reminders = fields.filter { it.name == "TRIGGER" }.mapNotNull { minutesBefore(it.value) }.distinct().sorted(),
            category = words("CATEGORIES").substringBefore(',').ifBlank { CalendarEvent.DEFAULT_CATEGORY },
            location = words("LOCATION"),
            notes = words("DESCRIPTION"),
        )
    }

    private fun momentOf(field: Field, zone: ZoneId): LocalDateTime? = runCatching {
        val value = field.value.trim()
        when {
            value.length == 8 -> LocalDate.parse(value, DAY).atStartOfDay()
            value.endsWith("Z") -> LocalDateTime.parse(value.dropLast(1), TIME).atOffset(ZoneOffset.UTC).atZoneSameInstant(zone).toLocalDateTime()
            else -> {
                val written = LocalDateTime.parse(value, TIME)
                val from = field.params["TZID"]?.let { runCatching { ZoneId.of(it) }.getOrNull() }
                if (from == null) written else ZonedDateTime.of(written, from).withZoneSameInstant(zone).toLocalDateTime()
            }
        }
    }.getOrNull()

    private fun rule(repeat: Repeat, event: CalendarEvent, zone: ZoneId): String = buildList {
        add("FREQ=" + when (repeat.unit) {
            RepeatUnit.Daily -> "DAILY"
            RepeatUnit.Weekdays, RepeatUnit.Weekly -> "WEEKLY"
            RepeatUnit.Monthly -> "MONTHLY"
            RepeatUnit.Yearly -> "YEARLY"
        })
        if (repeat.every > 1) add("INTERVAL=${repeat.every}")
        if (repeat.unit == RepeatUnit.Weekdays) add("BYDAY=MO,TU,WE,TH,FR")
        repeat.until?.let { add("UNTIL=" + if (event.allDay) DAY.format(it) else utc(it.atTime(23, 59, 59), zone)) }
    }.joinToString(";")

    /** The repetitions this calendar knows; a rarer rule brings the event in once, on its first day. */
    private fun ruleOf(value: String, start: LocalDateTime, zone: ZoneId): Repeat? {
        val parts = value.split(';').associate { it.substringBefore('=').uppercase() to it.substringAfter('=', "").uppercase() }
        val every = parts["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val days = parts["BYDAY"]?.split(',')?.toSet().orEmpty()
        val unit = when (parts["FREQ"]) {
            "DAILY" -> RepeatUnit.Daily
            "WEEKLY" -> when {
                days.size <= 1 -> RepeatUnit.Weekly
                days == setOf("MO", "TU", "WE", "TH", "FR") && every == 1 -> RepeatUnit.Weekdays
                else -> return null
            }
            "MONTHLY" -> if (days.isEmpty()) RepeatUnit.Monthly else return null
            "YEARLY" -> RepeatUnit.Yearly
            else -> return null
        }
        val until = parts["UNTIL"]?.let { momentOf(Field("UNTIL", emptyMap(), it), zone)?.toLocalDate() }
            ?: parts["COUNT"]?.toLongOrNull()?.takeIf { it > 0 }?.let { count ->
                val event = CalendarEvent(title = "", start = start, end = start, repeat = Repeat(unit, every))
                var last = event.firstDay
                var step = 0L
                // The day of the last time, found the same way the calendar walks them.
                event.occurrences(event.firstDay, event.firstDay.plusYears(50)).forEach { if (step++ < count) last = it.day }
                last
            }
        return Repeat(unit, every, until)
    }

    private fun minutesBefore(value: String): Int? = runCatching {
        if (!value.startsWith("-")) return@runCatching if (value.contains("PT0") || value == "P0D") 0 else null
        java.time.Duration.parse(value.removePrefix("-")).toMinutes().toInt()
    }.getOrNull()

    private fun utc(moment: LocalDateTime, zone: ZoneId): String =
        TIME.format(moment.atZone(zone).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime()) + "Z"

    private fun escape(text: String) = text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\\n").replace("\n", "\\n")

    private fun unescape(text: String) = Regex("\\\\(.)").replace(text) { if (it.groupValues[1].lowercase() == "n") "\n" else it.groupValues[1] }

    /** A line of a calendar file is at most 75 bytes; what is longer goes on after a space. */
    private fun fold(line: String): String {
        if (line.toByteArray().size <= 75) return line
        val out = StringBuilder()
        var bytes = 0
        var at = 0
        while (at < line.length) {
            val code = line.codePointAt(at)
            val piece = String(Character.toChars(code))
            val size = piece.toByteArray().size
            if (bytes + size > 73) { out.append("\r\n "); bytes = 1 }
            out.append(piece)
            bytes += size
            at += piece.length
        }
        return out.toString()
    }
}
