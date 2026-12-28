package com.mobilefork.hermesagent.calendar

import android.content.Context
import com.example.data.model.CalendarEventItem
import com.example.data.storage.CalendarStorageManager
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import org.json.JSONArray
import org.json.JSONObject

/**
 * The calendar's file. The first time it is read, the events of the older calendar, which knew only a whole
 * hour and one day, come over; that older file is left as it was.
 */
internal object CalendarStore {
    private const val FILE = "hermes_calendar.json"
    private const val OLD_FILE = "hermes_calendar_events.json"

    /** Reads and writes come from [com.mobilefork.hermesagent.ui.brain.BrainDataStore], one at a time. */
    fun load(context: Context): List<CalendarEvent> {
        val file = File(context.filesDir, FILE)
        if (!file.isFile) return fromOlderCalendar(context)
        // A damaged file is set aside: the next save would write an almost empty calendar over it.
        val list = runCatching { JSONObject(file.readText()).getJSONArray("events") }
            .onFailure { file.renameTo(File(context.filesDir, "$FILE.damaged")) }.getOrNull() ?: return emptyList()
        return (0 until list.length()).mapNotNull { at -> list.optJSONObject(at)?.let { runCatching { calendarEventFrom(it) }.getOrNull() } }
    }

    fun save(context: Context, events: List<CalendarEvent>) =
        replaceFile(File(context.filesDir, FILE), JSONObject().put("version", 1).put("events", JSONArray(events.map { it.toJson() })).toString())

    private fun fromOlderCalendar(context: Context): List<CalendarEvent> {
        // Without a saved file the older calendar answers with an example event, which nobody planned.
        if (!File(context.filesDir, OLD_FILE).isFile) return emptyList()
        return CalendarStorageManager.loadCalendarEvents(context).mapNotNull(::fromOlder)
    }

    internal fun fromOlder(item: CalendarEventItem): CalendarEvent? {
        val day = runCatching { LocalDate.parse(item.dateString) }.getOrNull() ?: return null
        val times = CLOCK.findAll(item.time).mapNotNull { runCatching { LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }.getOrNull() }.toList()
        val base = if (times.isEmpty()) {
            CalendarEvent.allDay(item.title, day)
        } else {
            val start = day.atTime(times.first())
            val end = times.getOrNull(1)?.let(day::atTime)?.takeIf { it > start } ?: start.plusHours(1)
            CalendarEvent(title = item.title, start = start, end = end)
        }
        return base.copy(
            id = item.id.ifBlank { base.id },
            category = item.category.ifBlank { CalendarEvent.DEFAULT_CATEGORY },
            // The older page wrote "Online" where no place was given.
            location = item.location.takeUnless { it == "Online" }.orEmpty(),
            notes = item.description,
            holiday = item.isHoliday,
        )
    }

    private val CLOCK = Regex("(\\d{1,2}):(\\d{2})")
}

/** Writes beside the file and then takes its place, so a phone that dies half way keeps the old one whole. */
internal fun replaceFile(file: File, text: String) {
    file.parentFile?.mkdirs()
    val next = File(file.parentFile, file.name + ".new")
    next.writeText(text)
    if (!next.renameTo(file)) {
        file.writeText(text)
        next.delete()
    }
}
