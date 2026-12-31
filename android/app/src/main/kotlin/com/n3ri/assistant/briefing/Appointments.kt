package com.n3ri.assistant.briefing

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.JulianFields

data class Appointment(val title: String, val start: ZonedDateTime, val end: ZonedDateTime, val allDay: Boolean, val place: String = "")

/** [own]: the main calendar of an account on this phone. */
data class CalendarInfo(val id: Long, val name: String, val own: Boolean)

/** Reads the calendars that are on the phone. */
object Appointments {
    fun allowed(context: Context) = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(context: Context): List<CalendarInfo> {
        if (!allowed(context)) return emptyList()
        val columns = arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.OWNER_ACCOUNT, Calendars.ACCOUNT_NAME)
        return context.contentResolver.query(Calendars.CONTENT_URI, columns, null, null, null).rows {
            CalendarInfo(it.getLong(0), it.getString(1).orEmpty(), it.getString(2) == it.getString(3))
        }.sortedBy { it.name.lowercase() }
    }

    fun on(context: Context, day: LocalDate, calendars: Set<Long>): List<Appointment> {
        val julian = day.getLong(JulianFields.JULIAN_DAY)
        val days = ContentUris.appendId(ContentUris.appendId(Instances.CONTENT_BY_DAY_URI.buildUpon(), julian), julian).build()
        val columns = arrayOf(
            Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.EVENT_LOCATION, Instances.CALENDAR_ID,
            Instances.STATUS, Instances.SELF_ATTENDEE_STATUS,
        )
        fun time(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        return context.contentResolver.query(days, columns, null, null, Instances.BEGIN).rows {
            val off = it.getInt(6) == Events.STATUS_CANCELED || it.getInt(7) == Attendees.ATTENDEE_STATUS_DECLINED
            if (off || it.getLong(5) !in calendars) return@rows null
            Appointment(it.getString(0).orEmpty(), time(it.getLong(1)), time(it.getLong(2)), it.getInt(3) == 1, it.getString(4).orEmpty())
        }.filterNotNull()
    }

    private fun <T> Cursor?.rows(read: (Cursor) -> T): List<T> = this?.use { cursor ->
        buildList { while (cursor.moveToNext()) add(read(cursor)) }
    }.orEmpty()
}
