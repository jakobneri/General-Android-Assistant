package com.n3ri.assistant.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.n3ri.assistant.R
import com.n3ri.assistant.Store
import com.n3ri.assistant.briefing.Briefing
import com.n3ri.assistant.link.Link
import com.n3ri.assistant.link.LinkState
import com.n3ri.assistant.link.Question
import com.n3ri.assistant.link.Questions
import com.n3ri.assistant.routine.Routines
import com.n3ri.assistant.tools.Hue
import com.n3ri.assistant.tools.HueState
import com.n3ri.assistant.tools.Plugs
import com.n3ri.assistant.tools.nextAlarm
import com.n3ri.assistant.wake.WakeWordService
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** The pages behind the point. All that the owner sets once is there, so that the fields stay free for daily use. */
internal enum class More(val label: Int) {
    TOOLS(R.string.more_tools),
    CONNECTION(R.string.more_connection),
    WAKE(R.string.more_wake),
    DEVICES(R.string.more_devices),
    RIGHTS(R.string.more_rights),
    LOG(R.string.more_log),
}

/** The numbers of the fields, from top to bottom. */
internal const val CLAUDE = 0
internal const val ROUTINES = 1
internal const val BRIEFING = 2
internal const val CAR = 3

/** The start screen with one field for each daily use, and the point for the rest. */
@Composable
fun MainScreen(refresh: Int) {
    val context = LocalContext.current
    val evening = remember(refresh) { isEvening(LocalTime.now()) }
    fun color(index: Int) = FIELD_COLORS[index].let { if (evening) it.evening else it.day }
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    var inMore by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf<More?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var target by remember { mutableStateOf<Target?>(null) }
    val go = { page: More ->
        inMore = true
        more = page
    }

    val question = Questions.open.firstOrNull()
    val page = when {
        // A question must not hide behind anything.
        question != null -> Page(question.title, color(4)) { key(question.id) { Answer(question) } }
        searching -> Page(stringResource(R.string.search), color(4), fromSearch = true) {
            SearchPage { entry ->
                searching = false
                open = entry.place.field
                more = entry.place.page
                inMore = more != null
                // A field must have its full size before it can scroll.
                target = Target(entry.title, entry.place.fold, if (open != null) FIELD_MS else 50)
            }
        }
        !inMore -> null
        else -> when (val shown = more) {
            null -> Page(stringResource(R.string.more), color(4)) { MorePage(context) { more = it } }
            else -> Page(stringResource(shown.label), color(4)) {
                when (shown) {
                    More.TOOLS -> ToolsPage(refresh)
                    More.CONNECTION -> ConnectionPage()
                    More.WAKE -> WakePage()
                    More.DEVICES -> DevicesPage(refresh)
                    More.RIGHTS -> RightsPage(refresh)
                    More.LOG -> LogPage()
                }
            }
        }
    }

    CompositionLocalProvider(LocalTarget provides target) { Fields(
        listOf(
            Field(stringResource(R.string.field_claude), color(0), claudeStatus(context)) { ClaudeField(refresh, go) },
            Field(stringResource(R.string.field_routines), color(1), routineStatus(context)) { RoutineField(refresh) },
            Field(stringResource(R.string.field_briefing), color(2), briefingStatus(context, refresh)) { BriefingField(refresh) },
            Field(stringResource(R.string.field_car), color(3), carStatus(context)) { CarField(refresh) },
        ),
        open,
        page,
        point = if (evening) POINT_COLOR.evening else POINT_COLOR.day,
        pointName = stringResource(R.string.more),
        backName = stringResource(R.string.back),
        searchName = stringResource(R.string.search),
        onSearch = if (question != null || searching) null else ({ searching = true }),
        onOpen = { open = it },
        onPoint = { inMore = true },
        onBack = {
            target = null
            when {
                // No answer is no yes: the question ends like a refused one.
                question != null -> Questions.answer(context, question.id, false)
                searching -> searching = false
                more != null && open == null -> more = null
                // A field led here, so the way back leads to the field.
                inMore -> {
                    more = null
                    inMore = false
                }
                else -> open = null
            }
        },
    ) }
}

