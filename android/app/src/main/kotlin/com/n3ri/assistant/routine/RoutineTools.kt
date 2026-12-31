package com.n3ri.assistant.routine

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import com.n3ri.assistant.link.LinkSettings
import com.n3ri.assistant.link.Secrets
import com.n3ri.assistant.tools.Mode
import com.n3ri.assistant.tools.TOOLS
import com.n3ri.assistant.tools.Tool
import com.n3ri.assistant.tools.ToolProblem
import com.n3ri.assistant.tools.matchOne
import com.n3ri.assistant.tools.need
import com.n3ri.assistant.tools.needSwitch
import com.n3ri.assistant.tools.objects
import com.n3ri.assistant.tools.parameter
import com.n3ri.assistant.tools.parameters
import com.n3ri.assistant.tools.parseDays
import com.n3ri.assistant.tools.parseTime
import com.n3ri.assistant.tools.text
import org.json.JSONArray
import org.json.JSONObject

private const val MAX_ACTIONS = 8
private const val MAX_NAME = 40
private const val MAX_QUESTION = 1_200

val routineList = Tool(
    name = "routine_list",
    title = "Abläufe anzeigen",
    description = "Nennt die Abläufe in der App mit ID, Auslöser und Aktionen. Abläufe laufen auf dem Handy ohne Claude und ohne Internet.",
    readOnly = true,
    privateResult = true,
    inRoutines = false,
) { (context) ->
    val all = Routines.of(context).all
    if (all.isEmpty()) "Es gibt noch keinen Ablauf." else all.joinToString("\n\n") { "ID ${it.id}\n${it.summary()}" }
}

val routineSave = Tool(
    name = "routine_save",
    title = "Ablauf speichern",
    description = "Legt einen Ablauf an oder ersetzt den mit der angegebenen ID ganz. Er startet zu einer Uhrzeit („time“), mit einem " +
        "Bluetooth-Gerät („device“ und „connects“) oder ohne beides nur durch Tippen. Der Nutzer bestätigt ihn auf dem Handy.",
    mode = Mode.ASK,
    alwaysAsks = true,
    privateResult = true,
    inRoutines = false,
    parameters = parameters(
        "id" to parameter("string", "ID aus routine_list, nur zum Ändern"),
        "name" to parameter("string", "Kurzer Name"),
        "time" to parameter("string", "Uhrzeit, HH:MM"),
        "days" to parameter("array", "Wochentage zur Uhrzeit, ohne Angabe jeden Tag")
            .put("items", JSONObject().put("type", "string").put("enum", JSONArray(listOf("mo", "tu", "we", "th", "fr", "sa", "su")))),
        "device" to parameter("string", "Name des gekoppelten Bluetooth-Geräts"),
        "connects" to parameter("boolean", "true startet beim Verbinden, false beim Trennen"),
        "widget" to parameter("boolean", "true zeigt den Ablauf im Widget"),
        "actions" to parameter("array", "Aktionen in ihrer Reihenfolge, höchstens $MAX_ACTIONS").put(
            "items",
            JSONObject().put("type", "object").put("required", JSONArray(listOf("tool", "arguments"))).put(
                "properties",
                parameters(
                    "tool" to parameter("string", "Name eines anderen Werkzeugs dieses Handys, zum Beispiel hue_light_set"),
                    "arguments" to parameter("object", "Seine Argumente"),
                ),
            ),
        ),
    ),
    required = listOf("name", "actions"),
) { (context, arguments, confirm) ->
    val routines = Routines.of(context)
    val old = arguments.text("id")?.let { id -> routines.all.find { it.id == id } ?: throw ToolProblem("Es gibt keinen Ablauf mit dieser ID.") }
    val settings = LinkSettings.of(context)
    val routine = Routine(
        id = old?.id ?: Secrets.random(8),
        name = plain(arguments.need("name")).take(MAX_NAME),
        trigger = triggerOf(arguments) { pairedDevices(context) },
        actions = actionsOf(arguments.optJSONArray("actions")) { settings.mode(it) == Mode.OFF },
        inWidget = arguments.optBoolean("widget"),
        byClient = true,
    )
    if (routines.all.any { it.id != routine.id && it.name.equals(routine.name, ignoreCase = true) }) {
        throw ToolProblem("Es gibt schon einen Ablauf „${routine.name}“. Zum Ändern seine ID angeben.")
    }
    val question = (if (old == null) "Neu: " else "Ersetzt „${old.name}“ durch: ") + routine.summary()
    if (question.length > MAX_QUESTION) throw ToolProblem("Der Ablauf ist zu lang zum Bestätigen. Teile ihn auf.")
    confirm(question)
    routines.save(routine)
    "Gespeichert.\n${routine.summary()}"
}

