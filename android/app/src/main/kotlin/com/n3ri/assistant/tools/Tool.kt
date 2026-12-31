package com.n3ri.assistant.tools

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** What an AI client may do with a tool. */
enum class Mode { OFF, ASK, ALLOW }

/** Ends a tool with a reason that the AI client and the owner can read. */
class ToolProblem(message: String) : Exception(message)

/** One phone function. [run] works outside the main thread and returns what really happened. */
class Tool(
    val name: String,
    val title: String,
    val description: String,
    val mode: Mode = Mode.ALLOW,
    val readOnly: Boolean = false,
    val parameters: JSONObject = JSONObject(),
    val required: List<String> = emptyList(),
    val run: (Context, JSONObject) -> String,
) {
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

fun parameter(type: String, description: String): JSONObject = JSONObject().put("type", type).put("description", description)
