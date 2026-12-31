package com.n3ri.assistant.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.n3ri.assistant.R
import com.n3ri.assistant.briefing.Appointments
import com.n3ri.assistant.briefing.Briefing
import com.n3ri.assistant.briefing.BriefingService
import com.n3ri.assistant.briefing.Weather
import com.n3ri.assistant.tools.NotificationReader
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Switch, state and a try of the morning briefing. */
@Composable
internal fun BriefingField(refresh: Int) {
    val context = LocalContext.current
    val briefing = remember { Briefing.of(context) }
    val reader = NotificationReader.instance != null

    Words(stringResource(R.string.briefing_hint))
    Pills {
        Pill(stringResource(if (briefing.on) R.string.link_stop else R.string.link_start), filled = !briefing.on) { briefing.on = !briefing.on }
        if (BriefingService.running) {
            Pill(stringResource(R.string.stop)) { BriefingService.stop(context) }
        } else {
            Pill(stringResource(R.string.briefing_try), filled = false) { BriefingService.start(context) }
        }
    }
    PlaceChoice(briefing)
    CalendarChoice(briefing, refresh)
    if (briefing.on) {
        briefing.waiting?.let { text ->
            Words(stringResource(R.string.briefing_extra))
            Big(text.day.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)))
            Words(text.text)
        }
    }
    Need(
        stringResource(R.string.need_reader),
        stringResource(if (reader) R.string.allowed else R.string.missing),
        if (reader) null else stringResource(R.string.open_settings),
    ) { context.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    ControlNeed()
}

@Composable
private fun PlaceChoice(briefing: Briefing) {
    val typed = rememberTextFieldState()
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<Int?>(null) }
    val save = {
        val name = typed.text.toString().trim()
        if (name.isNotEmpty()) {
            scope.launch {
                val found = withContext(Dispatchers.IO) { runCatching { Weather.find(name) } }
                problem = if (found.isFailure) R.string.place_offline else if (found.getOrNull() == null) R.string.place_unknown else null
                found.getOrNull()?.let {
                    briefing.place = it
                    typed.clearText()
                }
            }
        }
    }
    Big(stringResource(R.string.place))
    Words(briefing.place?.name ?: stringResource(R.string.place_none))
    Input(typed, stringResource(R.string.place_example), onDone = { save() })
    problem?.let { Words(stringResource(it)) }
    Pill(stringResource(R.string.routine_save), filled = false) { save() }
}

@Composable
private fun CalendarChoice(briefing: Briefing, refresh: Int) {
    val context = LocalContext.current
    var answers by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { answers++ }
    val allowed = remember(refresh, answers) { Appointments.allowed(context) }
    val all = remember(refresh, answers) { Appointments.calendars(context) }
    val chosen = briefing.calendars(all)

    Big(stringResource(R.string.calendars))
    Need(
        stringResource(R.string.calendar_access),
        stringResource(if (allowed) R.string.allowed else R.string.missing),
        if (allowed) null else stringResource(R.string.allow),
    ) { ask.launch(Manifest.permission.READ_CALENDAR) }
    Pills {
        for (calendar in all) {
            Row(Modifier.semantics { selected = calendar.id in chosen }) {
                Pill(calendar.name, filled = calendar.id in chosen) {
                    briefing.choose(if (calendar.id in chosen) chosen - calendar.id else chosen + calendar.id)
                }
            }
        }
    }
}
