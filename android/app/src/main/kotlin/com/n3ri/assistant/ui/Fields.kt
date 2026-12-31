package com.n3ri.assistant.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlin.math.hypot

private val Curve = CubicBezierEasing(0.25f, 1f, 0.5f, 1f)
private const val OPEN_MS = 640
internal const val FIELD_MS = OPEN_MS.toLong()
private const val POINT_MS = 420
private const val TEXT_MS = 160

/** The text comes when the fields are almost in position. */
private const val TEXT_WAIT_MS = 220
private val POINT = 76.dp
private val POINT_FROM_EDGE = 50.dp
private val BACK = 56.dp

/** The search button and the space beside it. */
private val SEARCH = 112.dp

/** A weight of 0 is not allowed. */
private const val CLOSED = 0.0001f

/** A color field: its [name] and [status] on the start screen, its [content] when it is open. */
class Field(val name: String, val color: Color, val status: String, val content: @Composable ColumnScope.() -> Unit)

/** A page over the fields. It grows out of the point, or out of the search button if [fromSearch]. */
class Page(val name: String, val color: Color, val fromSearch: Boolean = false, val content: @Composable ColumnScope.() -> Unit)

/**
 * The start screen: color fields fill the screen, the point sits on the edge between the last two.
 * An open field or a page fills the whole screen. Then the point is the way back.
 * The search button is always at the same place, except while [onSearch] is null.
 */
@Composable
fun Fields(
    fields: List<Field>,
    open: Int?,
    page: Page?,
    point: Color,
    pointName: String,
    backName: String,
    searchName: String,
    onSearch: (() -> Unit)?,
    onOpen: (Int) -> Unit,
    onPoint: () -> Unit,
    onBack: () -> Unit,
) {
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val top = insets.calculateTopPadding()
    val bottom = insets.calculateBottomPadding()
    BackHandler(enabled = open != null, onBack = onBack)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Half of the seam between the last two fields, measured from the bottom.
        val seam = bottom + (maxHeight - top - bottom) / fields.size
        val nameSize = if (maxHeight - top - bottom < 110.dp * fields.size) 32.dp else 56.dp
        val covered by animateFloatAsState(if (page != null) 1f else 0f, tween(OPEN_MS, easing = Curve), label = "page")

        // An open field stays, because it can have a draft.
        if (covered < 1f || open != null) {
            Column(Modifier.fillMaxSize().then(if (page != null) Modifier.semantics { hideFromAccessibility() } else Modifier)) {
                fields.forEachIndexed { index, field ->
                    ColorField(field, nameSize, index == 0, index == fields.lastIndex, top, bottom, open?.let { it == index }) { onOpen(index) }
                }
            }
        }
        val shown = remember { arrayOfNulls<Page>(1) }.also { if (page != null) it[0] = page }[0]
        if (covered > 0f && shown != null) {
            // After the handlers of the fields, so that the page closes before a draft below it.
            BackHandler(enabled = page != null, onBack = onBack)
            val up = if (shown.fromSearch) bottom + 16.dp + BACK / 2 else seam
            OpenPage(shown, top, bottom, Modifier.revealed(up) { covered })
        }
        val searchWidth = SEARCH.takeIf { onSearch != null } ?: 0.dp
        Point(open != null || page != null, seam, bottom, 18.dp + searchWidth, point, pointName, backName, onPoint)
        if (onSearch != null) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = bottom + 16.dp)) {
                RoundButton(searchName, point, BACK, 24.dp, onSearch)
            }
        }
    }
}

