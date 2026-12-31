package com.n3ri.assistant.routine

import com.n3ri.assistant.tools.TOOLS
import com.n3ri.assistant.tools.Tool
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

data class Trigger(val address: String, val device: String, val connects: Boolean)

/** An Automation of the spec. Without a [trigger] it starts only by a tap. */
data class Routine(
    val id: String,
    val name: String,
    val trigger: Trigger?,
    val actions: List<Action>,
    val on: Boolean = true,
    val inWidget: Boolean = true,
) {
    fun startsOn(address: String, connects: Boolean) = on && trigger?.address == address && trigger.connects == connects

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("on", on).put("inWidget", inWidget)
        .put("trigger", trigger?.let { JSONObject().put("address", it.address).put("device", it.device).put("connects", it.connects) })
        .put("actions", JSONArray(actions.map { JSONObject().put("tool", it.tool).put("arguments", it.arguments) }))

    companion object {
        fun from(data: JSONObject): Routine {
            val actions = data.getJSONArray("actions")
            return Routine(
                data.getString("id"), data.getString("name"),
                data.optJSONObject("trigger")?.let { Trigger(it.getString("address"), it.getString("device"), it.getBoolean("connects")) },
                List(actions.length()) { actions.getJSONObject(it) }.map { Action(it.getString("tool"), it.getJSONObject("arguments")) },
                data.getBoolean("on"), data.getBoolean("inWidget"),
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
