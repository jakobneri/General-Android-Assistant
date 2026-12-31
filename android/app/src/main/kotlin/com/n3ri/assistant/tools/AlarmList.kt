package com.n3ri.assistant.tools

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock

/** One row in the alarm list of Google Clock. [details] has the days and the label, as Google Clock shows them. */
class AlarmRow<T>(val time: String, val details: List<String>, val switch: Seen<T>, val view: Seen<T>) {
    val on get() = switch.checked == true
    fun fits(time: String, label: String?) = this.time == time && (label == null || details.any { it.contains(label, ignoreCase = true) })
    override fun toString() = (listOf(time) + details + if (on) "an" else "aus").joinToString()
}

private val TIME = Regex("(?<![0-9:])([01]?[0-9]|2[0-3]):[0-5][0-9](?![0-9:])")
private val DELETE = Regex("(?i)(wecker )?(löschen|delete).*")

val alarmList = Tool(
    name = "alarm_list",
    title = "Weckerliste",
    description = "Nennt alle Wecker in Google Uhr mit Uhrzeit, Tagen, Name und ob sie an sind. Öffnet dafür kurz Google Uhr, " +
        "das Handy muss entsperrt sein.",
    readOnly = true,
) { (context) ->
    val rows = clock(context) { allRows().map { it.toString() } }
    if (rows.isEmpty()) "In Google Uhr gibt es keinen Wecker." else rows.joinToString("\n")
}

val alarmSet = Tool(
    name = "alarm_set",
    title = "Wecker an oder aus",
    description = "Schaltet einen vorhandenen Wecker in Google Uhr an oder aus. Das Handy muss entsperrt sein.",
    parameters = parameters(
        "time" to parameter("string", "Uhrzeit des Weckers, HH:MM"),
        "label" to parameter("string", "Name oder Tag, falls es mehrere zu dieser Uhrzeit gibt"),
        "on" to parameter("boolean", "true schaltet an, false schaltet aus"),
    ),
    required = listOf("time", "on"),
) { (context, arguments) ->
    val on = arguments.needSwitch()
    val time = parseTime(arguments.need("time")).toString()
    val state = if (on) "an" else "aus"
    clock(context) {
        val row = find(time, arguments.text("label"))
        if (row.on != on) {
            tap(row.switch)
            await { views -> rows(views).find { it.time == row.time && it.on == on } } ?: fail("Der Wecker um $time ließ sich nicht umschalten.")
        }
    }
    "Der Wecker um $time ist $state."
}

val alarmDelete = Tool(
    name = "alarm_delete",
    title = "Wecker löschen",
    description = "Löscht einen Wecker in Google Uhr. Das Handy muss entsperrt sein. Zum Verschieben erst den neuen Wecker " +
        "stellen, dann den alten löschen.",
    parameters = parameters(
        "time" to parameter("string", "Uhrzeit des Weckers, HH:MM"),
        "label" to parameter("string", "Name oder Tag, falls es mehrere zu dieser Uhrzeit gibt"),
    ),
    required = listOf("time"),
) { (context, arguments) ->
    val time = parseTime(arguments.need("time")).toString()
    clock(context) {
        val label = arguments.text("label")
        val row = find(time, label)
        fun button(views: List<View>) = deleteButton(views, time, label)
        val delete = button(views()) ?: run {
            tap(row.view)
            await(find = ::button)
        } ?: fail("Google Uhr zeigt bei diesem Wecker keinen Knopf zum Löschen.")
        tap(delete)
        await { views -> true.takeIf { views.isNotEmpty() && rows(views).none { it.fits(time, label) } && button(views) == null } }
            ?: fail("Es ist unklar, ob der Wecker um $time gelöscht ist.")
    }
    "Der Wecker um $time ist gelöscht."
}

private fun <R> clock(context: Context, work: Screen.() -> R): R =
    Screen.use(context, Intent(AlarmClock.ACTION_SHOW_ALARMS), CLOCK) {
        await { views -> true.takeIf { views.isNotEmpty() } } ?: fail("Google Uhr hat sich nicht geöffnet.")
        // An empty list looks the same as a list that still loads.
        await(limitMs = 1_500) { views -> true.takeIf { rows(views).isNotEmpty() } }
        repeat(MAX_PAGES) { if (!scroll(forward = false)) return@use work() }
        work()
    }

