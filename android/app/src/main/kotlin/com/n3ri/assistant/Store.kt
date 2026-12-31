package com.n3ri.assistant

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.n3ri.assistant.battery.BatteryTotals
import com.n3ri.assistant.car.CarState

enum class Sensitivity(val score: Float, val threshold: Float) {
    STRICT(1.0f, 0.45f),
    NORMAL(1.0f, 0.35f),
    LOOSE(2.5f, 0.1f),
}

enum class StartMethod { ASSIST, TAP }

/** Settings and state that must survive a restart. Reads in a composable follow each write. */
class Store private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("store", Context.MODE_PRIVATE)
    private var revision by mutableIntStateOf(0)

    var wakeOn: Boolean by Pref({ getBoolean("wakeOn", false) }, { putBoolean("wakeOn", it) })
    var sensitivity: Sensitivity by Pref(
        { Sensitivity.entries[getInt("sensitivity", Sensitivity.NORMAL.ordinal)] },
        { putInt("sensitivity", it.ordinal) },
    )
    var startMethod: StartMethod by Pref(
        { StartMethod.entries.getOrElse(getInt("startMethod", 0)) { StartMethod.ASSIST } },
        { putInt("startMethod", it.ordinal) },
    )
    var carAddress: String? by Pref({ getString("carAddress", null) }, { putString("carAddress", it) })
    var carName: String? by Pref({ getString("carName", null) }, { putString("carName", it) })
    var openHeadunit: Boolean by Pref({ getBoolean("openHeadunit", true) }, { putBoolean("openHeadunit", it) })
    var minutesWithoutCar: Int by Pref({ getInt("minutesWithoutCar", 5) }, { putInt("minutesWithoutCar", it) })
    var car: CarState by Pref(
        {
            CarState(
                connected = getBoolean("car.connected", false),
                disconnectedAt = getLong("car.disconnectedAt", 0),
                serverOn = getBoolean("car.serverOn", false),
                startedAt = getLong("car.startedAt", 0),
                hold = getBoolean("car.hold", false),
                bootCount = getInt("car.bootCount", 0),
            )
        },
        {
            putBoolean("car.connected", it.connected)
            putLong("car.disconnectedAt", it.disconnectedAt)
            putBoolean("car.serverOn", it.serverOn)
            putLong("car.startedAt", it.startedAt)
            putBoolean("car.hold", it.hold)
            putInt("car.bootCount", it.bootCount)
        },
    )
    var trialEndsAt: Long by Pref({ getLong("trialEndsAt", 0) }, { putLong("trialEndsAt", it) })
    var totals: BatteryTotals by Pref(
        {
            BatteryTotals(
                listenMs = getLong("trial.listenMs", 0),
                listenUah = getLong("trial.listenUah", 0),
                idleMs = getLong("trial.idleMs", 0),
                idleUah = getLong("trial.idleUah", 0),
                capacityUah = getLong("trial.capacityUah", 0),
            )
        },
        {
            putLong("trial.listenMs", it.listenMs)
            putLong("trial.listenUah", it.listenUah)
            putLong("trial.idleMs", it.idleMs)
            putLong("trial.idleUah", it.idleUah)
            putLong("trial.capacityUah", it.capacityUah)
        },
    )

    private inner class Pref<T>(
        private val read: android.content.SharedPreferences.() -> T,
        private val write: android.content.SharedPreferences.Editor.(T) -> Unit,
    ) {
        operator fun getValue(owner: Any?, property: kotlin.reflect.KProperty<*>): T {
            revision
            return prefs.read()
        }

        operator fun setValue(owner: Any?, property: kotlin.reflect.KProperty<*>, value: T) {
            prefs.edit { write(value) }
            revision++
        }
    }

    companion object {
        @Volatile private var instance: Store? = null

        fun of(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(context.applicationContext).also { instance = it }
        }
    }
}
