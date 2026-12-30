package com.n3ri.assistant.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.n3ri.assistant.R
import com.n3ri.assistant.link.Link
import com.n3ri.assistant.link.LinkSettings
import com.n3ri.assistant.link.LinkState
import com.n3ri.assistant.link.Questions
import com.n3ri.assistant.tools.Mode
import com.n3ri.assistant.tools.TOOLS
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val SHOWN_CALLS = 50

/** Link to AI clients: questions, address, approvals, tools and log. */
@Composable
internal fun ClaudeField() {
    val context = LocalContext.current
    val link = remember { Link.of(context) }
    val settings = link.settings

    for (question in Questions.open.toList()) {
        Big(question.title)
        if (question.text.isNotEmpty()) Words(question.text)
        Pills {
            Pill(stringResource(R.string.allow)) { Questions.answer(context, question.id, true) }
            Pill(stringResource(R.string.refuse), filled = false) { Questions.answer(context, question.id, false) }
        }
    }

    Words(
        when (link.state) {
            LinkState.OFF -> stringResource(R.string.link_off)
            LinkState.CONNECTING -> stringResource(R.string.link_connecting)
            LinkState.CONNECTED -> stringResource(R.string.link_connected)
            LinkState.SLEEPING -> stringResource(R.string.link_sleeping)
            LinkState.FAILED -> stringResource(R.string.link_failed, link.problem)
        },
    )
    if (settings.host.isNotEmpty()) {
        Pill(stringResource(if (settings.on) R.string.link_stop else R.string.link_start)) {
            settings.on = !settings.on
            link.follow()
        }
        Words(stringResource(R.string.link_hint))
    }
    ControlNeed()
    RelayAddress(link)
    if (settings.host.isNotEmpty()) {
        val address = "${settings.base}/mcp"
        Big(stringResource(R.string.connector))
        Words(address)
        Pill(stringResource(R.string.copy), filled = false) {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MCP", address))
        }
        Words(stringResource(R.string.connector_hint))
    }

    Big(stringResource(R.string.clients))
    if (settings.grants.isEmpty()) Words(stringResource(R.string.clients_none))
    for (grant in settings.grants) {
        Words(stringResource(R.string.client, grant.name, grant.host, format(grant.since, "d.M.yyyy")))
        Pill(stringResource(R.string.remove), filled = false) { link.remove(grant) }
    }

    val modes = listOf(
        Mode.OFF to stringResource(R.string.mode_off),
        Mode.ASK to stringResource(R.string.mode_ask),
        Mode.ALLOW to stringResource(R.string.mode_allow),
    )
    for (tool in TOOLS) Choice(tool.title, modes, settings.mode(tool)) { settings.setMode(tool, it) }

    Big(stringResource(R.string.calls))
    if (link.log.entries.isEmpty()) Words(stringResource(R.string.calls_none))
    for (entry in link.log.entries.take(SHOWN_CALLS)) {
        val title = TOOLS.find { it.name == entry.tool }?.title ?: entry.tool
        Words("${format(entry.time, "dd.MM. HH:mm")}  $title, ${entry.client}\n${entry.result}")
    }
}

@Composable
private fun RelayAddress(link: Link) {
    val input = rememberTextFieldState(link.settings.host)
    val host = LinkSettings.hostFrom(input.text.toString())
    var wrong by remember { mutableStateOf(false) }
    val save = {
        wrong = host == null
        if (host != null) {
            input.setTextAndPlaceCursorAtEnd(host)
            link.settings.host = host
            link.settings.on = true
            link.restart()
        }
    }
    Big(stringResource(R.string.relay))
    Words(stringResource(R.string.relay_hint))
    val ink = LocalInk.current
    BasicTextField(
        input,
        Modifier.fillMaxWidth(),
        textStyle = Body.copy(color = ink),
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(ink),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        onKeyboardAction = { save() },
        decorator = { field ->
            Box(
                Modifier.fillMaxWidth().background(ink.copy(alpha = 0.12f)).heightIn(min = 48.dp).padding(horizontal = 15.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (input.text.isEmpty()) Words(stringResource(R.string.relay_example), Modifier.alpha(0.6f))
                field()
            }
        },
    )
    if (wrong && host == null) Words(stringResource(R.string.relay_wrong))
    if (input.text.toString() != link.settings.host) Pill(stringResource(R.string.link_start)) { save() }
}

private fun format(millis: Long, pattern: String): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern))
