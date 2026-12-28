package com.mobilefork.hermesagent.calendar

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import com.mobilefork.hermesagent.MainActivity
import com.mobilefork.hermesagent.ui.brain.BrainDataStore
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class EventRemindersTest {
    private val context = RuntimeEnvironment.getApplication()
    private val alarms = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
    private val notices = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
    private val now: LocalDateTime = LocalDateTime.now().withNano(0)

    private fun event(title: String, start: LocalDateTime, vararg reminders: Int) =
        CalendarEvent(id = title, title = title, start = start, end = start.plusHours(1), reminders = reminders.toList())

    private fun millis(at: LocalDateTime) = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Before
    fun startEmpty() {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        context.getSharedPreferences("hermes_calendar_reminders", Context.MODE_PRIVATE).edit().clear().commit()
        BrainDataStore.withCalendar(context) { it.clear() }
    }

    @Test
    fun theAlarmIsSetForTheEarliestReminderAndTakenBackWithTheEvent() {
        BrainDataStore.withCalendar(context) { it += event("Later", now.plusHours(5), 10); it += event("Sooner", now.plusHours(3), 30, 60) }
        assertEquals(millis(now.plusHours(2)), alarms.scheduledAlarms.single().triggerAtMs)
        BrainDataStore.withCalendar(context) { list -> list.removeAll { it.id == "Sooner" } }
        assertEquals(millis(now.plusHours(5).minusMinutes(10)), alarms.scheduledAlarms.single().triggerAtMs)
        BrainDataStore.withCalendar(context) { it.clear() }
        assertEquals(0, alarms.scheduledAlarms.size)
    }

    @Test
    fun aReminderIsSaidOnceAndItsNoticeOpensTheEvent() {
        BrainDataStore.withCalendar(context) { it += event("Dentist", now.plusHours(1), 10) }
        assertEquals(0, EventReminders.runDue(context, now.plusMinutes(49)).size)
        assertEquals(1, EventReminders.runDue(context, now.plusMinutes(50)).size)
        assertEquals("the same reminder does not come twice", 0, EventReminders.runDue(context, now.plusMinutes(51)).size)
        val notice = notices.allNotifications.single()
        assertEquals("Dentist", shadowOf(notice).contentTitle)
        val open = shadowOf(notice.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, open.component?.className)
        assertEquals(now.plusHours(1).toLocalDate() to "Dentist", EventReminders.target(open))
    }

    @Test
    fun aPhoneThatWasOffSaysOnlyWhatStillMatters() {
        BrainDataStore.withCalendar(context) { it += event("Missed", now.plusHours(1), 10); it += event("Still on", now.plusHours(8), 180) }
        val due = EventReminders.runDue(context, now.plusHours(6))
        assertEquals(listOf("Still on"), due.map { it.event.title })
    }

    @Test
    fun aReminderPassedBeforeTheEventWasMadeStaysSilent() {
        BrainDataStore.withCalendar(context) { it += event("In five minutes", now.plusMinutes(5), 10) }
        assertEquals(0, EventReminders.runDue(context, now.plusMinutes(1)).size)
        assertEquals(0, notices.size())
    }

    @Test
    fun everyDayOfARepeatingEventHasItsReminderAndAWholeDayIsSaidInTheMorning() {
        val pills = event("Pills", LocalDate.parse("2026-12-01").atTime(8, 0), 0).copy(repeat = Repeat(RepeatUnit.Daily))
        val at = remindersBetween(listOf(pills), LocalDateTime.parse("2026-12-26T09:00"), LocalDateTime.parse("2026-12-28T09:00")).map { it.at.toString() }
        assertEquals(listOf("2026-12-27T08:00", "2026-12-28T08:00"), at)
        val birthday = CalendarEvent.allDay("Birthday", LocalDate.parse("2026-12-30")).copy(reminders = listOf(0, 24 * 60))
        assertEquals(listOf("2026-12-29T09:00", "2026-12-30T09:00"), remindersBetween(listOf(birthday), LocalDateTime.parse("2026-12-26T09:00"), LocalDateTime.parse("2027-01-28T09:00")).map { it.at.toString() })
    }

    @Test
    fun tenMinutesLaterSaysItAgainUnlessTheEventIsGone() {
        val start = now.plusHours(1)
        BrainDataStore.withCalendar(context) { it += event("Dentist", start) }
        val about = Intent().putExtra(EventReminders.EXTRA_DAY, start.toLocalDate().toString()).putExtra(EventReminders.EXTRA_EVENT, "Dentist")
        EventReminders.later(context, about, now)
        assertTrue(alarms.scheduledAlarms.any { it.triggerAtMs == millis(now.plusMinutes(10)) })
        EventReminders.showAgain(context, about)
        assertEquals(1, notices.size())
        notices.allNotifications
        BrainDataStore.withCalendar(context) { it.clear() }
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancelAll()
        EventReminders.showAgain(context, about)
        assertEquals(0, notices.size())
    }
}
