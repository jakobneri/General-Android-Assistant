package com.n3ri.assistant.briefing

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One new message. */
data class Message(val chat: String, val from: String, val text: String)

private const val MAX_MESSAGES = 10
private const val MAX_MESSAGE = 300
private val LINK = Regex("https?://\\S+")

/**
 * What the app reads aloud. A null value means that the app could not get this part. [weather] is empty if the owner
 * set no place. [extra] is the text from the AI client.
 */
fun script(now: ZonedDateTime, weather: String?, appointments: List<Appointment>?, extra: String?, messages: List<Message>?): String = listOfNotNull(
    "Guten Morgen. Heute ist ${now.format(DateTimeFormatter.ofPattern("EEEE, 'der' d. MMMM", Locale.GERMAN))}.",
    (weather ?: "Das Wetter ist gerade nicht erreichbar.").ifEmpty { null },
    appointments?.let { spoken(it, now) } ?: "Den Kalender kann ich nicht lesen.",
    extra,
    when {
        messages == null -> "Die Benachrichtigungen kann ich nicht lesen."
        messages.isEmpty() -> "Es gibt keine neuen WhatsApp-Nachrichten."
        else -> messages.takeLast(MAX_MESSAGES).joinToString("\n", prefix = "Neue WhatsApp-Nachrichten.\n") {
            val place = if (it.chat.isEmpty() || it.chat == it.from) "" else " in ${it.chat}"
            "${it.from}$place: ${it.text.replace(LINK, "Link").take(MAX_MESSAGE)}"
        }
    },
).joinToString("\n")

/** Entries for the whole day come first. They tell the type of the day, for example school or work. */
private fun spoken(all: List<Appointment>, now: ZonedDateTime): String {
    val clock = DateTimeFormatter.ofPattern("H:mm")
    val whole = all.filter { it.allDay }.map { it.title.ifBlank { "Eintrag ohne Namen" } }.distinct()
    val timed = all.filter { !it.allDay && it.end > now }.sortedBy { it.start }.map {
        val time = if (it.start < now) "Bis ${it.end.format(clock)} Uhr" else "Um ${it.start.format(clock)} Uhr"
        "$time: ${it.title.ifBlank { "Termin ohne Namen" }}${it.place.substringBefore(',').substringBefore('\n').trim().let { place -> if (place.isEmpty() || LINK.containsMatchIn(place)) "" else ", $place" }}."
    }
    return listOfNotNull(
        whole.joinToString(", ", prefix = "Ganztägig: ", postfix = ".").takeIf { whole.isNotEmpty() },
        if (timed.isEmpty()) "Keine Termine mit Uhrzeit." else timed.joinToString("\n"),
    ).joinToString("\n")
}

/** Speech engines take a limited length. The parts end at a line, a sentence or a word if possible. */
fun parts(text: String, most: Int): List<String> {
    val parts = mutableListOf<String>()
    var rest = text.trim()
    while (rest.length > most) {
        val window = rest.take(most)
        val end = listOf("\n", ". ", " ").map { window.lastIndexOf(it) }.firstOrNull { it > 0 }?.plus(1) ?: most
        parts += rest.take(end).trim()
        rest = rest.drop(end).trim()
    }
    return (parts + rest).filter { it.isNotEmpty() }
}
