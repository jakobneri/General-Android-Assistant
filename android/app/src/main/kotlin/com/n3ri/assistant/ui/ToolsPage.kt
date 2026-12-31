package com.n3ri.assistant.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.n3ri.assistant.R
import com.n3ri.assistant.link.Link
import com.n3ri.assistant.link.LinkSettings
import com.n3ri.assistant.tools.Blocked
import com.n3ri.assistant.tools.Mode
import com.n3ri.assistant.tools.NotificationReader
import com.n3ri.assistant.tools.TOOLS
import com.n3ri.assistant.tools.Tool
import com.n3ri.assistant.tools.WHATSAPP
import com.n3ri.assistant.tools.appName

/** Puts the tools in order for the owner. An AI client sees them without groups. */
internal enum class ToolGroup(val label: Int, vararg val names: String) {
    CLOCK(R.string.group_clock, "alarm_create", "alarm_next", "alarm_list", "alarm_set", "alarm_delete", "timer_start"),
    PEOPLE(R.string.group_people, "call_start", "notifications_read", "message_reply", "whatsapp_draft"),
    HOME(R.string.group_home, "hue_list", "hue_light_set", "hue_scene_start", "hue_automation_set", "hue_streaming_stop", "plug_list", "plug_set"),
    MEDIA(R.string.group_media, "music_play", "music_control", "media_control", "volume_set", "navigation_start"),
    PHONE(R.string.group_phone, "app_start", "flashlight_set", "wifi_set", "bluetooth_set", "head_unit_set"),
    SCREEN(R.string.group_screen, "screen_read", "screen_tap", "screen_scroll", "screen_back"),
    ROUTINES(R.string.group_routines, "routine_list", "routine_save", "routine_set", "routine_delete", "briefing_set");

    val tools: List<Tool> get() = names.map { name -> TOOLS.first { it.name == name } }
}

/** What an AI client may do: the tools in groups, the readable notifications and the blocked apps. */
@Composable
internal fun ToolsPage(refresh: Int) {
    val context = LocalContext.current
    val settings = remember { Link.of(context) }.settings
    val names = mapOf(
        Mode.OFF to stringResource(R.string.mode_off),
        Mode.ASK to stringResource(R.string.mode_ask),
        Mode.ALLOW to stringResource(R.string.mode_allow),
    )
    for (group in ToolGroup.entries) {
        Fold(stringResource(group.label), summary(group.tools.map(settings::mode))) {
            for (tool in group.tools) {
                Choice(tool.title, tool.modes.map { it to names.getValue(it) }, settings.mode(tool)) { settings.setMode(tool, it) }
            }
        }
    }
    Need(Right.READER, refresh)
    if (NotificationReader.instance != null) {
        Fold(
            stringResource(R.string.readable),
            pluralStringResource(R.plurals.apps, settings.readable.size, settings.readable.size),
        ) { ReadableApps(settings, refresh) }
    }
    val blocked = remember { Blocked.of(context) }
    val more = blocked.apps.size
    Fold(
        stringResource(R.string.blocked),
        stringResource(R.string.blocked_always) + if (more == 0) "" else ", " + stringResource(R.string.blocked_more, more),
    ) { BlockedApps() }
}

@Composable
private fun summary(modes: List<Mode>): String {
    if (modes.distinct().size == 1) {
        return stringResource(
            when (modes.first()) {
                Mode.OFF -> R.string.all_off
                Mode.ASK -> R.string.all_ask
                Mode.ALLOW -> R.string.all_allow
            },
        )
    }
    return listOfNotNull(
        modes.count { it == Mode.ALLOW }.takeIf { it > 0 }?.let { stringResource(R.string.some_allow, it) },
        modes.count { it == Mode.ASK }.takeIf { it > 0 }?.let { stringResource(R.string.some_ask, it) },
        modes.count { it == Mode.OFF }.takeIf { it > 0 }?.let { stringResource(R.string.some_off, it) },
    ).joinToString()
}

@Composable
private fun ReadableApps(settings: LinkSettings, refresh: Int) {
    val context = LocalContext.current
    Words(stringResource(R.string.need_reader_hint))
    val apps = remember(refresh, NotificationReader.instance) {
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
