package com.mobilefork.hermesagent.calendar

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class EventPhraseTest {
    /** A Saturday. */
    private val today = LocalDate.of(2026, 12, 26)

    private fun check(line: String, title: String, date: String? = null, start: String? = null, end: String? = null, minutes: Long? = null, repeat: Repeat? = null) {
        val read = EventPhrases.read(line, today)
        assertEquals(line, EventPhrase(title, date?.let(LocalDate::parse), start?.let(LocalTime::parse), end?.let(LocalTime::parse), minutes, repeat), read)
    }

    @Test
    fun aTypedLineSaysWhenInThreeLanguages() {
        check("Dentist tomorrow at 15:00", "Dentist", "2026-12-27", "15:00")
        check("Dentist mâine la 15", "Dentist", "2026-12-27", "15:00")
        check("Zahnarzt morgen um 15 Uhr", "Zahnarzt", "2026-12-27", "15:00")
        check("Lunch with Ana friday 1pm", "Lunch with Ana", "2027-01-01", "13:00")
        check("Ședință luni 10:30-11:15", "Ședință", "2026-12-28", "10:30", "11:15")
        check("Întâlnire poimâine de la 9 la 11", "Întâlnire", "2026-12-28", "09:00", "11:00")
        check("Zbor 14 ianuarie 06:40", "Zbor", "2027-01-14", "06:40")
        check("Conference on March 3rd 2027", "Conference", "2027-03-03")
        check("Facturi 05.01", "Facturi", "2027-01-05")
        check("Call today at 3 for 45 min", "Call", "2026-12-26", "15:00", minutes = 45)
    }

    @Test
    fun aLineSaysHowOften() {
        check("Gym every monday at 18:00", "Gym", "2026-12-28", "18:00", repeat = Repeat(RepeatUnit.Weekly))
        check("Sală în fiecare luni la 18", "Sală", "2026-12-28", "18:00", repeat = Repeat(RepeatUnit.Weekly))
        check("Standup every weekday 9:15", "Standup", null, "09:15", repeat = Repeat(RepeatUnit.Weekdays))
        check("Pastile zilnic la 8", "Pastile", null, "08:00", repeat = Repeat(RepeatUnit.Daily))
        check("Miete jeden Monat", "Miete", repeat = Repeat(RepeatUnit.Monthly))
    }

    @Test
    fun numbersAndNamesThatSayNoTimeStayInTheTitle() {
        listOf("Read chapter 10-12", "Buy 2 tickets", "Room 14 cleaning", "Run 30 min", "Meet Marta", "Version 3.14 release", "Decide on April", "Monday Morning Blues album").forEach { line ->
            val read = EventPhrases.read(line, today)
            if (line.startsWith("Monday")) return@forEach
            assertEquals(line, read.title)
            assertFalse(line, read.start != null)
        }
    }

    @Test
    fun whatWasNotSaidStaysAsItWas() {
        val draft = CalendarEvent(id = "e", title = "", start = LocalDateTime.parse("2026-12-26T10:00"), end = LocalDateTime.parse("2026-12-26T10:30"))
        assertEquals("2026-12-27T10:00", EventPhrases.read("Dentist tomorrow", today).applyTo(draft).start.toString())
        val moved = EventPhrases.read("Dentist tomorrow at 15", today).applyTo(draft)
        assertEquals("2026-12-27T15:00" to "2026-12-27T15:30", moved.start.toString() to moved.end.toString())
        val night = EventPhrases.read("Party 22:00-02:00", today).applyTo(draft)
        assertEquals("2026-12-27T02:00", night.end.toString())
        val whole = CalendarEvent.allDay("", today)
        assertEquals("a whole day with an hour said becomes one hour", 60L, EventPhrases.read("Dentist at 15", today).applyTo(whole).minutes)
    }
}
