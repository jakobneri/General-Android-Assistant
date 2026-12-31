package com.n3ri.assistant.tools

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.abs
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

enum class HueState { MISSING, SEARCHING, PRESS_BUTTON, PAIRED, NOT_FOUND, NOT_PRESSED }

/** The Hue Bridge of the owner: search, pairing and access. */
@SuppressLint("StaticFieldLeak") // application context
class Hue private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("hue", Context.MODE_PRIVATE)
    var state by mutableStateOf(if (prefs.contains("key")) HueState.PAIRED else HueState.MISSING)
        private set

    /** Waits up to 40 seconds for the button on the bridge. */
    fun pair() {
        if (state == HueState.SEARCHING || state == HueState.PRESS_BUTTON) return
        state = HueState.SEARCHING
        thread {
            state = try {
                val (id, address) = search().first()
                val bridge = HueBridge(address)
                state = HueState.PRESS_BUTTON
                val key = (1..20).firstNotNullOfOrNull { bridge.pair() ?: null.also { Thread.sleep(2_000) } }
                if (key == null) {
                    HueState.NOT_PRESSED
                } else {
                    prefs.edit { putString("id", id).putString("address", address).putString("key", key).putString("pin", bridge.fingerprint) }
                    HueState.PAIRED
                }
            } catch (_: Exception) {
                HueState.NOT_FOUND
            }
        }
    }

    fun forget() {
        prefs.edit { clear() }
        state = HueState.MISSING
    }

    fun <R> use(work: (HueBridge) -> R): R {
        val key = prefs.getString("key", null) ?: throw ToolProblem("Die Hue Bridge ist in der App „Assistant“ noch nicht verbunden.")
        val address = prefs.getString("address", null).orEmpty()
        val pin = prefs.getString("pin", null)
        return try {
            work(HueBridge(address, key, pin))
        } catch (_: IOException) {
            // The router can give the bridge a new address.
            val moved = runCatching { search().toMap()[prefs.getString("id", null)] }.getOrNull()
            if (moved == null || moved == address) throw ToolProblem(AWAY)
            try {
                work(HueBridge(moved, key, pin)).also { prefs.edit { putString("address", moved) } }
            } catch (_: IOException) {
                throw ToolProblem(AWAY)
            }
        }
    }

    /** Service of Philips Hue that names the bridges in the same network: ID and address. */
    private fun search(): List<Pair<String, String>> {
        val http = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
        val text = http.newCall(Request.Builder().url("https://discovery.meethue.com/").build()).execute().use { it.body.string() }
        return JSONArray(text).objects().map { it.getString("id") to it.getString("internalipaddress") }
            .filter { (_, address) -> Regex("[0-9.]+").matches(address) }
    }

    companion object {
        private const val AWAY = "Hue Bridge nicht erreichbar. Das Handy muss im selben WLAN sein, unterwegs geht es noch nicht."
        @Volatile private var instance: Hue? = null

        fun of(context: Context): Hue = instance ?: synchronized(this) {
            instance ?: Hue(context.applicationContext).also { instance = it }
        }
    }
}

val hueList = Tool(
    name = "hue_list",
    title = "Hue anzeigen",
    description = "Nennt Räume, Lampen, Szenen und Automatisierungen von Philips Hue mit ihrem Zustand.",
    readOnly = true,
) { (context) -> Hue.of(context).use { it.read().describe() } }

