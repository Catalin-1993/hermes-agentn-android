package com.mobilefork.hermesagent.calendar

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mobilefork.hermesagent.MainActivity
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.brain.BrainDataStore
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** One reminder on its day: the event, and when the phone should say so. */
data class DueReminder(val event: CalendarEvent, val before: Int, val at: LocalDateTime)

/** The reminders of [events] that fall after [after] and up to [until], in order. */
fun remindersBetween(events: List<CalendarEvent>, after: LocalDateTime, until: LocalDateTime): List<DueReminder> {
    val reminding = events.filter { it.reminders.isNotEmpty() && !it.fromPhone }
    val longest = reminding.maxOfOrNull { it.reminders.max() } ?: return emptyList()
    return occurrencesOf(reminding, after.toLocalDate(), until.plusMinutes(longest.toLong()).toLocalDate().plusDays(1))
        .flatMap { occurrence ->
            // A whole day has no hour of its own: its reminders count from nine in the morning.
            val from = if (occurrence.event.allDay) occurrence.day.atTime(ALL_DAY_HOUR, 0) else occurrence.event.start
            occurrence.event.reminders.map { DueReminder(occurrence.event, it, from.minusMinutes(it.toLong())) }
        }
        .filter { it.at > after && it.at <= until }
        .sortedBy { it.at }
}

private const val ALL_DAY_HOUR = 9

/**
 * The calendar's reminders: one alarm for the next one, set again after each change of the calendar, each
 * reminder, and each restart of the phone.
 */
object EventReminders {
    const val ACTION_OPEN = "com.mobilefork.hermesagent.OPEN_CALENDAR_EVENT"
    const val EXTRA_DAY = "calendar_day"
    const val EXTRA_EVENT = "calendar_event"
    internal const val ACTION_DUE = "com.mobilefork.hermesagent.CALENDAR_REMINDER_DUE"
    internal const val ACTION_LATER = "com.mobilefork.hermesagent.CALENDAR_REMINDER_LATER"
    private const val CHANNEL = "hermes_calendar_reminders"
    private const val PREFERENCES = "hermes_calendar_reminders"
    private const val KEY_SEEN = "seen_until"
    private const val KEY_NEXT = "next_alarm"
    private const val KEY_USUAL = "usual_reminders"
    private const val LATER_MINUTES = 10L
    private const val LOOK_AHEAD_DAYS = 370L

    /** The day and the event a tapped notification asks for; the shell opens the calendar on it. */
    val openRequests = MutableStateFlow<Pair<LocalDate, String>?>(null)

    /** False in an edition of the app that leaves notifications out. */
    fun available(context: Context): Boolean = declares(context, Manifest.permission.POST_NOTIFICATIONS)

    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** The reminders a new event starts with: those of the last one the person made. */
    fun usual(context: Context): List<Int> =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getString(KEY_USUAL, "10").orEmpty().split(',').mapNotNull { it.toIntOrNull() }

    fun saveUsual(context: Context, reminders: List<Int>) =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putString(KEY_USUAL, reminders.joinToString(",")).apply()

    /** Sets the alarm for the next reminder, or none. */
    fun reschedule(context: Context, now: LocalDateTime = LocalDateTime.now()) {
        val app = context.applicationContext
        runCatching {
            // With no alarm overdue everything until now was said; an event planned for the next minutes is not a missed one.
            val overdue = momentAt(app, KEY_NEXT)?.let { it <= now } == true
            val from = momentAt(app, KEY_SEEN)?.takeIf { overdue } ?: now.also { save(app, KEY_SEEN, it) }
            val next = remindersBetween(BrainDataStore.calendar(app), from, now.plusDays(LOOK_AHEAD_DAYS)).firstOrNull()?.at
            save(app, KEY_NEXT, next)
            setAlarm(app, next)
        }
    }

    /** Says every reminder whose time came since the last look, then sets the next alarm. */
    fun runDue(context: Context, now: LocalDateTime = LocalDateTime.now()): List<DueReminder> {
        val app = context.applicationContext
        val due = momentAt(app, KEY_SEEN)?.let { remindersBetween(BrainDataStore.calendar(app), it, now) }.orEmpty()
            // After a phone was off for long, what is already over is not worth a sound.
            .filter { it.event.end > now || (it.event.allDay && it.event.lastDay >= now.toLocalDate()) || it.event.end == it.event.start }
        save(app, KEY_SEEN, now)
        save(app, KEY_NEXT, null)
        due.groupBy { it.event.id to it.event.firstDay }.values.forEach { show(app, it.last().event, now) }
        reschedule(app, now)
        return due
    }

