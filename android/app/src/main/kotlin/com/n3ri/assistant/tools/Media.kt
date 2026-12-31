package com.n3ri.assistant.tools

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.provider.MediaStore
import androidx.core.net.toUri
import com.n3ri.assistant.link.LinkSettings
import kotlin.math.roundToInt
import org.json.JSONArray

private const val YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"
private const val MAPS = "com.google.android.apps.maps"

val musicControl = Tool(
    name = "music_control",
    title = "Musik steuern",
    description = "Steuert YouTube Music: weiterspielen, anhalten, nächster oder voriger Titel, oder sagen, was läuft.",
    parameters = parameters(
        "action" to parameter("string", "Was passieren soll")
            .put("enum", JSONArray(listOf("play", "pause", "next", "previous", "status"))),
    ),
    required = listOf("action"),
) { (context, arguments) ->
    val player = player(context) ?: throw ToolProblem("YouTube Music ist gerade nicht aktiv. Starte einen Titel mit music_play.")
    val before = title(player)
    val action = arguments.need("action")
    val controls = player.transportControls
    when (action) {
        "play" -> controls.play()
        "pause" -> controls.pause()
        "next" -> controls.skipToNext()
        "previous" -> controls.skipToPrevious()
        "status" -> Unit
        else -> throw ToolProblem("Möglich sind play, pause, next, previous und status.")
    }
    val reacted = waitUntil(3_000) {
        when (action) {
            "play" -> isPlaying(player)
            "pause" -> !isPlaying(player)
            "next" -> title(player) != before
            // It can start the same title again.
            else -> true
        }
    }
    if (!reacted) throw ToolProblem("YouTube Music hat nicht reagiert.")
    "${if (isPlaying(player)) "Es läuft" else "Angehalten ist"}: ${title(player) ?: "unbekannter Titel"}."
}

val mediaControl = Tool(
    name = "media_control",
    title = "Video und Ton steuern",
    description = "Startet oder stoppt das Video oder den Ton der App, die zuletzt etwas abgespielt hat, zum Beispiel YouTube oder Netflix. " +
        "Für YouTube Music gibt es music_control.",
    parameters = parameters(
        "action" to parameter("string", "Was passieren soll. forward und rewind springen ein Stück")
            .put("enum", JSONArray(listOf("play", "pause", "next", "previous", "forward", "rewind"))),
    ),
    required = listOf("action"),
) { (context, arguments) ->
    val player = players(context).firstOrNull() ?: throw ToolProblem("Gerade spielt keine App etwas ab. Bei einem neuen Video hilft screen_tap.")
    val app = context.appName(player.packageName)
    val controls = player.transportControls
    val action = arguments.need("action")
    when (action) {
        "play" -> controls.play()
        "pause" -> controls.pause()
        "next" -> controls.skipToNext()
        "previous" -> controls.skipToPrevious()
        "forward" -> controls.fastForward()
        "rewind" -> controls.rewind()
        else -> throw ToolProblem("Möglich sind play, pause, next, previous, forward und rewind.")
    }
    if (action == "play" || action == "pause") {
        if (!waitUntil(3_000) { isPlaying(player) == (action == "play") }) throw ToolProblem("$app hat nicht reagiert.")
        if (action == "play") "$app spielt." else "$app ist angehalten."
    } else {
        "Der Befehl ist an $app übergeben."
    }
}

val musicPlay = Tool(
    name = "music_play",
    title = "Titel abspielen",
    description = "Sucht in YouTube Music nach einem Titel, Album, Künstler oder einer Playlist und spielt das Ergebnis ab. " +
        "Das Handy muss entsperrt sein.",
    parameters = parameters("query" to parameter("string", "Titel und Künstler")),
    required = listOf("query"),
) { (context, arguments) ->
    val query = arguments.need("query")
    val before = player(context)?.let(::title)
    openApp(
        context,
        Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(YOUTUBE_MUSIC)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .putExtra(SearchManager.QUERY, query),
        "YouTube Music",
    )
    waitUntil(8_000) { player(context)?.let { isPlaying(it) && title(it) != null && title(it) != before } == true }
    val now = player(context)?.takeIf(::isPlaying)?.let(::title)
        ?: throw ToolProblem("YouTube Music hat zu „$query“ nichts abgespielt.")
    "Es läuft: $now."
}

