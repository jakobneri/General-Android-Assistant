package com.n3ri.assistant.tools

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.provider.Settings
import android.telephony.TelephonyManager
import com.n3ri.assistant.EventLog
import kotlin.concurrent.thread

private const val SETTINGS = "com.android.settings"

/** Android does not let an app switch these, so the accessibility service taps the switch in the settings. */
private class Radio(val name: String, val page: String, val label: Regex, val isOn: (Context) -> Boolean)

private val WIFI = Radio("WLAN", Settings.ACTION_WIFI_SETTINGS, Regex("(?i).*(wlan|wi-?fi).*")) {
    it.getSystemService(WifiManager::class.java).isWifiEnabled
}
private val BLUETOOTH = Radio("Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS, Regex("(?i).*bluetooth.*")) {
    it.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true
}

val wifiSet = Tool(
    name = "wifi_set",
    title = "WLAN",
    description = "Schaltet das WLAN des Handys an oder aus. Das Handy muss entsperrt sein.",
    parameters = parameters("on" to parameter("boolean", "true schaltet an, false schaltet aus")),
    required = listOf("on"),
) { (context, arguments, confirm) ->
    val on = arguments.needSwitch()
    when {
        WIFI.isOn(context) == on -> "Das WLAN ist schon ${state(on)}."
        on -> switch(context, WIFI, true)
        else -> {
            if (!hasMobileData(context)) confirm("WLAN ist die einzige Internetverbindung. Danach erreicht Claude das Handy nicht mehr.")
            // The answer must leave before the connection ends.
            thread {
                Thread.sleep(1_500)
                val result = try {
                    switch(context, WIFI, false)
                } catch (problem: ToolProblem) {
                    problem.message.orEmpty()
                }
                EventLog.add(context, result)
            }
            "Das WLAN geht gleich aus. Weil die Verbindung dabei wechselt, kommt keine Bestätigung mehr."
        }
    }
}

val bluetoothSet = Tool(
    name = "bluetooth_set",
    title = "Bluetooth",
    description = "Schaltet Bluetooth am Handy an oder aus. Das Handy muss entsperrt sein.",
    parameters = parameters("on" to parameter("boolean", "true schaltet an, false schaltet aus")),
    required = listOf("on"),
) { (context, arguments) ->
    val on = arguments.needSwitch()
    if (BLUETOOTH.isOn(context) == on) "Bluetooth ist schon ${state(on)}." else switch(context, BLUETOOTH, on)
}

private fun switch(context: Context, radio: Radio, on: Boolean): String {
    Screen.use(context, Intent(radio.page), SETTINGS) {
        val switch = await { radioSwitch(it, radio.label, !on) } ?: fail("Der Schalter für ${radio.name} ist nicht zu finden.")
        tap(switch)
        await { true.takeIf { radio.isOn(context) == on } } ?: fail("${radio.name} ließ sich nicht umschalten.")
    }
    return "${radio.name} ist ${state(on)}."
}

/** The switch whose row has the name. The state must fit too, because other rows can mention the name. */
internal fun <T> radioSwitch(views: List<Seen<T>>, label: Regex, checked: Boolean): Seen<T>? = views
    .filter { view -> view.all().count { it.isSwitch } == 1 && view.all().any { it.text?.matches(label) == true } }
    .minByOrNull { it.all().count() }
    ?.all()?.first { it.isSwitch }
    ?.takeIf { it.checked == checked }

private fun state(on: Boolean) = if (on) "an" else "aus"

@SuppressLint("MissingPermission") // ACCESS_NETWORK_STATE is enough, and Android grants it without a question
private fun hasMobileData(context: Context) = context.getSystemService(TelephonyManager::class.java).run {
    simState == TelephonyManager.SIM_STATE_READY && isDataEnabled
}
