package com.mobilefork.hermesagent.ui.calendar

import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.calendar.Reach
import com.mobilefork.hermesagent.calendar.Repeat
import com.mobilefork.hermesagent.calendar.RepeatUnit
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Everything the calendar's page says, and how it writes days and hours. */
internal object CalendarWords {
    const val title = "Calendar"
    val views = listOf("Month", "Week", "Day", "Agenda")
    const val search = "Search events"
    const val add = "New event"
    const val create = "Add event"
    const val more = "Calendar options"
    const val close = "Close"
    const val today = "Today"
    const val goTo = "Go to a day"
    const val previous = "Earlier"
    const val next = "Later"
    const val nothing = "Nothing planned"
    const val nothingNote = "Tap to add something"
    const val nothingAhead = "Nothing planned in these days"
    const val nothingFound = "No event matches"
    const val searchHint = "Look for a title, a place or a note"
    const val allDay = "All day"
    const val undo = "Undo"

    const val editTitle = "Edit event"
    const val titleHint = "Dentist tomorrow at 15:00"
    const val starts = "Starts"
    const val ends = "Ends"
    const val repeat = "Repeat"
    const val repeatEnds = "Ends on"
    const val never = "Never"
    const val reminder = "Reminder"
    const val category = "Category"
    const val location = "Place"
    const val notes = "Notes"
    const val save = "Save"
    const val sameTime = "At the same time"
    const val remindersOff = "Notifications are off for Hermes, so the phone will stay silent."
    const val whichOnes = "Change which ones?"
    const val whichGo = "Delete which ones?"
    fun reach(reach: Reach) = when (reach) {
        Reach.ThisDay -> "Only this one"
        Reach.FromHere -> "This one and later ones"
        Reach.Every -> "All of them"
    }

    const val edit = "Edit"
    const val openPage = "Notes page"
    const val addPage = "Add a notes page"
    const val addPageNote = "A page in the Library that stays with this event"
    const val prepare = "Prepare with the agent"
    const val share = "Share"
    const val duplicate = "Duplicate"
    const val delete = "Delete"
    const val openInPhone = "Open in the phone's calendar"
    const val copyHere = "Copy to this calendar"
    fun fromPhone(calendar: String) = if (calendar.isBlank()) "From the phone's calendar" else "From $calendar, on the phone"

    const val added = "Event added"
    const val saved = "Event saved"
    const val deleted = "Event deleted"
    const val copied = "Event copied"
    fun imported(count: Int) = if (count == 1) "1 event added" else "$count events added"
    const val importFailed = "No events could be read from that file"

    const val phoneCalendars = "Phone calendars"
    const val phoneCalendarsNote = "Google, Samsung and work events, shown here and changed there"
    const val weather = "Weather"
    const val weatherShown = "Show the weather"
    const val weatherSearch = "Search a place"
    const val weatherHere = "Where I am"
    const val weatherHereNote = "Follows the phone's location"
    const val off = "Off"
    const val import = "Add from a calendar file"
    const val importNote = "An .ics file from an e-mail or another calendar"
    const val export = "Share the whole calendar"
    const val planDay = "Plan my day"

    const val ask = "Ask"
    const val askTitle = "Ask about your calendar"
    const val askHint = "Move, plan, find time…"

    private val dayLong = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)
    private val dayShort = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val dayShortYear = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
    private val month = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

    fun month(day: LocalDate): String = month.format(day)

    fun day(day: LocalDate, today: LocalDate = LocalDate.now()): String = when (day) {
        today -> "Today, " + DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH).format(day)
        today.plusDays(1) -> "Tomorrow, " + DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH).format(day)
        today.minusDays(1) -> "Yesterday, " + DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH).format(day)
        else -> dayLong.format(day)
    }

    /** The year only where it is not this one. */
    fun shortDay(day: LocalDate, today: LocalDate = LocalDate.now()): String = (if (day.year == today.year) dayShort else dayShortYear).format(day)

    fun week(first: LocalDate): String {
        val last = first.plusDays(6)
        val from = DateTimeFormatter.ofPattern(if (first.month == last.month) "d" else "d MMM", Locale.ENGLISH).format(first)
        return "$from – " + DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).format(last)
    }

    fun clock(time: LocalTime, twentyFour: Boolean): String =
        DateTimeFormatter.ofPattern(if (twentyFour) "HH:mm" else "h:mm a", Locale.ENGLISH).format(time)

    fun hour(hour: Int, twentyFour: Boolean): String =
        if (twentyFour) "%02d:00".format(Locale.ROOT, hour) else DateTimeFormatter.ofPattern("h a", Locale.ENGLISH).format(LocalTime.of(hour, 0))

    /** "15:00 – 16:00", with the days where it lasts longer than one. */
    fun hours(event: CalendarEvent, twentyFour: Boolean): String {
        val several = event.lastDay != event.firstDay
        if (event.allDay) return if (several) "${shortDay(event.firstDay)} – ${shortDay(event.lastDay)}" else allDay
        val from = clock(event.start.toLocalTime(), twentyFour)
        val to = clock(event.end.toLocalTime(), twentyFour)
        return if (several) "${shortDay(event.firstDay)}, $from – ${shortDay(event.lastDay)}, $to" else "$from – $to"
    }

    /** The day and the hours in one line. */
    fun whenLine(event: CalendarEvent, twentyFour: Boolean): String =
        if (event.lastDay != event.firstDay) hours(event, twentyFour) else day(event.firstDay) + " · " + hours(event, twentyFour)

    fun repeat(repeat: Repeat?, withEnd: Boolean = true): String {
        if (repeat == null) return never
        val every = repeat.every
        val text = when (repeat.unit) {
            RepeatUnit.Daily -> if (every == 1) "Every day" else "Every $every days"
            RepeatUnit.Weekdays -> "Every weekday"
            RepeatUnit.Weekly -> if (every == 1) "Every week" else "Every $every weeks"
            RepeatUnit.Monthly -> if (every == 1) "Every month" else "Every $every months"
            RepeatUnit.Yearly -> if (every == 1) "Every year" else "Every $every years"
        }
        return if (withEnd && repeat.until != null) "$text until ${shortDay(repeat.until)}" else text
    }

    fun reminder(minutes: Int): String = when {
        minutes == 0 -> "At the start"
        minutes % (60 * 24 * 7) == 0 -> (minutes / (60 * 24 * 7)).let { if (it == 1) "1 week before" else "$it weeks before" }
        minutes % (60 * 24) == 0 -> (minutes / (60 * 24)).let { if (it == 1) "1 day before" else "$it days before" }
        minutes % 60 == 0 -> (minutes / 60).let { if (it == 1) "1 hour before" else "$it hours before" }
        else -> "$minutes minutes before"
    }

    fun reminders(minutes: List<Int>): String = if (minutes.isEmpty()) none else minutes.joinToString(", ") { reminder(it) }

    const val none = "None"

    /** An event as plain words, for sharing it or telling the agent about it. */
    fun plain(event: CalendarEvent): String = listOf(
        event.title,
        "${event.firstDay}" + (if (event.lastDay != event.firstDay) " – ${event.lastDay}" else "") + if (event.allDay) ", all day" else ", " + event.clock(),
        event.repeat?.let { repeat(it) }.orEmpty(),
        event.location,
        event.notes,
    ).filter { it.isNotBlank() }.joinToString("\n")
}
