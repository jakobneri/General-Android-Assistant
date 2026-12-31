package com.n3ri.assistant.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.n3ri.assistant.EventLog
import com.n3ri.assistant.PhoneControlService
import com.n3ri.assistant.R
import com.n3ri.assistant.Sensitivity
import com.n3ri.assistant.Notices
import com.n3ri.assistant.StartMethod
import com.n3ri.assistant.Store
import com.n3ri.assistant.battery.BatteryTotals
import com.n3ri.assistant.battery.BatteryTrial
import com.n3ri.assistant.car.CarState
import com.n3ri.assistant.car.ServerCommand
import com.n3ri.assistant.link.Questions
import com.n3ri.assistant.wake.WakeWordService
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Screen of the test version: link to Claude, wake phrase, car, battery trial and log. */
@Composable
fun TestScreen(refresh: Int, askMicrophone: () -> Unit, askBluetooth: () -> Unit) {
    val context = LocalContext.current
    val store = remember { Store.of(context) }
    val evening = remember(refresh) { isEvening(LocalTime.now()) }
    fun color(index: Int) = FIELD_COLORS[index].let { if (evening) it.evening else it.day }
    var open by rememberSaveable { mutableStateOf<Int?>(null) }

    // A question must not hide behind another field.
    LaunchedEffect(Questions.open.size) { if (Questions.open.isNotEmpty()) open = 0 }

    Fields(
        listOf(
            Field(stringResource(R.string.field_claude), color(0)) { ClaudeField(refresh) },
            Field(stringResource(R.string.field_routines), color(4)) { RoutineField(refresh) },
            Field(stringResource(R.string.field_briefing), color(2)) { BriefingField(refresh) },
            Field(stringResource(R.string.field_wake), color(1)) { WakeField(store, refresh, askMicrophone) },
            Field(stringResource(R.string.field_car), color(3)) { CarField(store, refresh, askBluetooth) },
            Field(stringResource(R.string.field_battery), color(2)) { BatteryField(store) },
            Field(stringResource(R.string.field_log), color(4)) { LogField() },
        ),
        open,
        onOpen = { open = it },
    )
}

@Composable
private fun WakeField(store: Store, refresh: Int, askMicrophone: () -> Unit) {
    val context = LocalContext.current
    val microphone = remember(refresh) {
        context.has(Manifest.permission.RECORD_AUDIO) && context.has(Manifest.permission.POST_NOTIFICATIONS)
    }
    val listening = WakeWordService.running
    val apply = { if (WakeWordService.running) WakeWordService.start(context) }

    Words(stringResource(if (listening) R.string.wake_on else R.string.wake_off))
    Need(
        stringResource(R.string.microphone),
        stringResource(if (microphone) R.string.allowed else R.string.missing),
        if (microphone) null else stringResource(R.string.allow),
        askMicrophone,
    )
    ControlNeed()
    if (microphone) {
        Pill(stringResource(if (listening) R.string.stop_listening else R.string.start_listening)) {
            store.wakeOn = !listening
            if (listening) WakeWordService.stop(context) else WakeWordService.start(context)
        }
    }
    Choice(
        stringResource(R.string.method),
        listOf(
            StartMethod.ASSIST to stringResource(R.string.method_assist),
            StartMethod.TAP to stringResource(R.string.method_tap),
        ),
        store.startMethod,
    ) { store.startMethod = it }
    Words(stringResource(R.string.method_hint))
    Pills {
        Pill(stringResource(R.string.assistant_settings), filled = false) {
            context.open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
        }
        if (listening) Pill(stringResource(R.string.test_start), filled = false) { WakeWordService.test(context) }
    }
    if (listening) Words(stringResource(R.string.test_hint))
    Pill(stringResource(R.string.hide_notice), filled = false) { context.open(Notices.listeningSettings(context)) }
    Words(stringResource(R.string.hide_notice_hint))
    Choice(
        stringResource(R.string.sensitivity),
        listOf(
            Sensitivity.STRICT to stringResource(R.string.strict),
            Sensitivity.NORMAL to stringResource(R.string.normal),
            Sensitivity.LOOSE to stringResource(R.string.loose),
        ),
        store.sensitivity,
    ) {
        store.sensitivity = it
        apply()
    }
}

