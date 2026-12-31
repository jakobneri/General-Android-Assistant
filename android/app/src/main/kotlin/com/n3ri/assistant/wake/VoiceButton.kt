package com.n3ri.assistant.wake

/** Finds the button for the voice mode in the Claude app by its label, in German or English. */
object VoiceButton {
    private val exact = listOf("voice mode", "sprachmodus")
    private val loose = listOf("voice", "sprach", "sprech")
    private val dictation = listOf("dictat", "diktier", "eingabe", "input", "nachricht", "message")

    fun <T> pick(items: List<T>, label: (T) -> CharSequence?): T? {
        val labels = items.map { it to label(it)?.toString()?.lowercase().orEmpty() }.filter { it.second.length in 1..MAX_LABEL }
        return (
            labels.firstOrNull { (_, text) -> exact.any { it in text } }
                ?: labels.firstOrNull { (_, text) -> loose.any { it in text } && dictation.none { it in text } }
            )?.first
    }

    private const val MAX_LABEL = 40
}
