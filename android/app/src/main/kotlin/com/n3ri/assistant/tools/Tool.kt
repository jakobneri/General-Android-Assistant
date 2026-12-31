package com.n3ri.assistant.tools

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** What an AI client may do with a tool. */
enum class Mode { OFF, ASK, ALLOW }

/** Ends a tool with a reason that the AI client and the owner can read. */
class ToolProblem(message: String) : Exception(message)

/** [confirm] shows the text on the phone and ends the tool with a [ToolProblem] if the owner does not say yes. */
data class ToolCall(val context: Context, val arguments: JSONObject, val confirm: (String) -> Unit)

/** One phone function. [run] works outside the main thread and returns what really happened. */
class Tool(
    val name: String,
    val title: String,
    val description: String,
    val mode: Mode = Mode.ALLOW,
    val readOnly: Boolean = false,
    val parameters: JSONObject = JSONObject(),
    val required: List<String> = emptyList(),
    /** Calls and messages: the tool itself asks the owner with the exact target, and the owner cannot switch that off. */
    val alwaysAsks: Boolean = false,
    /** The result has private texts of other people. The log keeps only that the tool ran. */
    val privateResult: Boolean = false,
    /** False for tools that make no sense as an action of an automation or that change automations. */
    val inRoutines: Boolean = true,
    val run: (ToolCall) -> String,
) {
    val modes: List<Mode> get() = if (alwaysAsks) listOf(Mode.OFF, Mode.ASK) else Mode.entries

    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("title", title)
        .put("description", description)
        .put(
            "inputSchema",
            JSONObject()
                .put("type", "object")
                .put("properties", parameters)
                .put("required", JSONArray(required))
                .put("additionalProperties", false),
        )
        .put(
            "annotations",
            JSONObject().put("title", title).put("readOnlyHint", readOnly).put("destructiveHint", false).put("openWorldHint", false),
        )
}

fun parameters(vararg entries: Pair<String, JSONObject>) = JSONObject().apply { entries.forEach { (name, schema) -> put(name, schema) } }

/** A text argument, or null if it is missing or empty. */
fun JSONObject.text(name: String): String? = optString(name).trim().takeIf { it.isNotEmpty() && !isNull(name) }

fun JSONObject.need(name: String): String = text(name) ?: throw ToolProblem("„$name“ fehlt.")

fun JSONObject.needSwitch(name: String = "on"): Boolean =
    opt(name) as? Boolean ?: throw ToolProblem("„$name“ muss true oder false sein.")

fun parameter(type: String, description: String): JSONObject = JSONObject().put("type", type).put("description", description)
