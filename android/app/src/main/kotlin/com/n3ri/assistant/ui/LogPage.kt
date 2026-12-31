package com.n3ri.assistant.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.n3ri.assistant.EventLog
import com.n3ri.assistant.R
import com.n3ri.assistant.Store
import com.n3ri.assistant.link.CallEntry
import com.n3ri.assistant.link.Link
import com.n3ri.assistant.tools.TOOLS

private const val SHOWN_CALLS = 50

/** What the AI clients did, and what the app itself noted. */
@Composable
internal fun LogPage() {
    val context = LocalContext.current
    var ofApp by rememberSaveable { mutableStateOf(false) }
    Pills {
        Pill(stringResource(R.string.calls), filled = !ofApp) { ofApp = false }
        Pill(stringResource(R.string.log_app), filled = ofApp) { ofApp = true }
    }
    if (ofApp) {
        AppLog()
    } else {
        val entries = remember { Link.of(context) }.log.entries
        if (entries.isEmpty()) Words(stringResource(R.string.calls_none))
        Calls(entries.take(SHOWN_CALLS))
    }
}

@Composable
internal fun Calls(entries: List<CallEntry>) {
    for (entry in entries) {
        val title = TOOLS.find { it.name == entry.tool }?.title ?: entry.tool
        Words("${format(entry.time, "dd.MM. HH:mm")}  $title, ${entry.client}\n${entry.result}")
    }
}

@Composable
private fun AppLog() {
    val context = LocalContext.current
    Words(stringResource(R.string.log_hint))
    if (EventLog.lines.isEmpty()) {
        Words(stringResource(R.string.log_empty))
        return
    }
    val store = remember { Store.of(context) }
    Pills {
        Pill(stringResource(R.string.log_share)) {
            val totals = store.totals
            val summary = "Akku: ${totals.percentPerDay()?.let(::number) ?: "?"} % am Tag " +
                "(${hours(totals.listenMs)} h Lauschen, ${hours(totals.idleMs)} h Pause)"
            val text = (listOf(summary) + EventLog.lines).joinToString("\n")
            context.open(
                Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null),
            )
        }
        Pill(stringResource(R.string.log_clear), filled = false) { EventLog.clear(context) }
    }
    Words(EventLog.lines.joinToString("\n"))
}
