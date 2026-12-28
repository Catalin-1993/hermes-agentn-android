package com.mobilefork.hermesagent.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** The calendars already on the phone (Google, Samsung, work), shown beside this one and never changed from here. */
object PhoneCalendar {
    private const val PREFERENCES = "hermes_calendar_page"
    private const val KEY_SHOWN = "phone_calendar"
    private const val ID_PREFIX = "phone-"

    /** False in an edition of the app that does not ask for the calendar at all. */
    fun available(context: Context): Boolean = declares(context, Manifest.permission.READ_CALENDAR)

    fun allowed(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun isShown(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getBoolean(KEY_SHOWN, false) && allowed(context)

    fun setShown(context: Context, shown: Boolean) =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putBoolean(KEY_SHOWN, shown).apply()

    /** The phone's events that touch [from]..[to], each time a repeating one happens on its own. */
    fun read(context: Context, from: LocalDate, to: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<CalendarEvent> {
        if (!isShown(context)) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from.atStartOfDay(zone).toInstant().toEpochMilli())
            ContentUris.appendId(it, to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        }.build()
        val columns = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.DESCRIPTION, CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
        )
        return runCatching {
            context.contentResolver.query(uri, columns, "${CalendarContract.Instances.VISIBLE} = 1", null, CalendarContract.Instances.BEGIN)?.use { row ->
                buildList {
                    while (row.moveToNext()) {
                        val whole = row.getInt(4) == 1
                        // Whole days are kept by the phone as midnights of universal time.
                        fun moment(millis: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), if (whole) ZoneOffset.UTC else zone)
                        val start = moment(row.getLong(2))
                        val end = moment(row.getLong(3)).let { if (whole) it.minusDays(1) else it }
                        add(
                            CalendarEvent(
                                id = "$ID_PREFIX${row.getLong(0)}-${row.getLong(2)}",
                                title = row.getString(1).orEmpty().ifBlank { "Busy" },
                                start = start,
                                end = maxOf(end, start),
                                allDay = whole,
                                location = row.getString(5).orEmpty(),
                                notes = row.getString(6).orEmpty(),
                                category = row.getString(7).orEmpty(),
                                fromPhone = true,
                            ),
                        )
                    }
                }
            }
        }.getOrNull().orEmpty()
    }

    /** Opens the event in the phone's own calendar app. False when there is none. */
    fun open(context: Context, event: CalendarEvent): Boolean {
        val id = event.id.removePrefix(ID_PREFIX).substringBefore('-').toLongOrNull() ?: return false
        val view = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(view) }.isSuccess
    }
}
