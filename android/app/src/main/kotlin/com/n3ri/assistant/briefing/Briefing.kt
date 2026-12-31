package com.n3ri.assistant.briefing

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.n3ri.assistant.EventLog
import com.n3ri.assistant.tools.CLOCK
import com.n3ri.assistant.tools.NotificationReader
import com.n3ri.assistant.tools.Tool
import com.n3ri.assistant.tools.ToolProblem
import com.n3ri.assistant.tools.need
import com.n3ri.assistant.tools.parameter
import com.n3ri.assistant.tools.parameters
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/** The text for one morning. It stays on the phone and disappears after its day. */
data class DayText(val day: LocalDate, val text: String)

/** Reads the summary of the day aloud after the owner dismissed the first alarm of the day. */
@SuppressLint("StaticFieldLeak") // application context
class Briefing private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("briefing", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val watch = AlarmWatch(System::currentTimeMillis)
    private var onState by mutableStateOf(prefs.getBoolean("on", false))
    private var stored by mutableStateOf(
        prefs.getString("day", null)?.let { DayText(LocalDate.parse(it), prefs.getString("text", null).orEmpty()) },
    )

    var on: Boolean
        get() = onState
        set(value) {
            prefs.edit { putBoolean("on", value) }
            onState = value
            if (!value) keep(null)
        }

    /** The text for today or a later day. */
    val waiting: DayText? get() = stored?.takeIf { it.day >= LocalDate.now() }

    fun keep(text: DayText?) {
        prefs.edit { putString("day", text?.day?.toString()).putString("text", text?.text) }
        stored = text
    }

    fun script(): String = script(waiting?.takeIf { it.day == LocalDate.now() }?.text, NotificationReader.whatsApp())

    /** Main thread only. Follows the next alarm of the phone. */
    fun follow() {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val changed = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent?) = watch.planned(alarms.nextAlarmClock?.triggerTime)
        }
        context.registerReceiver(changed, IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED))
        watch.planned(alarms.nextAlarmClock?.triggerTime)
    }

    /** Main thread only. */
    fun posted(item: StatusBarNotification) {
        if (item.packageName != CLOCK) return
        val loud = item.notification.fullScreenIntent != null || item.notification.category == Notification.CATEGORY_ALARM
        if (watch.posted(item.key, loud)) silent()
    }

    /** Main thread only. */
    fun removed(item: StatusBarNotification) {
        if (item.packageName == CLOCK && watch.removed(item.key)) silent()
    }

    private fun silent() {
        if (!on) return
        val since = System.currentTimeMillis()
        main.postDelayed({
            val texts = NotificationReader.instance?.activeNotifications.orEmpty()
                .filter { it.packageName == CLOCK && it.postTime >= since - SETTLE_MS }
                .map { item -> listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT).joinToString(" ") { item.notification.extras.getCharSequence(it) ?: "" } }
            val today = LocalDate.now().toString()
            when {
                !watch.wasDismissed(texts) -> EventLog.add(context, "Briefing: Wecker schlummert oder wurde verpasst")
                prefs.getString("played", null) == today -> Unit
                else -> {
                    EventLog.add(context, "Briefing: Wecker ist aus")
                    prefs.edit { putString("played", today) }
                    startSoon()
                }
            }
        }, SETTLE_MS)
    }

    /**
     * Android silences apps in the background and does not let them start a service that may play. An exact alarm is
     * the way that it leaves open. It comes about five seconds later.
     */
    private fun startSoon() {
        val start = PendingIntent.getForegroundService(
            context, 0, Intent(context, BriefingService::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        context.getSystemService(AlarmManager::class.java)
            .setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis(), start)
    }

    companion object {
        private const val SETTLE_MS = 3_000L
        @Volatile private var instance: Briefing? = null

        fun of(context: Context): Briefing = instance ?: synchronized(this) {
            instance ?: Briefing(context.applicationContext).also { instance = it }
        }
    }
}

private const val MAX_TEXT = 4_000

val briefingSet = Tool(
    name = "briefing_set",
    title = "Morgen-Briefing",
    description = "Hinterlegt den Text, den das Handy nach dem ersten Wecker des Tages vorliest. Schreib ihn zum Hören: kurze " +
        "Sätze, keine Listen, keine Links. Er soll das Wetter, die Art des Tages, die Termine und die Aufgaben nennen. Neue " +
        "WhatsApp-Nachrichten liest das Handy selbst dazu vor. Ein neuer Text ersetzt den alten.",
    parameters = parameters(
        "date" to parameter("string", "Tag, für den der Text gilt, JJJJ-MM-TT"),
        "text" to parameter("string", "Der Text, höchstens $MAX_TEXT Zeichen"),
    ),
    required = listOf("date", "text"),
) { (context, arguments) ->
    val text = dayText(arguments.need("date"), arguments.need("text"), LocalDate.now())
    val briefing = Briefing.of(context)
    if (!briefing.on) throw ToolProblem("Das Morgen-Briefing ist in der App ausgeschaltet. Der Text wurde nicht gespeichert.")
    briefing.keep(text)
    "Das Briefing für ${text.day.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN))} ist auf dem Handy. " +
        "Es kommt nach dem ersten Wecker."
}

internal fun dayText(date: String, text: String, today: LocalDate): DayText {
    val day = try {
        LocalDate.parse(date)
    } catch (_: DateTimeParseException) {
        throw ToolProblem("„date“ muss ein Tag wie $today sein.")
    }
    if (day < today || day > today.plusDays(7)) throw ToolProblem("Der Tag muss zwischen heute ($today) und in einer Woche liegen.")
    if (text.length > MAX_TEXT) throw ToolProblem("Der Text hat ${text.length} Zeichen, erlaubt sind $MAX_TEXT.")
    return DayText(day, text)
}
