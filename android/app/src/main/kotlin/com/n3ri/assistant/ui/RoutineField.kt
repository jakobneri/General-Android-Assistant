package com.n3ri.assistant.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.n3ri.assistant.R
import com.n3ri.assistant.link.Secrets
import com.n3ri.assistant.routine.Action
import com.n3ri.assistant.routine.Routine
import com.n3ri.assistant.routine.Routines
import com.n3ri.assistant.routine.Trigger
import com.n3ri.assistant.routine.argumentsOf
import com.n3ri.assistant.routine.pairedDevices
import com.n3ri.assistant.tools.TOOLS
import com.n3ri.assistant.tools.Tool
import com.n3ri.assistant.tools.parseTime
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import org.json.JSONObject

/** List and editor of the automations. */
@Composable
internal fun RoutineField(refresh: Int) {
    val context = LocalContext.current
    val routines = remember { Routines.of(context) }
    var draft by remember { mutableStateOf<Routine?>(null) }

    draft?.let { open ->
        BackHandler { draft = null }
        key(open.id) {
            Editor(
                open, refresh,
                onSave = {
                    routines.save(it)
                    draft = null
                },
                onDelete = {
                    routines.delete(open.id)
                    draft = null
                },
                // The order changes at once, so the draft stays open.
                onUp = if (routines.all.indexOfFirst { it.id == open.id } > 0) ({ routines.moveUp(open.id) }) else null,
            )
        }
        return
    }

    for (routine in routines.all) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Big(if (routine.on || routine.trigger == null) routine.name else stringResource(R.string.routine_paused, routine.name))
            Words((listOfNotNull(routine.trigger?.describe()) + routine.actions.map(Action::describe)).joinToString("\n"))
        }
        Pills {
            Pill(stringResource(R.string.routine_run)) { routines.run(routine) }
            Pill(stringResource(R.string.routine_edit), filled = false) { draft = routine }
        }
    }
    Pill(stringResource(R.string.routine_new), filled = routines.all.isEmpty()) { draft = Routine(Secrets.random(8), "", null, emptyList()) }
    Words(stringResource(R.string.routines_hint))
}

private enum class Start { TAP, TIME, CONNECT, DISCONNECT }

