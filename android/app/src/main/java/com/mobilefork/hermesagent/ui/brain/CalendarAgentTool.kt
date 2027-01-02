package com.mobilefork.hermesagent.ui.brain

import android.content.Context
import com.mobilefork.hermesagent.calendar.CalendarChange
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.calendar.EventReminders
import com.mobilefork.hermesagent.calendar.PhoneCalendar
import com.mobilefork.hermesagent.calendar.Reach
import com.mobilefork.hermesagent.calendar.Repeat
import com.mobilefork.hermesagent.calendar.RepeatUnit
import com.mobilefork.hermesagent.calendar.changeOf
import com.mobilefork.hermesagent.calendar.clashesWith
import com.mobilefork.hermesagent.calendar.freeTimes
import com.mobilefork.hermesagent.calendar.occurrences
import com.mobilefork.hermesagent.calendar.occurrencesOf
import com.mobilefork.hermesagent.calendar.removalOf
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import org.json.JSONArray
import org.json.JSONObject

/** The person's calendar, as the agent reads and changes it. */
internal class CalendarAgentTool(private val context: Context) {

    fun run(args: JSONObject): JSONObject = toolAnswer {
        when (val action = args.text("action").lowercase()) {
            "list", "search" -> list(args)
            "free" -> free(args)
            "create" -> create(args)
            "update" -> update(args)
            "delete" -> delete(args)
            else -> toolError("Unknown action '$action'. Use list, free, create, update or delete.")
        }
    }

    /** Whether a change can be made at all, looked at before the person is asked; see [LibraryAgentTool.check]. */
    fun check(args: JSONObject): JSONObject = toolAnswer {
        val saved = BrainDataStore.calendar(context)
        when (args.text("action").lowercase()) {
            "create" -> newEvent(args).let { JSONObject() }
            "update" -> {
                val event = find(saved, args)
                val day = dayOf(event, args)
                val next = updated(event, day, args)
                changeOf(event, day, next, reachOf(args))
                if (next == event.on(day)) nothingToChange() else JSONObject()
            }
            "delete" -> find(saved, args).let { removalOf(it, dayOf(it, args), reachOf(args)) }.let { JSONObject() }
            else -> JSONObject()
        }
    }

    private fun list(args: JSONObject): JSONObject {
        val date = args.day("date")
        val from = args.day("from") ?: date
        val to = args.day("to") ?: date
        val query = args.text("query")
        val limit = args.optInt("limit", DEFAULT_LIMIT).coerceIn(1, MAX_LIMIT)
        val saved = BrainDataStore.calendar(context)
        val found = if (from == null && to == null) {
            // Without days asked, each event once, with how it repeats.
            saved.sortedWith(compareBy({ it.firstDay }, { !it.allDay }, { it.start }))
        } else {
            val first = from ?: LocalDate.now().coerceAtMost(to!!)
            val last = to ?: first.plusYears(1)
            if (last < first) toolError("'to' is before 'from'.")
            occurrencesOf(saved + PhoneCalendar.read(context, first, last), first, last).map { it.event }
        }.filter { query.isEmpty() || it.matches(query) }
        return JSONObject().put("count", found.size).put("events", JSONArray(found.take(limit).map(::json)))
    }

    /** When there is room on a day, or on each day from one to another. */
    private fun free(args: JSONObject): JSONObject {
        val first = args.day("from") ?: args.day("date") ?: LocalDate.now()
        val last = args.day("to") ?: first
        if (last < first) toolError("'to' is before 'from'.")
        if (ChronoUnit.DAYS.between(first, last) > MAX_FREE_DAYS) toolError("Ask for at most ${MAX_FREE_DAYS + 1} days at a time.")
        val opens = args.clock("start_time") ?: LocalTime.of(9, 0)
        val closes = args.clock("end_time") ?: LocalTime.of(18, 0)
        if (closes <= opens) toolError("end_time has to be after start_time.")
        val minutes = args.optInt("minutes", 30).coerceIn(1, 24 * 60)
        val events = BrainDataStore.calendar(context) + PhoneCalendar.read(context, first, last)
        val now = LocalDateTime.now()
        val slots = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.flatMap { day ->
            freeTimes(events, day, opens, closes, minutes.toLong())
                // What is already past is free no more.
                .map { (from, to) -> maxOf(from, now.truncatedTo(ChronoUnit.MINUTES)) to to }
                .filter { (from, to) -> ChronoUnit.MINUTES.between(from, to) >= minutes }
        }.map { (from, to) ->
            JSONObject().put("date", from.toLocalDate().toString()).put("start_time", clockText(from)).put("end_time", clockText(to))
        }.toList()
        return JSONObject().put("count", slots.size).put("minutes", minutes).put("free", JSONArray(slots))
    }

