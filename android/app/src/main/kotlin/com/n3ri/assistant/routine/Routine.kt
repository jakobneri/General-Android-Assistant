package com.n3ri.assistant.routine

import com.n3ri.assistant.tools.TOOLS
import com.n3ri.assistant.tools.Tool
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** A tool with its arguments. */
class Action(val tool: String, val arguments: JSONObject) {
    fun describe(): String {
        val values = arguments.keys().asSequence().map { spoken(arguments.get(it)) }.joinToString()
        return (TOOLS.find { it.name == tool }?.title ?: tool) + if (values.isEmpty()) "" else ": $values"
    }

    private fun spoken(value: Any) = when (value) {
        true -> "an"
        false -> "aus"
        is JSONArray -> List(value.length()) { value.get(it) }.joinToString(" ")
        else -> value.toString()
    }
}

sealed interface Trigger {
    fun describe(): String
    fun toJson(): JSONObject

    data class Device(val address: String, val device: String, val connects: Boolean) : Trigger {
        override fun describe() = "Wenn sich $device ${if (connects) "verbindet" else "trennt"}"
        override fun toJson(): JSONObject = JSONObject().put("address", address).put("device", device).put("connects", connects)
    }

    /** Without [days] it is every day. */
    data class Time(val time: LocalTime, val days: Set<DayOfWeek>) : Trigger {
        override fun describe() = "Um $time Uhr, " + when (days.size) {
            0, 7 -> "jeden Tag"
            else -> days.sorted().joinToString { it.getDisplayName(TextStyle.FULL, Locale.GERMAN) }
        }
        override fun toJson(): JSONObject = JSONObject().put("time", time.toString()).put("days", JSONArray(days.map { it.value }))
    }

    companion object {
        fun from(data: JSONObject): Trigger = if (data.has("time")) {
            val days = data.getJSONArray("days")
            Time(LocalTime.parse(data.getString("time")), List(days.length()) { DayOfWeek.of(days.getInt(it)) }.toSet())
        } else {
            Device(data.getString("address"), data.getString("device"), data.getBoolean("connects"))
        }
    }
}

/**
 * An Automation of the spec. Without a [trigger] it starts only by a tap. If an AI client wrote it ([byClient]), the
 * modes of the tools stay in force each time that it runs.
 */
data class Routine(
    val id: String,
    val name: String,
    val trigger: Trigger?,
    val actions: List<Action>,
    val on: Boolean = true,
    val inWidget: Boolean = true,
    val byClient: Boolean = false,
) {
    fun startsOn(address: String, connects: Boolean) = 
        on && trigger is Trigger.Device && trigger.address == address && trigger.connects == connects

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("on", on).put("inWidget", inWidget).put("byClient", byClient)
        .put("trigger", trigger?.toJson())
        .put("actions", JSONArray(actions.map { JSONObject().put("tool", it.tool).put("arguments", it.arguments) }))

    companion object {
        fun from(data: JSONObject): Routine {
            val actions = data.getJSONArray("actions")
            return Routine(
                data.getString("id"), data.getString("name"),
                data.optJSONObject("trigger")?.let(Trigger::from),
                List(actions.length()) { actions.getJSONObject(it) }.map { Action(it.getString("tool"), it.getJSONObject("arguments")) },
                data.getBoolean("on"), data.getBoolean("inWidget"), data.optBoolean("byClient"),
            )
        }

        fun list(text: String): List<Routine> = JSONArray(text).let { all -> List(all.length()) { from(all.getJSONObject(it)) } }

        fun text(routines: List<Routine>) = JSONArray(routines.map { it.toJson() }).toString()
    }
}

/**
 * The arguments of [tool] from the inputs in the editor: Boolean, String or a set of strings for each parameter.
 * Null if a required one is missing or a number is no number.
 */
fun argumentsOf(tool: Tool, inputs: Map<String, Any>): JSONObject? {
    val arguments = JSONObject()
    for (name in tool.parameters.keys()) {
        val value: Any? = when (val input = inputs[name]) {
            is String -> input.trim().ifEmpty { null }?.let {
                if (tool.parameters.getJSONObject(name).getString("type") == "integer") it.toIntOrNull() ?: return null else it
            }
            is Set<*> -> input.ifEmpty { null }?.let { JSONArray(it) }
            else -> input
        }
        if (value == null && name in tool.required) return null
        if (value != null) arguments.put(name, value)
    }
    return arguments
}