@Composable
private fun Answer(question: Question) {
    val context = LocalContext.current
    // A finger that was on its way to something else must not answer.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(700)
        ready = true
    }
    if (question.text.isNotEmpty()) Words(question.text)
    Pills {
        Pill(stringResource(R.string.allow)) { if (ready) Questions.answer(context, question.id, true) }
        Pill(stringResource(R.string.refuse), filled = false) { if (ready) Questions.answer(context, question.id, false) }
    }
}

@Composable
private fun MorePage(context: Context, go: (More) -> Unit) {
    val link = remember { Link.of(context) }
    val hue = remember { Hue.of(context) }
    val plugs = remember { Plugs.of(context) }
    val missing = Right.entries.count { !it.granted(context) }
    for (page in More.entries) {
        val state = when (page) {
            More.TOOLS -> stringResource(R.string.more_tools_state)
            More.CONNECTION -> when {
                link.settings.host.isEmpty() -> stringResource(R.string.link_new)
                link.settings.grants.isEmpty() -> stringResource(R.string.clients_none)
                else -> link.settings.grants.map { it.name }.distinct().joinToString()
            }
            More.WAKE -> stringResource(R.string.more_wake_state)
            More.DEVICES -> listOfNotNull(
                stringResource(R.string.hue).takeIf { hue.state == HueState.PAIRED },
                stringResource(R.string.plugs).takeIf { plugs.saved.isNotEmpty() },
            ).joinToString().ifEmpty { stringResource(R.string.devices_none) }
            More.RIGHTS -> if (missing == 0) stringResource(R.string.rights_all) else pluralStringResource(R.plurals.rights_missing, missing, missing)
            More.LOG -> stringResource(R.string.more_log_state)
        }
        Way(stringResource(page.label), state) { go(page) }
    }
}

@Composable
private fun claudeStatus(context: Context): String {
    val link = remember { Link.of(context) }
    val phone = when {
        link.settings.host.isEmpty() -> R.string.link_new
        link.state == LinkState.OFF -> R.string.status_link_off
        link.state == LinkState.CONNECTING -> R.string.link_connecting
        link.state == LinkState.CONNECTED -> R.string.status_link_on
        link.state == LinkState.SLEEPING -> R.string.status_link_sleeping
        else -> R.string.status_link_failed
    }
    return stringResource(phone) + "\n" + stringResource(if (WakeWordService.running) R.string.wake_on else R.string.wake_off)
}

@Composable
private fun routineStatus(context: Context): String {
    val all = remember { Routines.of(context) }.all
    return if (all.isEmpty()) stringResource(R.string.routines_none) else all.joinToString { it.name }
}

@Composable
private fun briefingStatus(context: Context, refresh: Int): String {
    val alarm = remember(refresh) { nextAlarm(context) }?.format(DateTimeFormatter.ofPattern("EEEE, HH:mm", Locale.GERMAN))
    return when {
        !remember { Briefing.of(context) }.on -> stringResource(R.string.off)
        alarm == null -> stringResource(R.string.briefing_no_alarm)
        else -> stringResource(R.string.briefing_next, alarm)
    }
}

@Composable
private fun carStatus(context: Context): String {
    val store = remember { Store.of(context) }
    val name = store.carName ?: return stringResource(R.string.car_none)
    return "$name\n" + carState(store)
}

@Composable
internal fun carState(store: Store) =
    stringResource(if (store.car.connected) R.string.car_connected else R.string.car_disconnected) + ", " +
        stringResource(if (store.car.serverOn) R.string.server_on else R.string.server_off)

fun isEvening(time: LocalTime): Boolean = time.hour >= 20 || time.hour < 7
