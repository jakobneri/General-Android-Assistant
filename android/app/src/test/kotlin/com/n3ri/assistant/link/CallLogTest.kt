package com.n3ri.assistant.link

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CallLogTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `entries stay for 30 days and survive a restart`() {
        val day = 24 * 60 * 60_000L
        var time = 100 * day
        val file = folder.root.resolve("calls")
        val old = CallEntry(time, "Claude", "timer_start", "ok", false)
        CallLog(file) { time }.add(old)
        time += 29 * day
        assertEquals(listOf(old), CallLog(file) { time }.entries.toList())
        time += 2 * day
        val new = old.copy(time = time, result = "Zeile\n„zwei“")
        CallLog(file) { time }.add(new)
        assertEquals(listOf(new), CallLog(file) { time }.entries.toList())
    }
}
