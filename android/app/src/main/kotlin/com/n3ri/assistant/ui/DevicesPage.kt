package com.n3ri.assistant.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.n3ri.assistant.R
import com.n3ri.assistant.tools.Hue
import com.n3ri.assistant.tools.HueState
import com.n3ri.assistant.tools.Plugs

/** The devices in the home network. */
@Composable
internal fun DevicesPage(refresh: Int) {
    Need(Right.NETWORK, refresh)
    HueBridgeState()
    PlugState()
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