val volumeSet = Tool(
    name = "volume_set",
    title = "Lautstärke",
    description = "Stellt die Medienlautstärke des Handys ein.",
    parameters = parameters("percent" to parameter("integer", "0 bis 100").put("minimum", 0).put("maximum", 100)),
    required = listOf("percent"),
) { (context, arguments) ->
    val percent = arguments.optInt("percent", -1)
    if (percent !in 0..100) throw ToolProblem("Die Lautstärke geht von 0 bis 100.")
    val audio = context.getSystemService(AudioManager::class.java)
    val most = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    val wanted = (most * percent / 100f).roundToInt()
    audio.setStreamVolume(AudioManager.STREAM_MUSIC, wanted, 0)
    // Android 17 ignores this without an error if nothing of the app is visible or listens.
    if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != wanted) {
        throw ToolProblem("Android hat die Lautstärke nicht geändert. Es geht, wenn „Hey Claude“ lauscht oder die App „Assistant“ offen ist.")
    }
    "Die Medienlautstärke steht auf ${audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / most} %."
}

val navigationStart = Tool(
    name = "navigation_start",
    title = "Navigation",
    description = "Startet die Navigation in Google Maps. Für den Heimweg „home“ auf true setzen. Das Handy muss entsperrt sein.",
    parameters = parameters(
        "destination" to parameter("string", "Ort oder Adresse"),
        "home" to parameter("boolean", "true für die gespeicherte Adresse von zu Hause. Zusammen mit „destination“ speichert es sie neu."),
    ),
) { (context, arguments, confirm) ->
    val settings = LinkSettings.of(context)
    val destination = arguments.text("destination")
    val home = arguments.optBoolean("home")
    val target = destination
        ?: settings.home.takeIf { home }
        ?: throw ToolProblem(if (home) "Es ist keine Adresse für zu Hause gespeichert. Frag danach." else "Das Ziel fehlt.")
    if (home && settings.home != null && target != settings.home) confirm("Adresse für zu Hause ändern in:\n$target")
    openApp(context, Intent(Intent.ACTION_VIEW, "google.navigation:q=${Uri.encode(target)}".toUri()).setPackage(MAPS), "Google Maps")
    if (home && destination != null) settings.home = destination
    "Google Maps startet die Navigation nach ${if (home) "Hause" else target}."
}

/** Android gives the players only to apps with access to the notifications. */
private fun player(context: Context) = players(context).find { it.packageName == YOUTUBE_MUSIC }

private fun players(context: Context): List<MediaController> {
    if (NotificationReader.instance == null) throw ToolProblem("In der App „Assistant“ fehlt der Zugriff auf Benachrichtigungen, den die Musiksteuerung braucht.")
    return context.getSystemService(MediaSessionManager::class.java)
        .getActiveSessions(NotificationReader.component(context))
}

private fun isPlaying(player: MediaController) =
    player.playbackState?.state in setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING)

private fun title(player: MediaController): String? = player.metadata?.run {
    listOfNotNull(getString(MediaMetadata.METADATA_KEY_TITLE), getString(MediaMetadata.METADATA_KEY_ARTIST))
        .joinToString(" von ").ifEmpty { null }
}

internal fun waitUntil(limitMs: Long, test: () -> Boolean): Boolean {
    val end = System.currentTimeMillis() + limitMs
    while (!test()) {
        if (System.currentTimeMillis() > end) return false
        Thread.sleep(150)
    }
    return true
}
