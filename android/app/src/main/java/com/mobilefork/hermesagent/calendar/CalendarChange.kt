package com.mobilefork.hermesagent.calendar

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Which times of a repeating event a change is for. */
enum class Reach { ThisDay, FromHere, Every }

/** A change of the calendar as what goes out and what comes in, so that the same change backwards undoes it. */
data class CalendarChange(val out: List<CalendarEvent>, val into: List<CalendarEvent>) {
    fun undone() = CalendarChange(out = into, into = out)

    fun applyTo(events: MutableList<CalendarEvent>) {
        val kept = into.associateBy { it.id }
        events.removeAll { event -> event.id !in kept && out.any { it.id == event.id } }
        into.forEach { event ->
            val at = events.indexOfFirst { it.id == event.id }
            if (at >= 0) events[at] = event else events += event
        }
    }
}

private fun newId() = "e-" + UUID.randomUUID().toString().take(8)

/**
 * [saved] becomes [changed], which was edited on the day [day] it happens. For a repeating event [reach] says
 * for which of its times.
 */
fun changeOf(saved: CalendarEvent, day: LocalDate, changed: CalendarEvent, reach: Reach): CalendarChange {
    if (saved.repeat == null) return CalendarChange(listOf(saved), listOf(changed.copy(id = saved.id)))
    return when (reachFor(saved, day, reach)) {
        Reach.ThisDay -> CalendarChange(
            listOf(saved),
            listOf(saved.copy(skipped = saved.skipped + day), changed.copy(id = newId(), repeat = null, skipped = emptySet())),
        )
        Reach.FromHere -> CalendarChange(
            listOf(saved),
            listOf(endedBefore(saved, day), changed.copy(id = newId(), skipped = saved.skipped.filter { it >= day }.toSet())),
        )
        Reach.Every -> {
            // The whole row moves by as much as this one day was moved.
            val by = ChronoUnit.DAYS.between(day, changed.firstDay)
            val moved = changed.on(saved.firstDay.plusDays(by))
            CalendarChange(listOf(saved), listOf(moved.copy(id = saved.id, skipped = saved.skipped.map { it.plusDays(by) }.toSet())))
        }
    }
}

fun removalOf(saved: CalendarEvent, day: LocalDate, reach: Reach): CalendarChange = when {
    saved.repeat == null -> CalendarChange(listOf(saved), emptyList())
    else -> when (reachFor(saved, day, reach)) {
        Reach.ThisDay -> CalendarChange(listOf(saved), listOf(saved.copy(skipped = saved.skipped + day)))
        Reach.FromHere -> CalendarChange(listOf(saved), listOf(endedBefore(saved, day)))
        Reach.Every -> CalendarChange(listOf(saved), emptyList())
    }
}

/** From its first day on is every day. */
private fun reachFor(saved: CalendarEvent, day: LocalDate, reach: Reach) =
    if (reach == Reach.FromHere && day <= saved.firstDay) Reach.Every else reach

private fun endedBefore(event: CalendarEvent, day: LocalDate) = event.copy(repeat = event.repeat?.copy(until = day.minusDays(1)))
