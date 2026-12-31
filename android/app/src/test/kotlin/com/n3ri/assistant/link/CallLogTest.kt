package com.n3ri.assistant.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun `texts of messages from older versions disappear`() {
        val file = folder.root.resolve("calls")
        CallLog(file) { 1 }.add(CallEntry(1, "Claude", "notifications_read", "WhatsApp, Eva: private", false))
        assertEquals(CallLog.HIDDEN, CallLog(file) { 1 }.entries.single().result)
        assertFalse(file.readText().contains("private"))
    }

    @Test
    fun `a question fits a notification only if all of it is visible`() {
        assertTrue(fitsNotice("An Eva (WhatsApp):\nBin gleich da."))
        assertFalse(fitsNotice("a".repeat(301)))
        assertFalse(fitsNotice("Ja" + "\n".repeat(10) + "und mehr"))
    }
}
