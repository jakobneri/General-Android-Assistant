package com.n3ri.assistant.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

    Switch(stringResource(R.string.briefing_switch), briefing.on, stringResource(R.string.briefing_hint)) { briefing.on = it }
    if (BriefingService.running) {
        Pill(stringResource(R.string.stop)) { BriefingService.stop(context) }
    } else {
        Pill(stringResource(R.string.briefing_try), filled = false) { BriefingService.start(context) }
    }
    if (briefing.on) {
        briefing.waiting?.let { text ->
            Big(stringResource(R.string.briefing_extra, text.day.format(DateTimeFormatter.ofPattern("EEEE", Locale.GERMAN))))
            Words(text.text)
        }
    }
    Need(Right.READER, refresh)
    Need(Right.CONTROL, refresh)
    Need(Right.CALENDAR, refresh)
    Fold(stringResource(R.string.place), briefing.place?.name ?: stringResource(R.string.place_none)) { PlaceChoice(briefing) }
    CalendarChoice(briefing, refresh)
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
    Input(typed, stringResource(R.string.place_example), onDone = { save() })
    problem?.let { Words(stringResource(it)) }
    Pill(stringResource(R.string.routine_save), filled = false) { save() }
}

@Composable
private fun CalendarChoice(briefing: Briefing, refresh: Int) {
    val context = LocalContext.current
    val all = remember(refresh) { Appointments.calendars(context) }
    if (all.isEmpty()) return
    val chosen = briefing.calendars(all)
    Fold(
        stringResource(R.string.calendars),
        all.filter { it.id in chosen }.joinToString { it.name }.ifEmpty { stringResource(R.string.calendars_none) },
    ) {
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
}
