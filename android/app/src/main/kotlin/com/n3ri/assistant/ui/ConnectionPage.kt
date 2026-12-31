package com.n3ri.assistant.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.n3ri.assistant.R
import com.n3ri.assistant.link.Link
import com.n3ri.assistant.link.LinkSettings
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Who may connect, and over which address. */
@Composable
internal fun ConnectionPage() {
    val context = LocalContext.current
    val link = remember { Link.of(context) }
    val settings = link.settings
    if (settings.host.isEmpty()) {
        RelayAddress(link)
        return
    }

    Big(stringResource(R.string.clients))
    if (settings.grants.isEmpty()) Words(stringResource(R.string.clients_none))
    for (grant in settings.grants) {
        Words(stringResource(R.string.client, grant.name, grant.host, format(grant.since, "d.M.yyyy")))
        Pill(stringResource(R.string.remove), filled = false) { link.remove(grant) }
    }
    if (link.signInUntil > 0) {
        Words(stringResource(R.string.sign_in_open, format(link.signInUntil, "HH:mm")))
    } else {
        Pill(stringResource(R.string.sign_in_allow)) { link.allowSignIn() }
    }
    Words(stringResource(R.string.sign_in_hint))

    Fold(stringResource(R.string.connector), stringResource(R.string.connector_hint)) {
        val address = "${settings.base}/mcp"
        Words(address)
        Pill(stringResource(R.string.copy), filled = false) {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MCP", address))
        }
    }
    Fold(stringResource(R.string.relay), settings.host) { RelayAddress(link) }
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
    Words(stringResource(R.string.relay_hint))
    Input(input, stringResource(R.string.relay_example), KeyboardType.Uri) { save() }
    if (wrong && host == null) Words(stringResource(R.string.relay_wrong))
    if (input.text.toString() != link.settings.host) Pill(stringResource(R.string.link_start)) { save() }
}

internal fun format(millis: Long, pattern: String): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern))
