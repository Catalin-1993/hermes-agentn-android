package com.mobilefork.hermesagent.calendar

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarEventTest {
    private fun day(text: String) = LocalDate.parse(text)
    private fun at(text: String) = LocalDateTime.parse(text)
    private fun event(title: String, start: String, end: String, repeat: Repeat? = null, id: String = title) =
        CalendarEvent(id = id, title = title, start = at(start), end = at(end), repeat = repeat)

    private fun CalendarEvent.days(from: String, to: String) = occurrences(day(from), day(to)).map { it.day.toString() }

    @Test
    fun aRepeatingEventStandsOnEachOfItsDaysAndOnlyThere() {
        val gym = event("Gym", "2026-12-01T18:00", "2026-12-01T19:00", Repeat(RepeatUnit.Weekly))
        assertEquals(listOf("2026-12-01", "2026-12-08", "2026-12-15"), gym.days("2026-11-01", "2026-12-20"))
        // Far from its first day it is still found, at the same hours.
        val later = gym.occurrences(day("2031-01-01"), day("2031-01-07")).single()
        assertEquals(LocalTime.of(18, 0), later.event.start.toLocalTime())
        assertEquals(gym.firstDay.dayOfWeek, later.day.dayOfWeek)
        assertEquals(listOf("2026-12-01", "2026-12-15", "2026-12-29"), gym.copy(repeat = Repeat(RepeatUnit.Weekly, 2)).days("2026-12-01", "2026-12-31"))
        assertEquals(listOf("2026-12-01", "2026-12-08"), gym.copy(repeat = Repeat(RepeatUnit.Weekly, until = day("2026-12-14"))).days("2026-12-01", "2026-12-31"))
        assertEquals(listOf("2026-12-01", "2026-12-15"), gym.copy(skipped = setOf(day("2026-12-08"))).days("2026-12-01", "2026-12-20"))
    }

    @Test
    fun aDayThatAMonthDoesNotHaveIsPassedOver() {
        val rent = event("Rent", "2026-01-31T09:00", "2026-01-31T10:00", Repeat(RepeatUnit.Monthly))
        assertEquals(listOf("2026-01-31", "2026-03-31", "2026-05-31"), rent.days("2026-01-01", "2026-06-15"))
        val leap = event("Leap", "2024-02-29T09:00", "2024-02-29T10:00", Repeat(RepeatUnit.Yearly))
        assertEquals(listOf("2024-02-29", "2028-02-29"), leap.days("2024-01-01", "2029-12-31"))
        val work = event("Standup", "2026-12-24T09:00", "2026-12-24T09:15", Repeat(RepeatUnit.Weekdays))
        assertEquals(listOf("2026-12-24", "2026-12-25", "2026-12-28"), work.days("2026-12-24", "2026-12-28"))
    }

    @Test
    fun anEventOverSeveralDaysIsSeenOnAllOfThem() {
        val trip = CalendarEvent.allDay("Lisbon", day("2026-12-28"), day("2027-01-02"))
        assertEquals(1, trip.occurrences(day("2027-01-01"), day("2027-01-01")).size)
        assertEquals(0, trip.occurrences(day("2027-01-03"), day("2027-01-05")).size)
        val party = event("Party", "2026-12-31T21:00", "2027-01-01T00:00")
        assertEquals("an event that ends at midnight does not stand on the next day", day("2026-12-31"), party.lastDay)
        assertEquals(1, listOf(Occurrence(trip)).on(day("2026-12-30")).size)
    }

    @Test
    fun aDayListsWholeDaysFirstAndThenByTheHour() {
        val found = occurrencesOf(
            listOf(event("Late", "2026-12-26T18:00", "2026-12-26T19:00"), event("Early", "2026-12-26T08:00", "2026-12-26T09:00"), CalendarEvent.allDay("Holiday", day("2026-12-26"))),
            day("2026-12-26"), day("2026-12-26"),
        )
        assertEquals(listOf("Holiday", "Early", "Late"), found.map { it.event.title })
    }

    @Test
    fun aChangeToOneDayOfARowLeavesTheOthersAndCanBeTakenBack() {
        val gym = event("Gym", "2026-12-01T18:00", "2026-12-01T19:00", Repeat(RepeatUnit.Weekly), id = "g")
        val moved = gym.on(day("2026-12-08")).copy(start = at("2026-12-09T20:00"), end = at("2026-12-09T21:00"))
        val list = mutableListOf(gym)
        val once = changeOf(gym, day("2026-12-08"), moved, Reach.ThisDay)
        once.applyTo(list)
        assertEquals(listOf("2026-12-01T18:00", "2026-12-09T20:00", "2026-12-15T18:00"), occurrencesOf(list, day("2026-12-01"), day("2026-12-20")).map { it.event.start.toString() })
        once.undone().applyTo(list)
        assertEquals(listOf(gym), list)

        changeOf(gym, day("2026-12-08"), moved, Reach.FromHere).applyTo(list)
        assertEquals(listOf("2026-12-01T18:00", "2026-12-09T20:00", "2026-12-16T20:00"), occurrencesOf(list, day("2026-12-01"), day("2026-12-20")).map { it.event.start.toString() })

        list.clear(); list += gym
        changeOf(gym, day("2026-12-08"), moved, Reach.Every).applyTo(list)
        assertEquals("moving one day by one day moves all of them", listOf("2026-12-02T20:00", "2026-12-09T20:00", "2026-12-16T20:00"), occurrencesOf(list, day("2026-12-01"), day("2026-12-20")).map { it.event.start.toString() })
        assertEquals("g", list.single().id)
    }

    @Test
    fun deletingOneDayFromHereOnOrAllOfThem() {
        val gym = event("Gym", "2026-12-01T18:00", "2026-12-01T19:00", Repeat(RepeatUnit.Weekly))
        fun left(reach: Reach, on: String) = mutableListOf(gym).also { removalOf(gym, day(on), reach).applyTo(it) }.let { occurrencesOf(it, day("2026-12-01"), day("2026-12-20")) }.map { it.day.dayOfMonth }
        assertEquals(listOf(1, 15), left(Reach.ThisDay, "2026-12-08"))
        assertEquals(listOf(1), left(Reach.FromHere, "2026-12-08"))
        assertEquals(emptyList<Int>(), left(Reach.FromHere, "2026-12-01"))
        assertEquals(emptyList<Int>(), left(Reach.Every, "2026-12-08"))
    }

    @Test
    fun freeTimeIsWhatIsLeftBetweenEvents() {
        val events = listOf(event("A", "2026-12-28T09:30", "2026-12-28T10:30"), event("B", "2026-12-28T10:00", "2026-12-28T11:00"), event("C", "2026-12-28T17:30", "2026-12-28T19:00"), CalendarEvent.allDay("Name day", day("2026-12-28")))
        val free = freeTimes(events, day("2026-12-28"), LocalTime.of(9, 0), LocalTime.of(18, 0), 60)
        assertEquals(listOf("11:00-17:30"), free.map { "${it.first.toLocalTime()}-${it.second.toLocalTime()}" })
        assertEquals(2, freeTimes(events, day("2026-12-28"), LocalTime.of(9, 0), LocalTime.of(18, 0), 30).size)
    }

    @Test
    fun eventsAtTheSameHourAreSeenAlsoWhenOneOfThemRepeats() {
        val weekly = event("Team", "2026-12-07T10:00", "2026-12-07T11:00", Repeat(RepeatUnit.Weekly))
        assertEquals(listOf("Team"), clashesWith(event("Doctor", "2026-12-28T10:30", "2026-12-28T11:30"), listOf(weekly)).map { it.title })
        assertTrue(clashesWith(event("Doctor", "2026-12-28T11:00", "2026-12-28T12:00"), listOf(weekly)).isEmpty())
        assertTrue(clashesWith(weekly, listOf(weekly)).isEmpty())
    }

    @Test
    fun everythingAboutAnEventIsKept() {
        val event = CalendarEvent(
            id = "e-1", title = "Naïve \"test\"", start = at("2026-12-28T10:15"), end = at("2026-12-28T11:45"), repeat = Repeat(RepeatUnit.Monthly, 3, day("2028-01-01")),
            skipped = setOf(day("2027-03-28")), reminders = listOf(10, 1440), category = "Personal", location = "Cluj", notes = "line\nline", pageId = "l-1",
        )
        assertEquals(event, calendarEventFrom(org.json.JSONObject(event.toJson().toString())))
        assertNull(calendarEventFrom(org.json.JSONObject().put("id", "x").put("title", "no time")))
    }
}