    private fun momentAt(context: Context, key: String): LocalDateTime? =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getLong(key, 0L).takeIf { it > 0 }
            ?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) }

    private fun save(context: Context, key: String, at: LocalDateTime?) =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putLong(key, at?.epochMillis() ?: 0L).apply()

    private fun setAlarm(context: Context, at: LocalDateTime?) {
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = broadcast(context, Intent(context, EventReminderReceiver::class.java).setAction(ACTION_DUE), 7_140)
        if (at == null) alarms.cancel(intent) else wakeAt(alarms, at.epochMillis(), intent)
    }

    private fun wakeAt(alarms: AlarmManager, at: Long, intent: PendingIntent) {
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        // Without leave for exact alarms Android may hold the reminder back a few minutes.
        if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
    }

    /** The same notification again in ten minutes. */
    internal fun later(context: Context, intent: Intent, now: LocalDateTime = LocalDateTime.now()) {
        val (day, id) = target(intent) ?: return
        manager(context).cancel(noticeId(id, day))
        val again = Intent(context, EventReminderReceiver::class.java).setAction(ACTION_LATER_DUE).putExtra(EXTRA_DAY, day.toString()).putExtra(EXTRA_EVENT, id)
        wakeAt(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager, now.plusMinutes(LATER_MINUTES).epochMillis(), broadcast(context, again, noticeId(id, day) + 2))
    }

    internal fun showAgain(context: Context, intent: Intent) {
        val (day, id) = target(intent) ?: return
        // An event moved or taken out in the meantime says nothing.
        val event = BrainDataStore.calendar(context).firstOrNull { it.id == id }?.occurrences(day, day)?.firstOrNull { it.day == day }?.event ?: return
        show(context, event, LocalDateTime.now())
    }

    internal const val ACTION_LATER_DUE = "com.mobilefork.hermesagent.CALENDAR_REMINDER_LATER_DUE"

    fun target(intent: Intent): Pair<LocalDate, String>? {
        val day = intent.getStringExtra(EXTRA_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val id = intent.getStringExtra(EXTRA_EVENT)?.takeIf { it.isNotBlank() } ?: return null
        return day to id
    }

    private fun show(context: Context, event: CalendarEvent, now: LocalDateTime) {
        if (!allowed(context)) return
        val manager = manager(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Calendar reminders", NotificationManager.IMPORTANCE_HIGH))
        }
        val id = noticeId(event.id, event.firstDay)
        fun Intent.about() = putExtra(EXTRA_DAY, event.firstDay.toString()).putExtra(EXTRA_EVENT, event.id)
        val open = Intent(context, MainActivity::class.java).setAction(ACTION_OPEN).about()
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val later = Intent(context, EventReminderReceiver::class.java).setAction(ACTION_LATER).about()
        val line = listOf(whenLine(event, now), event.location).filter { it.isNotBlank() }.joinToString(" · ")
        manager.notify(
            id,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_tab_calendar)
                .setContentTitle(event.title)
                .setContentText(line)
                .setStyle(NotificationCompat.BigTextStyle().bigText(listOf(line, event.notes.take(400)).filter { it.isNotBlank() }.joinToString("\n")))
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .addAction(0, "In 10 minutes", broadcast(context, later, id + 1))
                .build(),
        )
    }

    internal fun whenLine(event: CalendarEvent, now: LocalDateTime): String {
        val day = when (event.firstDay) {
            now.toLocalDate() -> "Today"
            now.toLocalDate().plusDays(1) -> "Tomorrow"
            else -> DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH).format(event.firstDay)
        }
        return if (event.allDay) "$day, all day" else "$day, " + event.clock()
    }

    private fun manager(context: Context) = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun noticeId(event: String, day: LocalDate) = 80_000 + ((event.hashCode() * 31 + day.hashCode()) and 0xFFFFF) * 4

    private fun broadcast(context: Context, intent: Intent, code: Int) =
        PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun LocalDateTime.epochMillis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

/** Whether this edition of the app asks Android for [permission] at all. */
internal fun declares(context: Context, permission: String): Boolean = runCatching {
    context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().contains(permission)
}.getOrDefault(false)

/** The alarm, the button of a reminder, a restart of the phone or a change of its clock. */
class EventReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    EventReminders.ACTION_LATER -> EventReminders.later(app, intent)
                    EventReminders.ACTION_LATER_DUE -> EventReminders.showAgain(app, intent)
                    else -> EventReminders.runDue(app)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