@Composable
private fun Editor(start: Routine, refresh: Int, onSave: (Routine) -> Unit, onDelete: () -> Unit, onUp: (() -> Unit)?) {
    val context = LocalContext.current
    val name = rememberTextFieldState(start.name)
    var actions by remember { mutableStateOf(start.actions) }
    val oldDevice = start.trigger as? Trigger.Device
    val oldTime = start.trigger as? Trigger.Time
    var kind by remember {
        mutableStateOf(
            when {
                oldTime != null -> Start.TIME
                oldDevice != null -> if (oldDevice.connects) Start.CONNECT else Start.DISCONNECT
                else -> Start.TAP
            },
        )
    }
    var device by remember { mutableStateOf(oldDevice?.let { it.address to it.device }) }
    val time = rememberTextFieldState(oldTime?.time?.toString().orEmpty())
    var days by remember { mutableStateOf(oldTime?.days.orEmpty()) }
    var on by remember { mutableStateOf(start.on) }
    var inWidget by remember { mutableStateOf(start.inWidget) }
    var adding by remember { mutableStateOf<Tool?>(null) }
    val devices = remember(refresh) { pairedDevices(context) }

    Big(stringResource(R.string.routine_name))
    Input(name, stringResource(R.string.routine_name))

    Choice(
        stringResource(R.string.routine_trigger),
        listOf(
            Start.TAP to stringResource(R.string.trigger_none),
            Start.TIME to stringResource(R.string.trigger_time),
            Start.CONNECT to stringResource(R.string.trigger_on),
            Start.DISCONNECT to stringResource(R.string.trigger_off),
        ),
        kind,
    ) { kind = it }
    if (kind == Start.TIME) {
        Input(time, stringResource(R.string.trigger_time_example))
        Pills {
            for (day in DayOfWeek.entries) {
                Row(Modifier.semantics { selected = day in days }) {
                    Pill(day.getDisplayName(TextStyle.SHORT, Locale.GERMAN), filled = day in days) { days = if (day in days) days - day else days + day }
                }
            }
        }
        Words(stringResource(R.string.trigger_time_hint))
    }
    if (kind == Start.CONNECT || kind == Start.DISCONNECT) {
        if (devices.isEmpty()) Words(stringResource(R.string.trigger_no_devices))
        Pills { for (option in devices) Pill(option.second, filled = option.first == device?.first) { device = option } }
    }

    Big(stringResource(R.string.routine_actions))
    actions.forEachIndexed { index, action ->
        Words(action.describe())
        Pill(stringResource(R.string.remove), filled = false) { actions = actions.filterIndexed { at, _ -> at != index } }
    }
    val tool = adding
    if (tool == null) {
        Words(stringResource(if (actions.isEmpty()) R.string.action_first else R.string.action_choose))
        for (group in ToolGroup.entries) {
            val tools = group.tools.filter { it.inRoutines }
            if (tools.isEmpty()) continue
            Fold(stringResource(group.label), "") {
                Pills { for (option in tools) Pill(option.title, filled = false) { adding = option } }
            }
        }
    } else {
        key(tool.name) {
            Big(tool.title)
            Arguments(tool) {
                actions = actions + Action(tool.name, it)
                adding = null
            }
            Pill(stringResource(R.string.action_other), filled = false) { adding = null }
        }
    }

    Switch(stringResource(R.string.routine_widget), inWidget) { inWidget = it }
    if (kind != Start.TAP) Switch(stringResource(R.string.routine_on), on, stringResource(R.string.routine_on_hint)) { on = it }

    val title = name.text.toString().trim()
    val trigger = when (kind) {
        Start.TAP -> null
        Start.TIME -> runCatching { parseTime(time.text.toString().trim()) }.getOrNull()?.let { Trigger.Time(it, days) }
        else -> device?.let { Trigger.Device(it.first, it.second, connects = kind == Start.CONNECT) }
    }
    val ready = title.isNotEmpty() && actions.isNotEmpty() && (kind == Start.TAP || trigger != null)
    Pills {
        if (ready) {
            Pill(stringResource(R.string.routine_save)) {
                onSave(start.copy(name = title, trigger = trigger, actions = actions, on = on, inWidget = inWidget, byClient = false))
            }
        }
        if (onUp != null) Pill(stringResource(R.string.routine_up), filled = false, onClick = onUp)
        if (start.actions.isNotEmpty()) Pill(stringResource(R.string.routine_delete), filled = false, onClick = onDelete)
    }
}

/** Inputs for each parameter of [tool], made from its schema. */
@Composable
private fun Arguments(tool: Tool, onAdd: (JSONObject) -> Unit) {
    val inputs = remember { mutableStateMapOf<String, Any>() }
    for (name in tool.parameters.keys()) {
        val schema = tool.parameters.getJSONObject(name)
        val label = schema.getString("description")
        val free = name !in tool.required
        val choices = schema.optJSONArray("enum")
        when {
            schema.getString("type") == "boolean" -> Choice(
                label,
                listOfNotNull(
                    true to stringResource(R.string.on), false to stringResource(R.string.off),
                    if (free) null to stringResource(R.string.optional) else null,
                ),
                inputs[name] as Boolean?,
            ) { if (it == null) inputs.remove(name) else inputs[name] = it }
            choices != null -> Choice(label, List(choices.length()) { choices.getString(it) }.map { it to it }, inputs[name] as String?) { choice -> choice?.let { inputs[name] = it } }
            schema.getString("type") == "array" -> {
                val items = schema.getJSONObject("items").getJSONArray("enum")
                val chosen = inputs[name] as? Set<*> ?: emptySet<String>()
                Big(label)
                Pills {
                    for (item in List(items.length()) { items.getString(it) }) {
                        Row(Modifier.semantics { selected = item in chosen }) {
                            Pill(item, filled = item in chosen) { inputs[name] = if (item in chosen) chosen - item else chosen + item }
                        }
                    }
                }
            }
            else -> {
                val text = rememberTextFieldState()
                LaunchedEffect(text) { snapshotFlow { text.text.toString() }.collect { inputs[name] = it } }
                Words(label)
                Input(
                    text, if (free) stringResource(R.string.optional) else "",
                    if (schema.getString("type") == "integer") KeyboardType.Number else KeyboardType.Text,
                )
            }
        }
    }
    argumentsOf(tool, inputs)?.let { ready -> Pill(stringResource(R.string.action_add)) { onAdd(ready) } }
}
