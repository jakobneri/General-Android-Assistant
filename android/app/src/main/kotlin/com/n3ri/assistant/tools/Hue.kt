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
        "schalten das Licht auch an.",
    parameters = parameters(
        "target" to parameter("string", "Name der Lampe oder des Raums, oder „alle“"),
        "on" to parameter("boolean", "true schaltet an, false schaltet aus"),
        "brightness" to parameter("integer", "Helligkeit in Prozent").put("minimum", 1).put("maximum", 100),
        "color" to parameter("string", "Farbe als #rrggbb"),
        "kelvin" to parameter("integer", "Weißton, 2000 ist warm, 6500 ist kalt").put("minimum", 2000).put("maximum", 6500),
    ),
    required = listOf("target"),
) { (context, arguments) ->
    val change = lightChange(arguments)
    Hue.of(context).use { bridge ->
        val home = bridge.read()
        val (name, type, id) = lightTarget(home, arguments.need("target"))
        bridge.put(type, id, change)
        "$name: ${if (change.getJSONObject("on").getBoolean("on")) "an" else "aus"}" +
            arguments.text("brightness")?.let { ", $it %" }.orEmpty() + "."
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
        val scenes = bridge.read().scenes
        val inRoom = arguments.text("room")?.let { room -> match(scenes, room) { it.room } } ?: scenes
        val named = match(inRoom, arguments.need("scene")) { it.name }
        val scene = named.singleOrNull() ?: matchOne(named.ifEmpty { inRoom }, arguments.need("scene"), "Eine Szene") { "${it.name} (${it.room})" }
        bridge.put("scene", scene.id, JSONObject().put("recall", JSONObject().put("action", "active")))
        "Die Szene ${scene.name} in ${scene.room} ist an."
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

internal fun lightChange(arguments: JSONObject): JSONObject {
    val brightness = arguments.opt("brightness") as? Number
    val color = arguments.text("color")
    val kelvin = arguments.opt("kelvin") as? Number
    val looks = brightness != null || color != null || kelvin != null
    if (!looks && !arguments.has("on")) throw ToolProblem("Sag, was sich ändern soll: an, aus, Helligkeit oder Farbe.")
    val on = if (arguments.has("on")) arguments.needSwitch() else true
    val change = JSONObject().put("on", JSONObject().put("on", on))
    if (!on) return change
    if (brightness != null) change.put("dimming", JSONObject().put("brightness", brightness.toDouble().coerceIn(1.0, 100.0)))
    if (color != null) change.put("color", JSONObject().put("xy", xyOf(color)))
    if (color == null && kelvin != null) {
        change.put("color_temperature", JSONObject().put("mirek", (1_000_000 / kelvin.toDouble().coerceIn(2_000.0, 6_500.0)).toInt()))
    }
    return change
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
