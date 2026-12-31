package com.n3ri.assistant.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.n3ri.assistant.EventLog
import com.n3ri.assistant.Notices
import com.n3ri.assistant.R
import com.n3ri.assistant.Sensitivity
import com.n3ri.assistant.StartMethod
import com.n3ri.assistant.Store
import com.n3ri.assistant.battery.BatteryTotals
import com.n3ri.assistant.battery.BatteryTrial
import com.n3ri.assistant.wake.WakeWordService
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Settings of the wake phrase. The switch itself is in the field “Claude”. */
@Composable
internal fun WakePage() {
    val context = LocalContext.current
    val store = remember { Store.of(context) }
    val listening = WakeWordService.running

    val levels = listOf(
        Sensitivity.STRICT to stringResource(R.string.strict),
        Sensitivity.NORMAL to stringResource(R.string.normal),
        Sensitivity.LOOSE to stringResource(R.string.loose),
    )
    Fold(stringResource(R.string.sensitivity), levels.first { it.first == store.sensitivity }.second) {
        Pills {
            for ((level, label) in levels) {
                Pill(label, filled = level == store.sensitivity) {
                    store.sensitivity = level
                    if (WakeWordService.running) WakeWordService.start(context)
                }
            }
        }
    }
    val methods = listOf(
        StartMethod.ASSIST to stringResource(R.string.method_assist),
        StartMethod.TAP to stringResource(R.string.method_tap),
    )
    Fold(stringResource(R.string.method), methods.first { it.first == store.startMethod }.second) {
        Pills {
            for ((method, label) in methods) Pill(label, filled = method == store.startMethod) { store.startMethod = method }
        }
        Words(stringResource(R.string.method_hint))
        Pills {
            Pill(stringResource(R.string.assistant_settings), filled = false) { context.open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
            if (listening) Pill(stringResource(R.string.test_start), filled = false) { WakeWordService.test(context) }
        }
        if (listening) Words(stringResource(R.string.test_hint))
    }
    Fold(stringResource(R.string.notice), stringResource(R.string.notice_state)) {
        Words(stringResource(R.string.hide_notice_hint))
        Pill(stringResource(R.string.hide_notice), filled = false) { context.open(Notices.listeningSettings(context)) }
    }
    val percent = store.totals.percentPerDay()
    Fold(
        stringResource(R.string.battery),
        if (percent == null) stringResource(R.string.battery_unknown) else stringResource(R.string.battery_result, number(percent)),
    ) { Battery(store) }
}

@Composable
private fun Battery(store: Store) {
    val context = LocalContext.current
    val totals = store.totals
    val running = WakeWordService.running && store.trialEndsAt > System.currentTimeMillis()

    if (totals.percentPerDay() != null) Words(stringResource(R.string.battery_result_hint))
    Words(stringResource(R.string.battery_intro))
    if (totals != BatteryTotals()) {
        Words(stringResource(R.string.battery_progress, hours(totals.listenMs), hours(totals.idleMs)))
    }
    when {
        running -> {
            val end = Instant.ofEpochMilli(store.trialEndsAt).atZone(ZoneId.systemDefault())
            Words(stringResource(R.string.battery_running, end.format(DateTimeFormatter.ofPattern("HH:mm"))))
            Pill(stringResource(R.string.battery_stop)) {
                store.trialEndsAt = 0
                WakeWordService.start(context)
            }
        }
        WakeWordService.running -> Pill(stringResource(R.string.battery_start)) {
            store.trialEndsAt = System.currentTimeMillis() + BatteryTrial.LENGTH_MS
            EventLog.add(context, "Akku-Messung gestartet")
            WakeWordService.start(context)
        }
        else -> Words(stringResource(R.string.battery_needs_wake))
    }
    if (!running && totals != BatteryTotals()) {
        Pill(stringResource(R.string.battery_reset), filled = false) { store.totals = BatteryTotals() }
    }
}

internal fun number(value: Double) = String.format(Locale.GERMANY, "%.1f", value)

internal fun hours(millis: Long) = number(millis / 3_600_000.0)
