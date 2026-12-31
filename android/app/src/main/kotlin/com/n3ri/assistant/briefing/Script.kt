package com.n3ri.assistant.briefing

/** One new message. */
data class Message(val chat: String, val from: String, val text: String)

private const val MAX_MESSAGES = 10
private const val MAX_MESSAGE = 300
private val LINK = Regex("https?://\\S+")

/** What the app reads aloud. [messages] is null if the app cannot see the notifications. */
fun script(text: String?, messages: List<Message>?): String = listOf(
    text ?: "Guten Morgen. Für heute ist kein Briefing angekommen.",
    when {
        messages == null -> "Die Benachrichtigungen kann ich nicht lesen."
        messages.isEmpty() -> "Es gibt keine neuen WhatsApp-Nachrichten."
        else -> messages.takeLast(MAX_MESSAGES).joinToString("\n", prefix = "Neue WhatsApp-Nachrichten.\n") {
            val place = if (it.chat.isEmpty() || it.chat == it.from) "" else " in ${it.chat}"
            "${it.from}$place: ${it.text.replace(LINK, "Link").take(MAX_MESSAGE)}"
        }
    },
).joinToString("\n")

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