val hueLightSet = Tool(
    name = "hue_light_set",
    title = "Hue-Licht",
    description = "Schaltet eine Lampe, einen Raum oder alle Lampen und stellt Helligkeit und Farbe ein. Helligkeit und Farbe " +
        "schalten das Licht auch an. Für „heller“ oder „dunkler“ gibt es brightness_change, das lässt ausgeschaltete Lampen aus.",
    parameters = parameters(
        "target" to parameter("string", "Name der Lampe oder des Raums, oder „alle“"),
        "on" to parameter("boolean", "true schaltet an, false schaltet aus"),
        "brightness" to parameter("integer", "Helligkeit in Prozent").put("minimum", 1).put("maximum", 100),
        "brightness_change" to parameter("integer", "Heller oder dunkler um so viele Prozentpunkte, zum Beispiel 5 oder -20")
            .put("minimum", -100).put("maximum", 100),
        "color" to parameter("string", "Farbe als #rrggbb"),
        "kelvin" to parameter("integer", "Weißton, 2000 ist warm, 6500 ist kalt").put("minimum", 2000).put("maximum", 6500),
    ),
    required = listOf("target"),
) { (context, arguments) ->
    val change = lightChange(arguments)
    Hue.of(context).use { bridge ->
        val home = bridge.read()
        val (name, type, id) = lightTarget(home, arguments.need("target"))
        val note = streamNote(home, lampsOf(home, id))
        bridge.put(type, id, change)
        val on = change.optJSONObject("on")?.getBoolean("on")
        listOfNotNull(
            on?.let { if (it) "an" else "aus" },
            arguments.text("brightness")?.takeIf { on == true }?.let { "$it %" },
            change.optJSONObject("dimming_delta")?.let {
                "${it.getInt("brightness_delta")} Prozentpunkte ${if (it.getString("action") == "up") "heller" else "dunkler"}"
            },
        ).joinToString(prefix = "$name: ", postfix = ".") + note
    }
}

val hueSceneStart = Tool(
    name = "hue_scene_start",
    title = "Hue-Szene",
    description = "Startet eine Szene von Philips Hue.",
    parameters = parameters(
        "scene" to parameter("string", "Name der Szene"),
        "room" to parameter("string", "Name des Raums, falls es die Szene mehrmals gibt"),
    ),
    required = listOf("scene"),
) { (context, arguments) ->
    Hue.of(context).use { bridge ->
        val home = bridge.read()
        val scenes = home.scenes
        val inRoom = arguments.text("room")?.let { room -> match(scenes, room) { it.room } } ?: scenes
        val named = match(inRoom, arguments.need("scene")) { it.name }
        val scene = named.singleOrNull() ?: matchOne(named.ifEmpty { inRoom }, arguments.need("scene"), "Eine Szene") { "${it.name} (${it.room})" }
        val note = streamNote(home, home.rooms.find { it.name == scene.room }?.lamps.orEmpty())
        bridge.put("scene", scene.id, JSONObject().put("recall", JSONObject().put("action", "active")))
        "Die Szene ${scene.name} in ${scene.room} ist an.$note"
    }
}

val hueAutomationSet = Tool(
    name = "hue_automation_set",
    title = "Hue-Automatisierung",
    description = "Schaltet eine vorhandene Automatisierung aus der Hue-App an oder aus.",
    parameters = parameters(
        "name" to parameter("string", "Name der Automatisierung"),
        "on" to parameter("boolean", "true schaltet an, false schaltet aus"),
    ),
    required = listOf("name", "on"),
) { (context, arguments) ->
    val on = arguments.needSwitch()
    Hue.of(context).use { bridge ->
        val rule = matchOne(bridge.read().rules, arguments.need("name"), "Eine Automatisierung") { it.name }
        bridge.put("behavior_instance", rule.id, JSONObject().put("enabled", on))
        "Die Automatisierung ${rule.name} ist ${if (on) "an" else "aus"}."
    }
}

val hueStreamingStop = Tool(
    name = "hue_streaming_stop",
    title = "Hue Entertainment beenden",
    description = "Beendet die Lichtsteuerung durch Hue Entertainment, zum Beispiel Hue Sync am PC oder Fernseher. Nur benutzen, " +
        "wenn der Nutzer das ausdrücklich möchte.",
    mode = Mode.ASK,
) { (context) ->
    Hue.of(context).use { bridge ->
        val streams = bridge.read().streams
        if (streams.isEmpty()) throw ToolProblem("Hue Entertainment läuft gerade nicht.")
        streams.forEach { bridge.put("entertainment_configuration", it.id, JSONObject().put("action", "stop")) }
        Thread.sleep(STREAM_CHECK_MS)
        if (bridge.read().streams.isNotEmpty()) {
            throw ToolProblem("Hue Entertainment läuft noch oder wieder. Beende es in dem Programm, das es gestartet hat, zum Beispiel Hue Sync.")
        }
        "Beendet: ${streams.joinToString { it.name }}. Das Programm am PC oder Fernseher kann es wieder starten."
    }
}

