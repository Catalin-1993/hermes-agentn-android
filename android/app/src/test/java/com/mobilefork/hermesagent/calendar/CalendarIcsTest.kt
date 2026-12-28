package com.mobilefork.hermesagent.calendar

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarIcsTest {
    private val zone = ZoneId.of("Europe/Bucharest")

    @Test
    fun whatIsSharedIsReadBackTheSame() {
        val events = listOf(
            CalendarEvent(id = "a", title = "Doctor; bring, papers \\ ".trim(), start = LocalDateTime.parse("2026-12-28T10:15"), end = LocalDateTime.parse("2026-12-28T11:00"), reminders = listOf(10, 60), location = "Strada Lungă 5, Cluj-Napoca, etajul al doilea, ușa din dreapta, sună la interfon", notes = "one\ntwo"),
            CalendarEvent.allDay("Lisbon", LocalDate.parse("2026-12-30"), LocalDate.parse("2027-01-02")),
            CalendarEvent(id = "c", title = "Gym", start = LocalDateTime.parse("2026-12-01T18:00"), end = LocalDateTime.parse("2026-12-01T19:00"), repeat = Repeat(RepeatUnit.Weekly, 2, LocalDate.parse("2027-06-01")), skipped = setOf(LocalDate.parse("2026-12-15"))),
            CalendarEvent(id = "d", title = "Standup", start = LocalDateTime.parse("2026-12-01T09:00"), end = LocalDateTime.parse("2026-12-01T09:15"), repeat = Repeat(RepeatUnit.Weekdays)),
        )
        val text = CalendarIcs.write(events, zone)
        assertTrue("no line is longer than calendars accept", text.split("\r\n").all { it.toByteArray().size <= 75 })
        val read = CalendarIcs.read(text, zone)
        assertEquals(events.map { it.copy(id = "") }, read.map { it.copy(id = "") })
    }

    @Test
    fun aFileFromAnotherCalendarIsUnderstood() {
        val text = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            DTSTART;TZID=America/New_York:20270104T090000
            DURATION:PT45M
            RRULE:FREQ=DAILY;COUNT=3
            SUMMARY:Call with
              New York
            BEGIN:VALARM
            TRIGGER:-PT15M
            DESCRIPTION:not the event's own words
            END:VALARM
            END:VEVENT
            BEGIN:VEVENT
            DTSTART;VALUE=DATE:20270106
            DTEND;VALUE=DATE:20270107
            SUMMARY:Name day
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:Broken, without a day
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        val read = CalendarIcs.read(text, zone)
        assertEquals(listOf("Call with New York", "Name day"), read.map { it.title })
        val call = read.first()
        assertEquals("2027-01-04T16:00" to "2027-01-04T16:45", call.start.toString() to call.end.toString())
        assertEquals(LocalDate.parse("2027-01-06"), call.repeat?.until)
        assertEquals(listOf(15), call.reminders)
        assertEquals("", call.notes)
        assertTrue(read[1].allDay && read[1].firstDay == read[1].lastDay)
    }

    @Test
    fun aFileThatIsNoCalendarGivesNothing() = assertEquals(0, CalendarIcs.read("hello\nworld").size)
}
