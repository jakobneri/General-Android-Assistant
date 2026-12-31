package com.n3ri.assistant.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.n3ri.assistant.R
import com.n3ri.assistant.link.Link
import com.n3ri.assistant.link.LinkSettings
import com.n3ri.assistant.link.LinkState
import com.n3ri.assistant.link.Questions
import com.n3ri.assistant.tools.Hue
import com.n3ri.assistant.tools.HueState
import com.n3ri.assistant.tools.Mode
import com.n3ri.assistant.tools.NotificationReader
import com.n3ri.assistant.tools.Plugs
import com.n3ri.assistant.tools.TOOLS
import com.n3ri.assistant.tools.WHATSAPP
import com.n3ri.assistant.tools.appName
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val SHOWN_CALLS = 50

/** Link to AI clients: questions, address, approvals, tools and log. */
@Composable
internal fun ClaudeField(refresh: Int) {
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
    Permissions(refresh)
    RelayAddress(link)
    if (settings.host.isNotEmpty()) {
        val address = "${settings.base}/mcp"
        Big(stringResource(R.string.connector))
        Words(address)
        Pill(stringResource(R.string.copy), filled = false) {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MCP", address))
        }
        Words(stringResource(R.string.connector_hint))
        if (link.signInUntil > 0) {
            Words(stringResource(R.string.sign_in_open, format(link.signInUntil, "HH:mm")))
        } else {
            Pill(stringResource(R.string.sign_in_allow)) { link.allowSignIn() }
        }
    }

    HueBridgeState()
    PlugState()
    BlockedApps()

    Big(stringResource(R.string.clients))
    if (settings.grants.isEmpty()) Words(stringResource(R.string.clients_none))
    for (grant in settings.grants) {
        Words(stringResource(R.string.client, grant.name, grant.host, format(grant.since, "d.M.yyyy")))
        Pill(stringResource(R.string.remove), filled = false) { link.remove(grant) }
    }

    val names = mapOf(
        Mode.OFF to stringResource(R.string.mode_off),
        Mode.ASK to stringResource(R.string.mode_ask),
        Mode.ALLOW to stringResource(R.string.mode_allow),
    )
    for (tool in TOOLS) {
        Choice(tool.title, tool.modes.map { it to names.getValue(it) }, settings.mode(tool)) { settings.setMode(tool, it) }
    }

    Big(stringResource(R.string.calls))
    if (link.log.entries.isEmpty()) Words(stringResource(R.string.calls_none))
    for (entry in link.log.entries.take(SHOWN_CALLS)) {
        val title = TOOLS.find { it.name == entry.tool }?.title ?: entry.tool
        Words("${format(entry.time, "dd.MM. HH:mm")}  $title, ${entry.client}\n${entry.result}")
    }
}

@Composable
private fun Permissions(refresh: Int) {
    val context = LocalContext.current
    val settings = remember { Link.of(context).settings }
    var answers by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers++ }

    @Composable
    fun Permission(name: Int, vararg permissions: String) {
        val allowed = remember(refresh, answers) { permissions.all(context::has) }
        Need(
            stringResource(name),
            stringResource(if (allowed) R.string.allowed else R.string.missing),
            if (allowed) null else stringResource(R.string.allow),
        ) { ask.launch(arrayOf(*permissions)) }
    }

    Big(stringResource(R.string.permissions))
    ControlNeed()
    Permission(R.string.need_calls, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
        Permission(R.string.need_network, Manifest.permission.ACCESS_LOCAL_NETWORK)
    }
    val reader = NotificationReader.instance
    Need(
        stringResource(R.string.need_reader),
        stringResource(if (reader != null) R.string.allowed else R.string.missing),
        if (reader != null) null else stringResource(R.string.open_settings),
    ) { context.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    if (reader != null) {
        Words(stringResource(R.string.need_reader_hint))
        val apps = remember(refresh, reader) {
            (NotificationReader.current().map { it.packageName } + settings.readable + WHATSAPP).distinct()
                .minus(context.packageName).map { it to context.appName(it) }.sortedBy { it.second.lowercase() }
        }
        Pills {
            for ((app, name) in apps) {
                val chosen = app in settings.readable
                Row(Modifier.semantics { selected = chosen }) {
                    Pill(name, filled = chosen) { settings.readable = if (chosen) settings.readable - app else settings.readable + app }
                }
            }
        }
    }
}

@Composable
private fun HueBridgeState() {
    val context = LocalContext.current
    val hue = remember { Hue.of(context) }
    Big(stringResource(R.string.hue))
    Words(
        stringResource(
            when (hue.state) {
                HueState.MISSING -> R.string.hue_missing
                HueState.SEARCHING -> R.string.hue_searching
                HueState.PRESS_BUTTON -> R.string.hue_press
                HueState.PAIRED -> R.string.hue_paired
                HueState.NOT_FOUND -> R.string.hue_not_found
                HueState.NOT_PRESSED -> R.string.hue_not_pressed
            },
        ),
    )
    when (hue.state) {
        HueState.SEARCHING, HueState.PRESS_BUTTON -> Unit
        HueState.PAIRED -> Pill(stringResource(R.string.hue_forget), filled = false) { hue.forget() }
        else -> Pill(stringResource(R.string.hue_pair)) { hue.pair() }
    }
}

@Composable
private fun PlugState() {
    val context = LocalContext.current
    val plugs = remember { Plugs.of(context) }
    Big(stringResource(R.string.plugs))
    if (plugs.saved.isNotEmpty()) {
        Words(stringResource(R.string.plugs_paired, plugs.saved.joinToString { it.name }))
        Pill(stringResource(R.string.plugs_forget), filled = false) { plugs.forget() }
        return
    }
    // Not rememberTextFieldState: that would write the password into the saved state of the activity.
    val mail = remember { TextFieldState() }
    val password = remember { TextFieldState() }
    Words(if (plugs.searching) stringResource(R.string.plugs_searching) else plugs.problem ?: stringResource(R.string.plugs_missing))
    Input(mail, stringResource(R.string.plugs_mail), KeyboardType.Email)
    SecretInput(password, stringResource(R.string.plugs_password))
    if (!plugs.searching && mail.text.isNotBlank() && password.text.isNotEmpty()) {
        Pill(stringResource(R.string.plugs_pair)) { plugs.pair(mail.text.toString(), password.text.toString()) }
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
    Input(input, stringResource(R.string.relay_example), KeyboardType.Uri) { save() }
    if (wrong && host == null) Words(stringResource(R.string.relay_wrong))
    if (input.text.toString() != link.settings.host) Pill(stringResource(R.string.link_start)) { save() }
}

@Composable
internal fun Input(state: TextFieldState, example: String, type: KeyboardType = KeyboardType.Text, onDone: () -> Unit = {}) {
    val ink = LocalInk.current
    BasicTextField(
        state,
        Modifier.fillMaxWidth(),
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
private fun SecretInput(state: TextFieldState, example: String) {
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

private fun format(millis: Long, pattern: String): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern))