private const val STREAM_CHECK_MS = 2_000L

private fun lampsOf(home: HueHome, id: String): Set<String> = when (id) {
    home.everything -> home.lamps.map { it.id }.toSet()
    else -> home.rooms.find { it.group == id }?.lamps ?: setOf(id)
}

/** Ends the tool if a stream controls all [lamps]. Otherwise a sentence about the lamps that do not follow, or nothing. */
internal fun streamNote(home: HueHome, lamps: Set<String>): String {
    val busy = home.lamps.filter { it.id in lamps && it.id in home.streamed }
    if (busy.isEmpty()) return ""
    val names = busy.joinToString { it.name }
    if (busy.size == lamps.size) {
        throw ToolProblem(
            "Nichts geändert: Hue Entertainment, zum Beispiel Hue Sync, steuert gerade $names und überschreibt jeden Befehl. " +
                "Frag den Nutzer, ob es enden soll. Dafür gibt es hue_streaming_stop.",
        )
    }
    return " Ohne Wirkung bei $names: Diese Lampen steuert gerade Hue Entertainment, zum Beispiel Hue Sync."
}

internal fun lightChange(arguments: JSONObject): JSONObject {
    val brightness = arguments.opt("brightness") as? Number
    val step = (arguments.opt("brightness_change") as? Number)?.toInt()?.coerceIn(-100, 100)?.takeIf { it != 0 }
    val color = arguments.text("color")
    val kelvin = arguments.opt("kelvin") as? Number
    if (step != null) {
        if (brightness != null || arguments.has("on")) throw ToolProblem("„brightness_change“ geht nicht zusammen mit „brightness“ oder „on“.")
        val delta = JSONObject().put("action", if (step > 0) "up" else "down").put("brightness_delta", abs(step))
        return JSONObject().put("dimming_delta", delta).withColor(color, kelvin)
    }
    val looks = brightness != null || color != null || kelvin != null
    if (!looks && !arguments.has("on")) throw ToolProblem("Sag, was sich ändern soll: an, aus, Helligkeit oder Farbe.")
    val on = if (arguments.has("on")) arguments.needSwitch() else true
    val change = JSONObject().put("on", JSONObject().put("on", on))
    if (!on) return change
    if (brightness != null) change.put("dimming", JSONObject().put("brightness", brightness.toDouble().coerceIn(1.0, 100.0)))
    return change.withColor(color, kelvin)
}

private fun JSONObject.withColor(color: String?, kelvin: Number?): JSONObject = apply {
    if (color != null) put("color", JSONObject().put("xy", xyOf(color)))
    if (color == null && kelvin != null) {
        put("color_temperature", JSONObject().put("mirek", (1_000_000 / kelvin.toDouble().coerceIn(2_000.0, 6_500.0)).toInt()))
    }
}

/** Name, type and ID. A room wins over a lamp with the same name. */
internal fun lightTarget(home: HueHome, wanted: String): Triple<String, String, String> {
    if (wanted.trim().lowercase() in setOf("alle", "alles", "all", "alle lampen")) {
        return Triple("Alle Lampen", "grouped_light", home.everything ?: throw ToolProblem("Die Hue Bridge kennt keine Gruppe mit allen Lampen."))
    }
    val rooms = home.rooms.map { Triple(it.name, "grouped_light", it.group) }
    val lamps = home.lamps.map { Triple(it.name, "light", it.id) }
    val exact = (rooms + lamps).firstOrNull { it.first.equals(wanted.trim(), ignoreCase = true) }
    return exact ?: matchOne(rooms + lamps, wanted, "Eine Lampe oder einen Raum") { it.first }
}