    private fun newEvent(args: JSONObject): CalendarEvent {
        val title = args.text("title").ifEmpty { toolError("A title is required to create an event.") }
        val day = args.day("date") ?: toolError("A date (YYYY-MM-DD) is required to create an event.")
        val base = CalendarEvent.allDay(title, day)
        return filled(withTimes(base, args), args).let {
            // What was not said is as the person's own new events are.
            if (args.has("reminders") || it.allDay) it else it.copy(reminders = EventReminders.usual(context))
        }
    }

    private fun create(args: JSONObject): JSONObject {
        val event = newEvent(args)
        BrainDataStore.withCalendar(context) { it.add(event) }
        return json(event).put("created", true).also { addClashes(it, event) }
    }

    private fun update(args: JSONObject): JSONObject {
        val changed = BrainDataStore.withCalendar(context) { list ->
            val saved = find(list, args)
            val day = dayOf(saved, args)
            val change = changeOf(saved, day, updated(saved, day, args), reachOf(args))
            change.applyTo(list)
            // The last one put in is the one that was changed; before it stands what remains of the row.
            change.into.last()
        }
        return json(changed).put("updated", true).also { addClashes(it, changed) }
    }

    private fun updated(saved: CalendarEvent, day: LocalDate, args: JSONObject): CalendarEvent {
        var next = saved.on(day)
        if (args.has("title")) next = next.copy(title = args.text("title").ifEmpty { toolError("The title cannot be empty.") })
        args.day("date")?.let { next = next.on(it) }
        return filled(withTimes(next, args), args)
    }

    private fun delete(args: JSONObject): JSONObject {
        val saved = BrainDataStore.withCalendar(context) { list ->
            val event = find(list, args)
            val change: CalendarChange = removalOf(event, dayOf(event, args), reachOf(args))
            change.applyTo(list)
            event
        }
        return JSONObject().put("deleted", 1).put("id", saved.id)
    }

    private fun find(list: List<CalendarEvent>, args: JSONObject): CalendarEvent {
        val id = args.text("id").ifEmpty { toolError("The event's id (from a list) is required.") }
        return list.firstOrNull { it.id == id } ?: toolError(
            if (id.startsWith("phone-")) "That event is in the phone's own calendar and can only be read here." else "No event has the id '$id'.",
        )
    }

    /** Which day of a repeating event is meant: the one said, else its first. */
    private fun dayOf(event: CalendarEvent, args: JSONObject): LocalDate {
        val day = args.day("on_date") ?: return event.firstDay
        if (event.repeat == null) return event.firstDay
        if (event.occurrences(day, day).none { it.day == day }) toolError("'${event.title}' does not happen on $day.")
        return day
    }

    private fun reachOf(args: JSONObject): Reach = when (val scope = args.text("scope").lowercase()) {
        "", "all" -> if (scope.isEmpty() && args.has("on_date")) Reach.ThisDay else Reach.Every
        "this" -> Reach.ThisDay
        "following" -> Reach.FromHere
        else -> toolError("Unknown scope '$scope'. Use this, following or all.")
    }

