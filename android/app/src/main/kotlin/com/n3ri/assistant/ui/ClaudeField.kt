package com.n3ri.assistant.ui

import android.Manifest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.n3ri.assistant.R
import com.n3ri.assistant.Store
import com.n3ri.assistant.link.Link
import com.n3ri.assistant.link.LinkState
import com.n3ri.assistant.wake.WakeWordService

private const val LAST_CALLS = 3

/** The two switches for daily use, and what Claude did last. */
@Composable
internal fun ClaudeField(refresh: Int, go: (More) -> Unit) {
    val context = LocalContext.current
    val link = remember { Link.of(context) }
    val store = remember { Store.of(context) }
    val settings = link.settings

    if (settings.host.isEmpty()) {
        Big(stringResource(R.string.link))
        Words(stringResource(R.string.link_setup_hint))
        Pill(stringResource(R.string.link_setup)) { go(More.CONNECTION) }
    } else {
        Switch(
            stringResource(R.string.link), settings.on,
            when (link.state) {
                LinkState.OFF -> stringResource(R.string.link_off)
                LinkState.CONNECTING -> stringResource(R.string.link_connecting)
                LinkState.CONNECTED -> stringResource(R.string.link_connected)
                LinkState.SLEEPING -> stringResource(R.string.link_sleeping)
                LinkState.FAILED -> stringResource(R.string.link_failed, link.problem)
            },
        ) {
            settings.on = it
            link.follow()
        }
    }
    if (remember(refresh) { context.has(Manifest.permission.RECORD_AUDIO) && context.has(Manifest.permission.POST_NOTIFICATIONS) }) {
        Switch(stringResource(R.string.more_wake), WakeWordService.running, stringResource(R.string.wake_hint)) {
            store.wakeOn = it
            if (it) WakeWordService.start(context) else WakeWordService.stop(context)
        }
    }
    Need(Right.MICROPHONE, refresh)
    Need(Right.CONTROL, refresh)

    val last = link.log.entries.take(LAST_CALLS)
    if (last.isNotEmpty()) {
        Big(stringResource(R.string.calls_last))
        Calls(last)
        Pill(stringResource(R.string.calls_all), filled = false) { go(More.LOG) }
    }
}