@SuppressLint("MissingPermission") // the list appears only with the permission
@Composable
private fun CarField(store: Store, refresh: Int, askBluetooth: () -> Unit) {
    val context = LocalContext.current
    val allowed = remember(refresh) { context.has(Manifest.permission.BLUETOOTH_CONNECT) }
    val control = PhoneControlService.instance
    val car = store.car
    val name = store.carName

    if (name == null) {
        Words(stringResource(R.string.car_none))
    } else {
        Big(name)
        Words(
            stringResource(if (car.connected) R.string.car_connected else R.string.car_disconnected) + ", " +
                stringResource(if (car.serverOn) R.string.server_on else R.string.server_off),
        )
        Words(stringResource(R.string.car_rule, name))
    }
    Need(
        stringResource(R.string.bluetooth),
        stringResource(if (allowed) R.string.allowed else R.string.missing),
        if (allowed) null else stringResource(R.string.allow),
        askBluetooth,
    )
    ControlNeed()
    if (control != null) {
        Pills {
            Pill(stringResource(R.string.server_start)) { control.runServer(ServerCommand.START) }
            Pill(stringResource(R.string.server_stop), filled = false) { control.runServer(ServerCommand.STOP) }
        }
        Words(stringResource(R.string.server_hint))
    }
    Choice(
        stringResource(R.string.without_car),
        listOf(5, 10, 30).map { it to stringResource(R.string.minutes, it) },
        store.minutesWithoutCar,
    ) {
        store.minutesWithoutCar = it
        control?.followCarRule()
    }
    Choice(
        stringResource(R.string.open_headunit),
        listOf(true to stringResource(R.string.on), false to stringResource(R.string.off)),
        store.openHeadunit,
    ) { store.openHeadunit = it }
    if (allowed) {
        Big(stringResource(R.string.choose_car))
        Words(stringResource(R.string.choose_car_hint))
        val devices = remember(refresh) {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
                .map { it.address to (it.name ?: it.address) }
                .sortedBy { it.second.lowercase() }
        }
        Pills {
            for ((address, label) in devices) {
                Pill(label, filled = address == store.carAddress) {
                    store.carAddress = address
                    store.carName = label
                    store.car = CarState(bootCount = store.car.bootCount)
                }
            }
        }
    }
}

@Composable
private fun BatteryField(store: Store) {
    val context = LocalContext.current
    val totals = store.totals
    val percent = totals.percentPerDay()
    val running = WakeWordService.running && store.trialEndsAt > System.currentTimeMillis()

    if (percent != null) {
        Big(stringResource(R.string.battery_result, number(percent)))
        Words(stringResource(R.string.battery_result_hint))
    }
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

@Composable
private fun LogField() {
    val context = LocalContext.current
    Words(stringResource(R.string.log_hint))
    if (EventLog.lines.isEmpty()) {
        Words(stringResource(R.string.log_empty))
        return
    }
    val store = remember { Store.of(context) }
    Pills {
        Pill(stringResource(R.string.log_share)) {
            val totals = store.totals
            val summary = "Akku: ${totals.percentPerDay()?.let(::number) ?: "?"} % am Tag " +
                "(${hours(totals.listenMs)} h Lauschen, ${hours(totals.idleMs)} h Pause)"
            val text = (listOf(summary) + EventLog.lines).joinToString("\n")
            context.open(
                Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null),
            )
        }
        Pill(stringResource(R.string.log_clear), filled = false) { EventLog.clear(context) }
    }
    Words(EventLog.lines.joinToString("\n"))
}

@Composable
internal fun ControlNeed() {
    val context = LocalContext.current
    val on = PhoneControlService.instance != null
    Need(
        stringResource(R.string.control),
        stringResource(if (on) R.string.allowed else R.string.missing),
        if (on) null else stringResource(R.string.open_settings),
    ) { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    if (!on) {
        Words(stringResource(R.string.control_hint))
        Pill(stringResource(R.string.app_info), filled = false) {
            context.open(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        }
    }
}

fun isEvening(time: LocalTime): Boolean = time.hour >= 20 || time.hour < 7

private fun number(value: Double) = String.format(Locale.GERMANY, "%.1f", value)

private fun hours(millis: Long) = number(millis / 3_600_000.0)

internal fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

internal fun Context.open(intent: Intent) = try {
    startActivity(intent)
} catch (_: ActivityNotFoundException) {
    EventLog.add(this, "Nicht verfügbar: ${intent.action}")
}
