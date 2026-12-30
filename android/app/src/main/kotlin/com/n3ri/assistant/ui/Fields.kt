package com.n3ri.assistant.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Curve = CubicBezierEasing(0.25f, 1f, 0.5f, 1f)
private const val OPEN_MS = 640

class Field(val name: String, val color: Color, val content: @Composable ColumnScope.() -> Unit)

val LocalInk = compositionLocalOf { Color.Black }

/**
 * Color fields fill the screen. A tap anywhere on a field opens it and makes the others small.
 * An open field closes only by its name, so that a tap between its buttons does nothing.
 */
@Composable
fun Fields(fields: List<Field>, open: Int?, onOpen: (Int?) -> Unit) {
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    Column(Modifier.fillMaxSize()) {
        fields.forEachIndexed { index, field ->
            val share by animateFloatAsState(
                when (open) {
                    null -> 1f
                    index -> OPEN_SHARE
                    else -> CLOSED_SHARE
                },
                tween(OPEN_MS, easing = Curve),
                label = "share",
            )
            val isOpen = open == index
            val toggle = Modifier.clickable(role = Role.Button) { onOpen(if (isOpen) null else index) }
            val whole = if (isOpen) Modifier else toggle
            if (index == 0) Edge(field.color, insets.calculateTopPadding())
            CompositionLocalProvider(LocalInk provides textOn(field.color)) {
                Column(
                    Modifier
                        .weight(share)
                        .fillMaxWidth()
                        .clipToBounds()
                        .background(field.color)
                        .then(whole),
                ) {
                    BasicText(
                        field.name,
                        Modifier
                            .fillMaxWidth()
                            .then(if (isOpen) toggle else Modifier)
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                            .semantics { heading() },
                        style = Heading.copy(color = LocalInk.current, fontSize = if (open == null) 56.sp else 36.sp),
                        maxLines = 1,
                    )
                    if (isOpen) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp)),
                            verticalArrangement = Arrangement.spacedBy(15.dp),
                            content = field.content,
                        )
                    }
                }
            }
            if (index == fields.lastIndex) Edge(field.color, insets.calculateBottomPadding())
        }
    }
}

/** Color behind a system bar. It is no part of the field, so a small field keeps room for its name. */
@Composable
private fun Edge(color: Color, height: Dp) = Spacer(Modifier.fillMaxWidth().height(height).background(color))

private const val OPEN_SHARE = 9f
private const val CLOSED_SHARE = 1f

@Composable
fun Words(text: String, modifier: Modifier = Modifier) =
    BasicText(text, modifier, style = Body.copy(color = LocalInk.current))

@Composable
fun Big(text: String) = BasicText(text, style = Heading.copy(color = LocalInk.current, fontSize = 28.sp))

/** Round button. [filled] marks the main action or the active choice. */
@Composable
fun Pill(text: String, filled: Boolean = true, onClick: () -> Unit) {
    val ink = LocalInk.current
    val paper = if (ink == Color.Black) Color.White else Color.Black
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (filled) ink else ink.copy(alpha = 0.12f))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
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
        Big(title)
        Pills {
            for ((value, label) in options) {
                Row(Modifier.semantics { selected = value == chosen }) {
                    Pill(label, filled = value == chosen) { onChoose(value) }
                }
            }
        }
    }
}

/** One permission or setting with its state and, if it is missing, the way to it. */
@Composable
fun Need(label: String, state: String, action: String?, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Words("$label: $state", Modifier.weight(1f))
        if (action != null) Pill(action, onClick = onAction)
    }
}
