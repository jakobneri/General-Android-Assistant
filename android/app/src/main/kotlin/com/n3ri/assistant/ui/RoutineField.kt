package com.n3ri.assistant.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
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
import com.n3ri.assistant.R
import com.n3ri.assistant.briefing.briefingSet
import com.n3ri.assistant.link.Secrets
import com.n3ri.assistant.routine.Action
import com.n3ri.assistant.routine.Routine
import com.n3ri.assistant.routine.Routines
import com.n3ri.assistant.routine.Trigger
import com.n3ri.assistant.routine.argumentsOf
import com.n3ri.assistant.tools.TOOLS
import com.n3ri.assistant.tools.Tool
import org.json.JSONObject

/** List and editor of the automations. */
@Composable
internal fun RoutineField(refresh: Int) {
    val context = LocalContext.current
    val routines = remember { Routines.of(context) }
    var draft by remember { mutableStateOf<Routine?>(null) }

    draft?.let { open ->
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
                onCancel = { draft = null },
            )
        }
        return
    }

    Words(stringResource(R.string.routines_hint))
    Pill(stringResource(R.string.routine_new)) { draft = Routine(Secrets.random(8), "", null, emptyList()) }
    for (routine in routines.all) {
        Big(if (routine.on || routine.trigger == null) routine.name else stringResource(R.string.routine_paused, routine.name))
        Words((listOfNotNull(routine.trigger?.let { describe(it) }) + routine.actions.map(Action::describe)).joinToString("\n"))
        Pills {
            Pill(stringResource(R.string.routine_run)) { routines.run(routine) }
            if (routine.trigger != null) {
                Pill(stringResource(if (routine.on) R.string.link_stop else R.string.link_start), filled = false) {
                    routines.save(routine.copy(on = !routine.on))
                }
            }
            Pill(stringResource(R.string.routine_edit), filled = false) { draft = routine }
            if (routine != routines.all.first()) {
                Pill(stringResource(R.string.routine_up), filled = false) { routines.moveUp(routine.id) }
            }
        }
    }
}

@Composable
private fun describe(trigger: Trigger) =
    stringResource(if (trigger.connects) R.string.trigger_on_text else R.string.trigger_off_text, trigger.device)

@Composable
private fun Editor(start: Routine, refresh: Int, onSave: (Routine) -> Unit, onDelete: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val name = rememberTextFieldState(start.name)
    var actions by remember { mutableStateOf(start.actions) }
    var connects by remember { mutableStateOf(start.trigger?.connects) }
    var device by remember { mutableStateOf(start.trigger?.let { it.address to it.device }) }
    var inWidget by remember { mutableStateOf(start.inWidget) }
    var adding by remember { mutableStateOf<Tool?>(null) }
    val devices = remember(refresh) { context.pairedDevices() }

    Big(stringResource(R.string.routine_name))
    Input(name, stringResource(R.string.routine_name))

    Choice(
        stringResource(R.string.routine_trigger),
        listOf(
            null to stringResource(R.string.trigger_none),
            true to stringResource(R.string.trigger_on),
            false to stringResource(R.string.trigger_off),
        ),
        connects,
    ) { connects = it }
    if (connects != null) {
        if (devices.isEmpty()) Words(stringResource(R.string.trigger_no_devices))
        Pills { for (option in devices) Pill(option.second, filled = option.first == device?.first) { device = option } }
    }

    Big(stringResource(R.string.routine_actions))
    actions.forEachIndexed { index, action ->
        Words(action.describe())
        Pill(stringResource(R.string.remove), filled = false) { actions = actions.filterIndexed { at, _ -> at != index } }
    }
    Choice(stringResource(R.string.action_choose), (TOOLS - briefingSet).map { it to it.title }, adding) { adding = if (adding == it) null else it }
    adding?.let { tool ->
        key(tool.name) {
            Arguments(tool) {
                actions = actions + Action(tool.name, it)
                adding = null
            }
        }
    }

    Choice(
        stringResource(R.string.routine_widget),
        listOf(true to stringResource(R.string.yes), false to stringResource(R.string.no)),
        inWidget,
    ) { inWidget = it }

    val title = name.text.toString().trim()
    val ready = title.isNotEmpty() && actions.isNotEmpty() && (connects == null || device != null)
    Pills {
        if (ready) {
            Pill(stringResource(R.string.routine_save)) {
                val trigger = connects?.let { Trigger(device!!.first, device!!.second, it) }
                onSave(start.copy(name = title, trigger = trigger, actions = actions, inWidget = inWidget))
            }
        }
        Pill(stringResource(R.string.routine_cancel), filled = false, onClick = onCancel)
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

@SuppressLint("MissingPermission") // checked first
private fun Context.pairedDevices(): List<Pair<String, String>> =
    if (!has(Manifest.permission.BLUETOOTH_CONNECT)) {
        emptyList()
    } else {
        getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
            .map { it.address to (it.name ?: it.address) }.sortedBy { it.second.lowercase() }
    }
