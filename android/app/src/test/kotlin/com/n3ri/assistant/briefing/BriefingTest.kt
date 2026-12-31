package com.n3ri.assistant.briefing

import com.n3ri.assistant.tools.ToolProblem
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MINUTE = 60_000L

class BriefingTest {
    private var now = 1_000 * MINUTE
    private val alarm = now + 10 * MINUTE
    private val watch = AlarmWatch { now }.apply { planned(alarm) }

    private fun ring() {
        now = alarm + 400
        watch.planned(alarm + 1_440 * MINUTE)
        assertFalse(watch.posted("ring", loud = true))
        now += MINUTE / 2
    }

    @Test
    fun `an alarm that goes silent was dismissed`() {
        ring()
        assertTrue(watch.removed("ring"))
        assertTrue(watch.wasDismissed(emptyList()))
    }

    @Test
    fun `a second alarm soon after does not look like snooze`() {
        now = alarm + 400
        watch.planned(alarm + 5 * MINUTE)
        watch.posted("ring", loud = true)
        assertTrue(watch.removed("ring"))
        watch.planned(alarm + 5 * MINUTE)
        assertTrue(watch.wasDismissed(emptyList()))
    }

    @Test
    fun `snooze is known by the new time or the text, and the next ring counts`() {
        ring()
        watch.removed("ring")
        assertFalse(watch.wasDismissed(listOf("Wecker Schlummert bis 07:10")))
        val again = now + 10 * MINUTE
        watch.planned(again)
        assertFalse(watch.wasDismissed(emptyList()))
        now = again + 300
        watch.posted("ring", loud = true)
        assertTrue(watch.removed("ring"))
        assertTrue(watch.wasDismissed(emptyList()))
    }

    @Test
    fun `an alarm that stopped by itself is not dismissed`() {
        ring()
        assertTrue(watch.posted("ring", loud = false))
        assertFalse(watch.wasDismissed(listOf("Verpasster Wecker 07:00")))
    }

    @Test
    fun `a timer and the notice before the alarm do not count`() {
        watch.posted("timer", loud = true)
        assertFalse(watch.removed("timer"))
        watch.posted("soon", loud = false)
        now = alarm
        assertFalse(watch.removed("soon"))
    }

    @Test
    fun `the script adds the messages`() {
        val messages = listOf(Message("Anna", "Anna", "Schau https://example.org/x an"), Message("Familie", "Ben", "Bis gleich"))
        assertEquals("Es regnet.\nNeue WhatsApp-Nachrichten.\nAnna: Schau Link an\nBen in Familie: Bis gleich", script("Es regnet.", messages))
        assertTrue(script(null, emptyList()).contains("kein Briefing angekommen"))
        assertTrue(script("Text", null).contains("nicht lesen"))
    }

    @Test
    fun `long texts are cut between sentences without a loss`() {
        assertEquals(listOf("Eins zwei.", "Drei vier."), parts("Eins zwei. Drei vier.", 14))
        assertEquals(listOf("abcde", "fg"), parts("abcdefg", 5))
        assertEquals(listOf("kurz"), parts("kurz", 5))
    }

    @Test
    fun `a text is for today or the next days`() {
        val today = LocalDate.of(2026, 12, 31)
        assertEquals(LocalDate.of(2027, 1, 1), dayText("2027-01-01", "x", today).day)
        for (wrong in listOf("2026-12-30", "2027-01-08", "morgen")) {
            assertThrows(ToolProblem::class.java) { dayText(wrong, "x", today) }
        }
        assertThrows(ToolProblem::class.java) { dayText("2026-12-31", "x".repeat(4_001), today) }
    }
}
