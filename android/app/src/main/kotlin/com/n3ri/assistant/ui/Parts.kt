package com.n3ri.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.n3ri.assistant.R

val LocalInk = compositionLocalOf { Color.Black }

@Composable
fun Words(text: String, modifier: Modifier = Modifier) =
    BasicText(text, modifier, style = Body.copy(color = LocalInk.current))

@Composable
fun Big(text: String, modifier: Modifier = Modifier) =
    BasicText(text, modifier.target(text).semantics { heading() }, style = Heading.copy(color = LocalInk.current, fontSize = 26.sp))

/** Round button. [filled] marks the main action or the active choice. */
@Composable
fun Pill(text: String, filled: Boolean = true, onClick: () -> Unit) = Row(
    Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
) { Mark(text, filled) }

@Composable
private fun Mark(text: String, filled: Boolean) {
    val ink = LocalInk.current
    val paper = if (ink == Color.Black) Color.White else Color.Black
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (filled) ink else ink.copy(alpha = 0.12f))
            .heightIn(min = 48.dp)
            .widthIn(min = 72.dp)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = Body.copy(color = if (filled) paper else ink))
    }
}

@Composable
fun Pills(content: @Composable () -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) { content() }

@Composable
fun <T> Choice(title: String, options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Words(title, Modifier.target(title))
        Pills {
            for ((value, label) in options) {
                Row(Modifier.semantics { selected = value == chosen }) {
                    Pill(label, filled = value == chosen) { onChoose(value) }
                }
            }
        }
    }
}

/** A line that is on or off as a whole. */
@Composable
fun Switch(label: String, on: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    val state = stringResource(if (on) R.string.on else R.string.off)
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(on, role = Role.Switch, onValueChange = onChange)
            .semantics { stateDescription = state }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Big(label)
            if (hint != null) Words(hint, Modifier.padding(top = 4.dp))
        }
        Box(Modifier.clearAndSetSemantics {}) { Mark(state, filled = on) }
    }
}

/** A large line that leads to a page. [state] tells what to expect there. */
@Composable
fun Way(label: String, state: String, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    Big(label)
    Words(state)
}

/** A line with its state that shows its settings only after a tap. */
@Composable
fun Fold(label: String, state: String, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(label) { mutableStateOf(false) }
    val target = LocalTarget.current
    LaunchedEffect(target) { if (target?.fold == label) open = true }
    val spoken = stringResource(if (open) R.string.fold_open else R.string.fold_closed)
    Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { open = !open }
                .semantics { stateDescription = spoken }
                .heightIn(min = 48.dp)
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Big(label)
                if (state.isNotEmpty()) Words(state)
            }
            Box(Modifier.clearAndSetSemantics {}) { Big(if (open) "–" else "+") }
        }
        if (open) content()
    }
}

@Composable
internal fun Input(state: TextFieldState, example: String, type: KeyboardType = KeyboardType.Text, modifier: Modifier = Modifier, onDone: () -> Unit = {}) {
    val ink = LocalInk.current
    BasicTextField(
        state,
        modifier.fillMaxWidth(),
        textStyle = Body.copy(color = ink),
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(ink),
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = type == KeyboardType.Text, keyboardType = type, imeAction = ImeAction.Done,
        ),
        onKeyboardAction = {
            it()
            onDone()
        },
        decorator = frame(state, example),
    )
}

/** An [Input] that hides its text. */
@Composable
internal fun SecretInput(state: TextFieldState, example: String) {
    val ink = LocalInk.current
    BasicSecureTextField(
        state,
        Modifier.fillMaxWidth(),
        textStyle = Body.copy(color = ink),
        cursorBrush = SolidColor(ink),
        decorator = frame(state, example),
    )
}

@Composable
private fun frame(state: TextFieldState, example: String): TextFieldDecorator {
    val ink = LocalInk.current
    return TextFieldDecorator { field ->
        Box(
            Modifier.fillMaxWidth().background(ink.copy(alpha = 0.12f)).heightIn(min = 48.dp).padding(horizontal = 15.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (state.text.isEmpty()) Words(example, Modifier.alpha(0.6f))
            field()
        }
    }
}