/** [open] is null on the start screen. */
@Composable
private fun ColumnScope.ColorField(
    field: Field, nameSize: Dp, first: Boolean, last: Boolean, top: Dp, bottom: Dp, open: Boolean?, onOpen: () -> Unit,
) {
    val share by animateFloatAsState(if (open == false) 0f else 1f, tween(OPEN_MS, easing = Curve), label = "share")
    val whole by animateFloatAsState(if (open == true) 1f else 0f, tween(OPEN_MS, easing = Curve), label = "whole")
    val isOpen = open == true
    if (share == 0f) return
    // The color behind a system bar is no part of the field, so all fields have the same room.
    if (first) Spacer(Modifier.fillMaxWidth().height(top * share).background(field.color))
    CompositionLocalProvider(LocalInk provides textOn(field.color)) {
        val scroll = key(isOpen) { rememberScrollState() }
        Column(
            Modifier
                .weight(share.coerceAtLeast(CLOSED))
                .fillMaxWidth()
                .clipToBounds()
                .background(field.color)
                .then(if (isOpen) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpen))
                .padding(top = if (first) 0.dp else top * whole)
                .then(if (isOpen) Modifier.verticalScroll(scroll) else Modifier),
        ) {
            Name(field.name, nameSize)
            if (isOpen) {
                Content(bottom, field.content)
            } else if (open == null) {
                Late {
                    BasicText(
                        field.status,
                        Modifier.padding(start = 18.dp, end = SEARCH + 18.dp),
                        style = Body.copy(color = LocalInk.current),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    if (last) Spacer(Modifier.fillMaxWidth().height(bottom * (share - whole).coerceAtLeast(0f)).background(field.color))
}

@Composable
private fun OpenPage(page: Page, top: Dp, bottom: Dp, modifier: Modifier) =
    CompositionLocalProvider(LocalInk provides textOn(page.color)) {
        // The empty pointer input keeps taps away from the fields below.
        Box(modifier.fillMaxSize().background(page.color).pointerInput(Unit) {}.padding(top = top)) {
            key(page.name) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Name(page.name, 44.dp)
                    Content(bottom, page.content)
                }
            }
        }
    }

@Composable
private fun Name(text: String, size: Dp) = BasicText(
    text,
    Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 8.dp).semantics { heading() },
    // Not in sp: the name is large already and must fit into its field.
    style = Heading.copy(color = LocalInk.current, fontSize = with(LocalDensity.current) { size.toSp() }),
)

@Composable
private fun Content(bottom: Dp, content: @Composable ColumnScope.() -> Unit) = Late {
    Column(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = bottom + BACK + 40.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
        content = content,
    )
}

/** Fades its content in after a short wait. */
@Composable
private fun Late(content: @Composable () -> Unit) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) { alpha.animateTo(1f, tween(TEXT_MS, TEXT_WAIT_MS)) }
    Box(Modifier.graphicsLayer { this.alpha = alpha.value }) { content() }
}

/** Shows the content in a circle that grows out of the point. */
private fun Modifier.revealed(seam: Dp, share: () -> Float) = drawWithContent {
    val part = share()
    if (part >= 1f) return@drawWithContent drawContent()
    val center = Offset(size.width - POINT_FROM_EDGE.toPx(), size.height - seam.toPx())
    val radius = hypot(center.x, maxOf(center.y, size.height - center.y)) * part
    clipPath(Path().apply { addOval(Rect(center, radius)) }) { this@drawWithContent.drawContent() }
}

@Composable
private fun Point(isBack: Boolean, seam: Dp, bottom: Dp, backEnd: Dp, color: Color, name: String, backName: String, onPoint: () -> Unit) {
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val moved by animateFloatAsState(if (isBack) 1f else 0f, tween(POINT_MS, easing = Curve), label = "point")
    val height = lerp(POINT, BACK, moved)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
        Box(
            Modifier.padding(
                end = lerp(POINT_FROM_EDGE - POINT / 2, backEnd, moved),
                bottom = lerp((seam - POINT / 2).coerceAtLeast(0.dp), bottom + 16.dp, moved),
            ),
        ) {
            // The same way as the back gesture, so that an open editor closes first.
            RoundButton(if (isBack) backName else name, color, height, lerp(8.dp, 24.dp, moved)) { if (isBack) back?.onBackPressed() else onPoint() }
        }
    }
}

@Composable
private fun RoundButton(text: String, color: Color, size: Dp, side: Dp, onClick: () -> Unit) = Box(
    Modifier
        .clip(CircleShape)
        .background(color)
        .clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = size)
        .widthIn(min = size)
        .padding(horizontal = side),
    contentAlignment = Alignment.Center,
) {
    BasicText(text, style = Body.copy(color = textOn(color)), maxLines = 1)
}
