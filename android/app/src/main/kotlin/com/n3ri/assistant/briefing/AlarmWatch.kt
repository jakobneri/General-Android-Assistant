package com.n3ri.assistant.briefing

/**
 * Finds out from the notifications of Google Clock that the owner dismissed an alarm. A timer rings in the same way,
 * but Android does not announce it as the next alarm.
 */
class AlarmWatch(private val now: () -> Long) {
    private val plans = mutableSetOf<Long>()
    private var ringing: String? = null
    private var endedAt = 0L
    private var replanned = false

    /** The next alarm that Android announces. It moves on as soon as an alarm rings. */
    fun planned(time: Long?) {
        plans.removeAll { it < now() - RING_WINDOW_MS }
        if (time == null) return
        if (plans.add(time) && ringing == null && time > endedAt && time - endedAt < SNOOZE_MS) replanned = true
    }

    /** [loud]: the notification belongs to something that rings. True if an alarm just went silent. */
    fun posted(key: String, loud: Boolean): Boolean {
        if (!loud) return removed(key)
        if (ringing == null && plans.any { now() in it - EARLY_MS..it + RING_WINDOW_MS }) ringing = key
        return false
    }

    /** True if an alarm just went silent. */
    fun removed(key: String): Boolean {
        if (key != ringing) return false
        ringing = null
        endedAt = now()
        replanned = false
        return true
    }

    /** Some seconds after the end, with the [texts] of the notifications that Google Clock showed since then. */
    fun wasDismissed(texts: List<String>): Boolean =
        ringing == null && !replanned && texts.none { text -> NOT_DISMISSED.any { text.contains(it, ignoreCase = true) } }

    private companion object {
        const val EARLY_MS = 5_000L
        const val RING_WINDOW_MS = 2 * 60_000L
        const val SNOOZE_MS = 60 * 60_000L
        val NOT_DISMISSED = listOf("schlummer", "snooz", "verpasst", "missed")
    }
}
