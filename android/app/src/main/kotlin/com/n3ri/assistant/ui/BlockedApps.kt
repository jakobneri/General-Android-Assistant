package com.n3ri.assistant.ui

import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.n3ri.assistant.R
import com.n3ri.assistant.tools.App
import com.n3ri.assistant.tools.Blocked
import com.n3ri.assistant.tools.appName
import com.n3ri.assistant.tools.findApps
import com.n3ri.assistant.tools.installedApps

/** Apps that an AI client cannot read or use. */
@Composable
internal fun BlockedApps() {
    val context = LocalContext.current
    val blocked = remember { Blocked.of(context) }
    val typed = rememberTextFieldState()
    var found by remember { mutableStateOf<List<App>?>(null) }
    val search = { found = findApps(installedApps(context), typed.text.toString()).distinctBy { it.packageName }.take(5) }

    Big(stringResource(R.string.blocked))
    Words(stringResource(R.string.blocked_hint))
    Pills {
        for (app in blocked.apps.sortedBy { context.appName(it).lowercase() }) {
            Pill(stringResource(R.string.blocked_remove, context.appName(app))) { blocked.apps -= app }
        }
    }
    Input(typed, stringResource(R.string.blocked_example), onDone = search)
    Pill(stringResource(R.string.blocked_search), filled = false, onClick = search)
    found?.let { apps ->
        if (apps.isEmpty()) Words(stringResource(R.string.blocked_none))
        Pills {
            for (app in apps) {
                Pill(stringResource(R.string.blocked_add, app.name), filled = false) {
                    blocked.apps += app.packageName
                    found = null
                    typed.clearText()
                }
            }
        }
    }
}