private const val MAX_PAGES = 15

/** Goes through the list from the top and stops when [stop] finds its row. */
private fun Screen.walk(stop: (AlarmRow<*>) -> Boolean): List<AlarmRow<android.view.accessibility.AccessibilityNodeInfo>> {
    val found = LinkedHashMap<String, AlarmRow<android.view.accessibility.AccessibilityNodeInfo>>()
    repeat(MAX_PAGES) {
        val rows = rows(views())
        rows.forEach { found.putIfAbsent(it.toString(), it) }
        if (rows.any(stop) || !scroll(forward = true)) return found.values.toList()
    }
    return found.values.toList()
}

private fun Screen.allRows() = walk { false }.also { rows ->
    if (rows.isEmpty() && views().any { view -> view.text?.let(TIME::containsMatchIn) == true }) {
        fail("Google Uhr zeigt Uhrzeiten, aber die App erkennt keine Wecker.")
    }
}

private fun Screen.find(time: String, label: String?): AlarmRow<android.view.accessibility.AccessibilityNodeInfo> {
    fun fits(row: AlarmRow<*>) = row.fits(time, label)
    val all = walk { false }
    val fitting = all.filter(::fits)
    if (fitting.isEmpty()) throw ToolProblem("Diesen Wecker gibt es nicht. Vorhanden: ${all.joinToString("; ").ifEmpty { "keiner" }}.")
    if (fitting.size > 1) throw ToolProblem("Es gibt mehrere: ${fitting.joinToString("; ")}. Frag, welcher gemeint ist.")
    // The walk ended at the bottom, and its nodes are old.
    repeat(MAX_PAGES) {
        rows(views()).find(::fits)?.let { return it }
        if (!scroll(forward = false)) fail("Der Wecker um $time ist nicht mehr zu sehen.")
    }
    fail("Der Wecker um $time ist nicht mehr zu sehen.")
}

/** The times in [view]. The switch often repeats the time. It counts only if nothing else in [views] has one. */
private fun <T> times(view: Seen<T>, views: List<Seen<T>>): List<String> {
    val own = views.any { !it.isSwitch && it.text?.let(TIME::containsMatchIn) == true }
    return view.all().filter { !own || !it.isSwitch }.mapNotNull { it.text?.let(TIME::find)?.value }.map { it.padStart(5, '0') }.distinct().toList()
}

/** Areas that belong to only one alarm. */
private fun <T> areas(views: List<Seen<T>>) = views.filter { view -> times(view, views).size == 1 && view.all().count { it.isSwitch } == 1 }

/** The button that deletes the alarm at [time]. Another alarm on the same screen can be open and show its own. */
internal fun <T> deleteButton(views: List<Seen<T>>, time: String, label: String?): Seen<T>? {
    fun Seen<T>.deletes() = text?.let(DELETE::matches) == true
    val rows = rows(views)
    // A page for one alarm has no list.
    if (rows.isEmpty()) return views.filter { it.deletes() }.distinct().singleOrNull()?.takeIf { views.flatMap { times(it, views) }.distinct() == listOf(time) }
    val row = rows.singleOrNull { it.fits(time, label) } ?: return null
    return areas(views).filter { area -> area.all().any { it === row.view } }.firstNotNullOfOrNull { area -> area.all().firstOrNull { it.deletes() } }
}

/** A row is the smallest area that has one time and one switch. This does not depend on the IDs of Google Clock. */
internal fun <T> rows(views: List<Seen<T>>): List<AlarmRow<T>> {
    val areas = areas(views)
    val inner = areas.filter { area -> areas.none { other -> other !== area && area.all().any { it === other } } }
    return inner.map { area ->
        val time = times(area, views).single()
        val details = area.all().filter { !it.isSwitch }.mapNotNull { it.text }
            .map { it.replace(TIME, "").trim(' ', ',', '\n') }.filter { it.isNotEmpty() && !DELETE.matches(it) }.distinct().toList()
        AlarmRow(time, details, area.all().first { it.isSwitch }, area)
    }
}