    private fun withTimes(event: CalendarEvent, args: JSONObject): CalendarEvent {
        val from = args.clock("start_time")
        val until = args.clock("end_time")
        val lastDay = args.day("end_date")
        if (lastDay != null && lastDay < event.firstDay) toolError("end_date is before the event's first day.")
        val whole = args.optBoolean("all_day", if (from != null) false else event.allDay || (args.has("start_time") && args.text("start_time").isEmpty()))
        if (whole) {
            val last = lastDay ?: event.lastDay
            return event.copy(start = event.firstDay.atStartOfDay(), end = maxOf(last, event.firstDay).atStartOfDay(), allDay = true)
        }
        if (from == null && event.allDay) toolError("Give a start_time (HH:MM), or all_day true.")
        val start = if (from != null) event.firstDay.atTime(from) else event.start
        val end = when {
            until != null -> (lastDay ?: event.firstDay).atTime(until).let { if (lastDay == null && it <= start) it.plusDays(1) else it }
            lastDay != null -> lastDay.atTime(event.end.toLocalTime())
            event.allDay -> start.plusHours(1)
            else -> start.plusMinutes(event.minutes)
        }
        if (end < start) toolError("The event ends before it starts.")
        return event.copy(start = start, end = end, allDay = false)
    }

    private fun filled(event: CalendarEvent, args: JSONObject): CalendarEvent {
        var next = event
        if (args.has("location")) next = next.copy(location = args.text("location"))
        if (args.has("description")) next = next.copy(notes = args.text("description"))
        if (args.has("category")) next = next.copy(category = args.text("category").ifEmpty { CalendarEvent.DEFAULT_CATEGORY })
        if (args.has("page_id")) next = next.copy(pageId = args.text("page_id").takeIf { it.isNotEmpty() }?.also(::requirePage))
        if (args.has("reminders")) next = next.copy(
            reminders = args.words("reminders").map { it.toIntOrNull()?.takeIf { minutes -> minutes in 0..MAX_REMINDER } ?: toolError("'$it' is not a number of minutes before the event.") }.distinct().sorted(),
        )
        if (args.has("repeat") || args.has("repeat_every") || args.has("repeat_until")) next = next.copy(repeat = repeatOf(next.repeat, args))
        return next
    }

    private fun repeatOf(saved: Repeat?, args: JSONObject): Repeat? {
        val said = args.text("repeat").lowercase()
        if (args.has("repeat") && (said.isEmpty() || said == "none")) return null
        val unit = if (said.isEmpty()) saved?.unit ?: toolError("Say how it repeats: daily, weekdays, weekly, monthly or yearly.")
        else RepeatUnit.of(said) ?: toolError("Unknown repeat '$said'. Use none, daily, weekdays, weekly, monthly or yearly.")
        return Repeat(
            unit = unit,
            every = if (args.has("repeat_every")) args.optInt("repeat_every", 1).coerceIn(1, 99) else saved?.every ?: 1,
            until = if (args.has("repeat_until")) args.day("repeat_until") else saved?.until,
        )
    }

    private fun requirePage(id: String) {
        if (BrainDataStore.library(context).none { it.id == id }) toolError("No library page has the id '$id'.")
    }

    private fun addClashes(answer: JSONObject, event: CalendarEvent) {
        val others = BrainDataStore.calendar(context) + PhoneCalendar.read(context, event.firstDay, event.lastDay)
        val clashes = clashesWith(event, others)
        if (clashes.isNotEmpty()) answer.put("same_time_as", JSONArray(clashes.map { "${it.title}, ${it.clock()}" }))
    }

    private fun json(event: CalendarEvent): JSONObject = JSONObject()
        .put("id", event.id)
        .put("title", event.title)
        .put("date", event.firstDay.toString())
        .put("time", event.clock())
        .put("all_day", event.allDay)
        .put("category", event.category)
        .put("location", event.location)
        .put("description", event.notes)
        .put("holiday", event.holiday)
        .also { json ->
            if (event.lastDay != event.firstDay) json.put("end_date", event.lastDay.toString())
            event.repeat?.let {
                json.put("repeat", it.unit.key)
                if (it.every > 1) json.put("repeat_every", it.every)
                it.until?.let { until -> json.put("repeat_until", until.toString()) }
            }
            if (event.reminders.isNotEmpty()) json.put("reminders", JSONArray(event.reminders))
            event.pageId?.let { json.put("page_id", it) }
            if (event.fromPhone) json.put("read_only", true)
        }

    private fun clockText(at: LocalDateTime) = "%02d:%02d".format(java.util.Locale.ROOT, at.hour, at.minute)

    private companion object {
        const val DEFAULT_LIMIT = 50
        const val MAX_LIMIT = 200
        const val MAX_FREE_DAYS = 30L
        const val MAX_REMINDER = 60 * 24 * 60
    }
}
