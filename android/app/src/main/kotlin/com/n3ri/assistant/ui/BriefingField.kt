package com.n3ri.assistant.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.n3ri.assistant.R
import com.n3ri.assistant.briefing.Briefing
import com.n3ri.assistant.briefing.BriefingService
import com.n3ri.assistant.tools.NotificationReader
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Switch, state and a try of the morning briefing. */
@Composable
internal fun BriefingField() {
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
    if (briefing.on) {
        val text = briefing.waiting
        if (text == null) {
            Words(stringResource(R.string.briefing_none))
        } else {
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
