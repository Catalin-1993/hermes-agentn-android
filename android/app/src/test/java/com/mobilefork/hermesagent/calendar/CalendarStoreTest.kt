package com.mobilefork.hermesagent.calendar

import java.io.File
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CalendarStoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val file = File(context.filesDir, "hermes_calendar.json")
    private val older = File(context.filesDir, "hermes_calendar_events.json")
    private val event = CalendarEvent.allDay("Vacation", LocalDate.of(2027, 3, 4))

    @Before
    fun startEmpty() {
        file.delete(); older.delete()
    }

    @Test
    fun aDamagedFileIsKeptAsideAndNotWrittenOver() {
        val torn = "{\"version\":1,\"events\":[{\"id\":\"e-1\",\"ti"
        file.writeText(torn)
        assertEquals(emptyList<CalendarEvent>(), CalendarStore.load(context))
        CalendarStore.save(context, listOf(event))
        assertEquals(torn, File(context.filesDir, "hermes_calendar.json.damaged").readText())
        assertEquals(listOf(event), CalendarStore.load(context))
    }

    @Test
    fun oneDamagedEventHarmsOnlyItself() {
        CalendarStore.save(context, listOf(event))
        val events = JSONObject(file.readText()).getJSONArray("events").put("not an event").put(JSONObject().put("id", "x"))
        file.writeText(JSONObject().put("version", 1).put("events", JSONArray(events.toString())).toString())
        assertEquals(listOf("Vacation"), CalendarStore.load(context).map { it.title }.filter { it.isNotBlank() })
        assertTrue(file.isFile)
    }

    @Test
    fun theOlderCalendarComesOverOnceAndItsFileStays() {
        older.writeText(
            """[{"id":"evt_9","title":"Doctor","time":"09:30 - 10:15","dateString":"2026-11-20","startHour":9,"category":"Personal","location":"Online","description":"papers"},
                {"id":"evt_10","title":"Holiday","time":"Toată ziua","dateString":"2026-12-24","startHour":0,"category":"Holiday","location":"Cluj"},
                {"id":"evt_11","title":"No day","time":"","dateString":"","startHour":0}]""",
        )
        val events = CalendarStore.load(context)
        assertEquals(listOf("Doctor", "Holiday"), events.map { it.title })
        assertEquals("2026-11-20T09:30" to "2026-11-20T10:15", events[0].start.toString() to events[0].end.toString())
        assertEquals("a place nobody gave is no place", "", events[0].location)
        assertEquals("papers", events[0].notes)
        assertTrue(events[1].allDay)
        CalendarStore.save(context, events.take(1))
        assertEquals(1, CalendarStore.load(context).size)
        assertTrue(older.isFile)
    }

    @Test
    fun aNewPhoneStartsWithAnEmptyCalendar() {
        assertEquals(0, CalendarStore.load(context).size)
    }
}
