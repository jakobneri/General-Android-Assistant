package com.n3ri.assistant.tools

import android.app.AlarmManager
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import com.n3ri.assistant.PhoneControlService
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Calendar
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

private const val CLOCK = "com.google.android.deskclock"
private val DAYS = listOf("mo", "tu", "we", "th", "fr", "sa", "su")

val alarmCreate = Tool(
    name = "alarm_create",
    title = "Wecker stellen",
    description = "Stellt einen Wecker in Google Uhr. Ohne Wochentage klingelt er einmal, beim nächsten Mal, wenn diese " +
        "Uhrzeit kommt, also höchstens 24 Stunden im Voraus. Ein anderes Datum geht nicht.",
    parameters = parameters(
        "time" to parameter("string", "Uhrzeit auf dem Handy, 24 Stunden, HH:MM"),
        "days" to parameter("array", "Wochentage für einen wiederkehrenden Wecker")
            .put("items", JSONObject().put("type", "string").put("enum", JSONArray(DAYS))),
        "label" to parameter("string", "Name des Weckers"),
        "vibrate" to parameter("boolean", "Vibration, sonst wie in Google Uhr eingestellt"),
        "silent" to parameter("boolean", "true für einen Wecker ohne Ton"),
    ),
    required = listOf("time"),
) { context, arguments ->
    val time = parseTime(arguments.optString("time"))
    val days = parseDays(arguments.optJSONArray("days"))
    val expected = nextRing(time, days, ZonedDateTime.now())
    val before = nextAlarm(context)
    val intent = Intent(AlarmClock.ACTION_SET_ALARM)
        .putExtra(AlarmClock.EXTRA_HOUR, time.hour)
        .putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
    if (days.isNotEmpty()) {
        intent.putExtra(AlarmClock.EXTRA_DAYS, ArrayList(days.map { it.value % 7 + Calendar.SUNDAY }))
    }
    if (arguments.has("vibrate")) intent.putExtra(AlarmClock.EXTRA_VIBRATE, arguments.optBoolean("vibrate"))
    if (arguments.optBoolean("silent")) intent.putExtra(AlarmClock.EXTRA_RINGTONE, AlarmClock.VALUE_RINGTONE_SILENT)
    sendToClock(context, intent, arguments.optString("label"))
    val wanted = "Wecker um $time" + if (days.isEmpty()) "" else ", ${days.joinToString { spoken(it) }}"
    when (awaitAlarm(context, before, expected)) {
        Proof.EXACT -> "$wanted ist gestellt. Er klingelt als Nächstes ${spoken(expected)}."
        Proof.UNKNOWN -> "$wanted ist an Google Uhr übergeben. Nachprüfen geht nicht, weil Android nur den nächsten Wecker nennt und das ein anderer ist."
        Proof.MISSING -> throw ToolProblem("Google Uhr hat den Wecker um $time nicht gestellt." + lockedHint(context))
    }
}

val alarmNext = Tool(
    name = "alarm_next",
    title = "Nächster Wecker",
    description = "Sagt, wann der nächste Wecker klingelt. Weitere Wecker nennt Android nicht.",
    readOnly = true,
) { context, _ ->
    nextAlarm(context)?.let { "Der nächste Wecker klingelt ${spoken(it)}." } ?: "Es ist kein Wecker aktiv."
}

val timerStart = Tool(
    name = "timer_start",
    title = "Timer starten",
    description = "Startet einen Timer in Google Uhr.",
    parameters = parameters(
        "seconds" to parameter("integer", "Dauer in Sekunden").put("minimum", 1).put("maximum", 86_400),
        "label" to parameter("string", "Name des Timers"),
    ),
    required = listOf("seconds"),
) { context, arguments ->
    val seconds = arguments.optInt("seconds")
    if (seconds !in 1..86_400) throw ToolProblem("Ein Timer geht von 1 Sekunde bis 24 Stunden.")
    sendToClock(context, Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds), arguments.optString("label"))
    "Der Timer über ${duration(seconds)} ist an Google Uhr übergeben." + lockedHint(context)
}

private fun sendToClock(context: Context, intent: Intent, label: String) {
    // Android lets the accessibility service open an app from the background.
    val sender = PhoneControlService.instance
        ?: throw ToolProblem("In der App „Assistant“ fehlt die Bedienungshilfe. Ohne sie darf die App Google Uhr nicht aufrufen.")
    if (label.isNotBlank()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label.take(100))
    intent.setPackage(CLOCK).putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        sender.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        throw ToolProblem("Google Uhr ist auf dem Handy nicht installiert.")
    }
}

private fun lockedHint(context: Context) =
    if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
        " Das Handy ist gesperrt, vielleicht geht es erst nach dem Entsperren."
    } else {
        ""
    }

private enum class Proof { EXACT, UNKNOWN, MISSING }

/** Android tells only the next alarm. If it comes later than the new one, the new one does not exist. */
private fun awaitAlarm(context: Context, before: ZonedDateTime?, expected: ZonedDateTime): Proof {
    if (before != null && before <= expected) return Proof.UNKNOWN
    repeat(12) {
        val next = nextAlarm(context)
        if (next != null && next.toInstant() == expected.toInstant()) return Proof.EXACT
        Thread.sleep(200)
    }
    return Proof.MISSING
}

private fun nextAlarm(context: Context): ZonedDateTime? =
    context.getSystemService(AlarmManager::class.java).nextAlarmClock
        ?.let { Instant.ofEpochMilli(it.triggerTime).atZone(ZoneId.systemDefault()) }

internal fun parseTime(text: String): LocalTime = try {
    LocalTime.parse(text, DateTimeFormatter.ofPattern("H:mm"))
} catch (_: DateTimeParseException) {
    throw ToolProblem("„time“ muss eine Uhrzeit wie 06:30 sein.")
}

internal fun parseDays(days: JSONArray?): Set<DayOfWeek> = List(days?.length() ?: 0) { days!!.optString(it) }.map {
    val index = DAYS.indexOf(it)
    if (index < 0) throw ToolProblem("„$it“ ist kein Wochentag. Möglich sind ${DAYS.joinToString()}.")
    DayOfWeek.of(index + 1)
}.toSortedSet()

internal fun nextRing(time: LocalTime, days: Set<DayOfWeek>, now: ZonedDateTime): ZonedDateTime =
    (0L..7L).map { now.toLocalDate().plusDays(it).atTime(time).atZone(now.zone) }
        .first { it > now && (days.isEmpty() || it.dayOfWeek in days) }

internal fun duration(seconds: Int): String = listOf(
    seconds / 3600 to ("Stunde" to "Stunden"),
    seconds / 60 % 60 to ("Minute" to "Minuten"),
    seconds % 60 to ("Sekunde" to "Sekunden"),
).filter { it.first > 0 }.joinToString(" ") { (count, words) -> "$count ${if (count == 1) words.first else words.second}" }

private fun spoken(day: DayOfWeek) = day.getDisplayName(java.time.format.TextStyle.FULL, Locale.GERMAN)

private fun spoken(time: ZonedDateTime) = time.format(DateTimeFormatter.ofPattern("'am' EEEE, d. MMMM, 'um' HH:mm 'Uhr'", Locale.GERMAN))