val routineSet = Tool(
    name = "routine_set",
    title = "Ablauf an oder aus",
    description = "Schaltet den Auslöser eines Ablaufs an oder aus.",
    inRoutines = false,
    parameters = parameters(
        "name" to parameter("string", "Name des Ablaufs"),
        "on" to parameter("boolean", "true schaltet an, false schaltet aus"),
    ),
    required = listOf("name", "on"),
) { (context, arguments) ->
    val on = arguments.needSwitch()
    val routines = Routines.of(context)
    val routine = matchOne(routines.all, arguments.need("name"), "Einen Ablauf") { it.name }
    if (routine.trigger == null) throw ToolProblem("„${routine.name}“ hat keinen Auslöser und startet nur durch Tippen.")
    routines.save(routine.copy(on = on))
    "Der Ablauf „${routine.name}“ ist ${if (on) "an" else "aus"}."
}

val routineDelete = Tool(
    name = "routine_delete",
    title = "Ablauf löschen",
    description = "Löscht einen Ablauf in der App.",
    mode = Mode.ASK,
    inRoutines = false,
    parameters = parameters("name" to parameter("string", "Name des Ablaufs")),
    required = listOf("name"),
) { (context, arguments) ->
    val routines = Routines.of(context)
    val routine = matchOne(routines.all, arguments.need("name"), "Einen Ablauf") { it.name }
    routines.delete(routine.id)
    "Der Ablauf „${routine.name}“ ist gelöscht."
}

/** One line, so that a text cannot look like another action. */
private fun plain(text: String) = text.replace(Regex("[\\p{C}\\p{Z}\\s]+"), " ").trim()

internal fun Routine.summary(): String = buildString {
    append(plain(name))
    if (trigger != null && !on) append(" (aus)")
    append("\n").append(plain(trigger?.describe() ?: "Nur durch Tippen"))
    actions.forEachIndexed { index, action -> append("\n${index + 1}. ${plain(action.describe())}") }
}

internal fun triggerOf(arguments: JSONObject, devices: () -> List<Pair<String, String>>): Trigger? {
    val time = arguments.text("time")
    val device = arguments.text("device")
    if (time != null && device != null) throw ToolProblem("Ein Ablauf hat nur einen Auslöser: Uhrzeit oder Gerät.")
    if (time != null) return Trigger.Time(parseTime(time), parseDays(arguments.optJSONArray("days")))
    if (device == null) return null
    val connects = arguments.needSwitch("connects")
    val (address, name) = matchOne(devices(), device, "Ein gekoppeltes Bluetooth-Gerät") { it.second }
    return Trigger.Device(address, name, connects)
}

internal fun actionsOf(list: JSONArray?, isOff: (Tool) -> Boolean): List<Action> {
    if (list == null || list.length() !in 1..MAX_ACTIONS) throw ToolProblem("Ein Ablauf braucht 1 bis $MAX_ACTIONS Aktionen.")
    return list.objects().map { entry ->
        val name = entry.need("tool")
        val tool = TOOLS.find { it.name == name && it.inRoutines } ?: throw ToolProblem("„$name“ geht in einem Ablauf nicht.")
        if (isOff(tool)) throw ToolProblem("„${tool.title}“ ist in der App ausgeschaltet.")
        val arguments = entry.optJSONObject("arguments") ?: JSONObject()
        for (key in arguments.keys()) {
            val schema = tool.parameters.optJSONObject(key) ?: throw ToolProblem("„$name“ kennt „$key“ nicht.")
            val value = arguments.get(key)
            val fits = when (schema.getString("type")) {
                "boolean" -> value is Boolean
                "integer" -> value is Int
                "array" -> value is JSONArray
                else -> value is String
            }
            if (!fits) throw ToolProblem("„$key“ für „$name“ hat den falschen Typ.")
        }
        tool.required.find { !arguments.has(it) }?.let { throw ToolProblem("Für „$name“ fehlt „$it“.") }
        Action(name, arguments)
    }
}

/** Address and name. Empty without the permission. */
@SuppressLint("MissingPermission") // checked first
internal fun pairedDevices(context: Context): List<Pair<String, String>> =
    if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
        emptyList()
    } else {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
            .map { it.address to (it.name ?: it.address) }.sortedBy { it.second.lowercase() }
    }
