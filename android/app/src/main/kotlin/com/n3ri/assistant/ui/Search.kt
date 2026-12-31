package com.n3ri.assistant.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.n3ri.assistant.R
import com.n3ri.assistant.routine.Routines
import java.text.Normalizer
import kotlinx.coroutines.delay

/** Where a setting is: in a color field with the number [field] or on a page behind the point. */
internal data class Place(val field: Int?, val page: More?, val fold: String? = null)

/** One result of the search. [words] are other names for it that do not show. */
internal class Entry(val title: String, val path: String, val place: Place, val words: String = "")

/** The setting that the search opened: [title] scrolls into view and lights up, [fold] opens. */
internal class Target(val title: String, val fold: String?, val waitMs: Long)

internal val LocalTarget = compositionLocalOf<Target?> { null }

private const val MAX_RESULTS = 12
private const val LIGHT_MS = 1600

/** The entries that contain each word of [query]. Titles that start with it come first, then titles, then other names. */
internal fun find(entries: List<Entry>, query: String): List<Entry> {
    val wanted = plain(query)
    val words = wanted.split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return entries
        .filter { entry -> plain("${entry.title} ${entry.path} ${entry.words}").let { text -> words.all { it in text } } }
        .sortedBy { entry ->
            val title = plain(entry.title)
            when {
                title.startsWith(wanted) -> 0
                words.all { it in title } -> 1
                words.all { it in plain(entry.words) } -> 2
                else -> 3
            }
        }
        .take(MAX_RESULTS)
}

/** Without capitals, accents and signs, so that “Ablaufe” finds “Abläufe” and “Wi-Fi” finds “wifi”. */
private fun plain(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
    .replace("ß", "ss").replace(Regex("[^a-z0-9 ]"), "").trim()

@Composable
internal fun SearchPage(onChoose: (Entry) -> Unit) {
    val context = LocalContext.current
    val typed = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    val entries = remember { searchEntries(context) }
    val found = find(entries, typed.text.toString())
    LaunchedEffect(Unit) { focus.requestFocus() }

    Input(typed, stringResource(R.string.search_example), modifier = Modifier.focusRequester(focus)) { found.firstOrNull()?.let(onChoose) }
    when {
        typed.text.isBlank() -> Words(stringResource(R.string.search_hint))
        found.isEmpty() -> Words(stringResource(R.string.search_none))
    }
    for (entry in found) Way(entry.title, entry.path) { onChoose(entry) }
}

/** Marks the place that the search can lead to. */
internal fun Modifier.target(title: String): Modifier = composed {
    val target = LocalTarget.current
    if (target?.title != title) return@composed Modifier
    val ink = LocalInk.current
    val light = remember { Animatable(0f) }
    val place = remember { BringIntoViewRequester() }
    // Room below, so that the settings under the title show too and the round buttons do not cover them.
    val room = with(LocalDensity.current) { 260.dp.toPx() }
    LaunchedEffect(target) {
        delay(target.waitMs)
        light.snapTo(0.3f)
        place.bringIntoView(Rect(0f, 0f, 1f, room))
        light.animateTo(0f, tween(LIGHT_MS))
    }
    Modifier.bringIntoViewRequester(place).drawBehind { drawRect(ink, alpha = light.value) }
}

/** All that the owner can look for. New settings belong here too. */
internal fun searchEntries(context: Context): List<Entry> = buildList {
    fun text(id: Int) = context.getString(id)
    fun add(title: String, path: String, place: Place, words: Int? = null) = add(Entry(title, path, place, words?.let(::text).orEmpty()))
    fun field(number: Int, name: Int, title: Int, words: Int? = null, fold: Boolean = false) =
        add(text(title), text(name), Place(number, null, text(title).takeIf { fold }), words)
    fun page(page: More, title: Int, words: Int? = null, fold: Boolean = false) =
        add(text(title), text(page.label), Place(null, page, text(title).takeIf { fold }), words)

    field(CLAUDE, R.string.field_claude, R.string.link, R.string.find_link)
    field(CLAUDE, R.string.field_claude, R.string.more_wake, R.string.find_wake)

    add(text(R.string.field_routines), text(R.string.search_field), Place(ROUTINES, null), R.string.find_routines)
    for (routine in Routines.of(context).all) add(routine.name, text(R.string.field_routines), Place(ROUTINES, null))

    add(text(R.string.field_briefing), text(R.string.search_field), Place(BRIEFING, null), R.string.find_briefing)
    field(BRIEFING, R.string.field_briefing, R.string.briefing_switch, R.string.find_briefing)
    field(BRIEFING, R.string.field_briefing, R.string.place, R.string.find_place, fold = true)
    field(BRIEFING, R.string.field_briefing, R.string.calendars, R.string.find_calendars, fold = true)

    add(text(R.string.field_car), text(R.string.search_field), Place(CAR, null), R.string.find_car)
    field(CAR, R.string.field_car, R.string.choose_car, R.string.find_choose_car, fold = true)
    field(CAR, R.string.field_car, R.string.without_car, R.string.find_without_car, fold = true)
    field(CAR, R.string.field_car, R.string.open_headunit, R.string.find_car)

    for (page in More.entries) add(text(page.label), text(R.string.more), Place(null, page))
    for (group in ToolGroup.entries) {
        val name = text(group.label)
        add(name, text(More.TOOLS.label), Place(null, More.TOOLS, name), R.string.find_tools)
        for (tool in group.tools) add(tool.title, "${text(More.TOOLS.label)}, $name", Place(null, More.TOOLS, name), R.string.find_tools)
    }
    page(More.TOOLS, R.string.readable, R.string.find_readable, fold = true)
    page(More.TOOLS, R.string.blocked, R.string.find_blocked, fold = true)
    page(More.CONNECTION, R.string.clients, R.string.find_clients)
    page(More.CONNECTION, R.string.connector, R.string.find_connector, fold = true)
    page(More.CONNECTION, R.string.relay, R.string.find_relay, fold = true)
    page(More.WAKE, R.string.sensitivity, R.string.find_sensitivity, fold = true)
    page(More.WAKE, R.string.method, R.string.find_method, fold = true)
    page(More.WAKE, R.string.notice, R.string.find_notice, fold = true)
    page(More.WAKE, R.string.battery, R.string.find_battery, fold = true)
    page(More.DEVICES, R.string.hue, R.string.find_hue)
    page(More.DEVICES, R.string.plugs, R.string.find_plugs)
    for (right in Right.entries) add(text(right.label), text(More.RIGHTS.label), Place(null, More.RIGHTS), R.string.find_rights)
}
