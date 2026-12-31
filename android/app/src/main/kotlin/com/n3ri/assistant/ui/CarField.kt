package com.n3ri.assistant.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.n3ri.assistant.PhoneControlService
import com.n3ri.assistant.R
import com.n3ri.assistant.Store
import com.n3ri.assistant.car.CarState
import com.n3ri.assistant.car.ServerCommand

/** The car, the Head Unit Server and the rule that connects them. */
@Composable
internal fun CarField(refresh: Int) {
    val context = LocalContext.current
    val store = remember { Store.of(context) }
    val control = PhoneControlService.instance
    val name = store.carName

    if (name != null) Words("$name: ${carState(store)}")
    Need(Right.BLUETOOTH, refresh)
    Need(Right.CONTROL, refresh)
    if (control != null) {
        Pills {
            Pill(stringResource(R.string.server_start), filled = !store.car.serverOn) { control.runServer(ServerCommand.START) }
            Pill(stringResource(R.string.server_stop), filled = store.car.serverOn) { control.runServer(ServerCommand.STOP) }
        }
    }
    Words(if (name == null) stringResource(R.string.car_choose_first) else stringResource(R.string.car_rule, name))
    if (Right.BLUETOOTH.granted(context)) {
        Fold(stringResource(R.string.choose_car), name ?: stringResource(R.string.car_none)) { Cars(store, refresh) }
    }
    Fold(stringResource(R.string.without_car), stringResource(R.string.without_car_state, store.minutesWithoutCar)) {
        Pills {
            for (minutes in listOf(5, 10, 30)) {
                Pill(stringResource(R.string.minutes, minutes), filled = minutes == store.minutesWithoutCar) {
                    store.minutesWithoutCar = minutes
                    control?.followCarRule()
                }
            }
        }
    }
    Switch(stringResource(R.string.open_headunit), store.openHeadunit, stringResource(R.string.open_headunit_hint)) { store.openHeadunit = it }
}

@SuppressLint("MissingPermission") // the list appears only with the permission
@Composable
private fun Cars(store: Store, refresh: Int) {
    val context = LocalContext.current
    val devices = remember(refresh) {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
            .map { it.address to (it.name ?: it.address) }
            .sortedBy { it.second.lowercase() }
    }
    Words(stringResource(R.string.choose_car_hint))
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
