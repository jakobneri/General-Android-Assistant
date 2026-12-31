package com.n3ri.assistant.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.n3ri.assistant.EventLog
import com.n3ri.assistant.PhoneControlService
import com.n3ri.assistant.R
import com.n3ri.assistant.tools.NotificationReader

/** What Android must allow, and what the app needs it for. */
internal enum class Right(val label: Int, val use: Int, vararg val permissions: String) {
    CONTROL(R.string.control, R.string.control_use),
    READER(R.string.need_reader, R.string.need_reader_use),
    MICROPHONE(R.string.microphone, R.string.microphone_use, Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS),
    CALLS(R.string.need_calls, R.string.need_calls_use, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE),
    CALENDAR(R.string.calendars, R.string.calendars_use, Manifest.permission.READ_CALENDAR),
    BLUETOOTH(R.string.bluetooth, R.string.bluetooth_use, Manifest.permission.BLUETOOTH_CONNECT),
    NETWORK(R.string.need_network, R.string.need_network_use, *localNetwork());

    fun granted(context: Context) = when (this) {
        CONTROL -> PhoneControlService.instance != null
        READER -> NotificationReader.instance != null
        else -> permissions.all(context::has)
    }
}

/** Older versions of Android do not have this permission. */
private fun localNetwork(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) arrayOf(Manifest.permission.ACCESS_LOCAL_NETWORK) else emptyArray()

/** Shows a right with the way to it, but only while it is missing. [help] adds what to do if Android refuses. */
@Composable
internal fun Need(right: Right, refresh: Int, help: Boolean = false) {
    val context = LocalContext.current
    var answers by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers++ }
    val missing = remember(refresh, answers, PhoneControlService.instance, NotificationReader.instance) { !right.granted(context) }
    if (!missing) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Big(stringResource(right.label))
                Words(stringResource(right.use))
            }
            Pill(stringResource(R.string.allow)) {
                when (right) {
                    Right.CONTROL -> context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    Right.READER -> context.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    else -> ask.launch(arrayOf(*right.permissions))
                }
            }
        }
        if (help && right == Right.CONTROL) {
            Words(stringResource(R.string.control_hint))
            Pill(stringResource(R.string.app_info), filled = false) {
                context.open(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            }
        }
    }
}

/** All rights: first the missing ones with a button, then the others as plain lines. */
@Composable
internal fun RightsPage(refresh: Int) {
    val context = LocalContext.current
    val granted = Right.entries.filter { it.granted(context) }
    for (right in Right.entries - granted.toSet()) Need(right, refresh, help = true)
    if (granted.isNotEmpty()) {
        Big(stringResource(R.string.rights_granted))
        for (right in granted) {
            val name = stringResource(right.label)
            Words("$name: ${stringResource(right.use)}", Modifier.target(name))
        }
    }
}

internal fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

internal fun Context.open(intent: Intent) = try {
    startActivity(intent)
} catch (_: ActivityNotFoundException) {
    EventLog.add(this, "Nicht verfügbar: ${intent.action}")
}
