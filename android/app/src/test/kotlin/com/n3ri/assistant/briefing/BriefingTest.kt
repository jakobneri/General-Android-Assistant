package com.n3ri.assistant.briefing

import com.n3ri.assistant.tools.ToolProblem
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.json.JSONObject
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

    private val morning = ZonedDateTime.of(2026, 12, 31, 7, 0, 0, 0, ZoneId.of("Europe/Berlin"))

    @Test
    fun `the script has the day, the weather, the appointments and the messages`() {
        val day = LocalDate.of(2026, 12, 31).atStartOfDay(morning.zone)
        val appointments = listOf(
            Appointment("Zahnarzt", morning.withHour(14).withMinute(5), morning.withHour(15), false, "Praxis, Hauptstraße 1"),
            Appointment("Schule", day, day.plusDays(1), true),
            Appointment("Schon vorbei", morning.withHour(5), morning.withHour(6), false),
            Appointment("Nachtschicht", morning.withHour(1), morning.withHour(8), false, "https://example.org/meet"),
        )
        val messages = listOf(Message("Anna", "Anna", "Schau https://example.org/x an"), Message("Familie", "Ben", "Bis gleich"))
        assertEquals(
            """
            Guten Morgen. Heute ist Donnerstag, der 31. Dezember.
            Es regnet.
            Ganztägig: Schule.
            Bis 8:00 Uhr: Nachtschicht.
            Um 14:05 Uhr: Zahnarzt, Praxis.
            Eine Aufgabe.
            Neue WhatsApp-Nachrichten.
            Anna: Schau Link an
            Ben in Familie: Bis gleich
            """.trimIndent(),
            script(morning, "Es regnet.", appointments, "Eine Aufgabe.", messages),
        )
    }

    @Test
    fun `the script says what is missing`() {
        val text = script(morning, null, null, null, null)
        for (part in listOf("Wetter ist gerade nicht erreichbar", "Kalender kann ich nicht", "Benachrichtigungen kann ich nicht")) assertTrue(text.contains(part))
        assertFalse(script(morning, "", emptyList(), null, emptyList()).contains("Wetter"))
    }

    @Test
    fun `the weather becomes a sentence`() {
        val answer = JSONObject(
            """{"current":{"temperature_2m":-0.8,"weather_code":3},"daily":{"weather_code":[61],"temperature_2m_max":[4.4],
            "temperature_2m_min":[-2.6],"precipitation_probability_max":[80]}}""",
        )
        assertEquals(
            "In Musterstadt sind es gerade minus 1 Grad. Heute Regen, zwischen minus 3 und 4 Grad, Niederschlag mit 80 Prozent Wahrscheinlichkeit.",
            Weather.spoken("Musterstadt", answer),
        )
        assertEquals(Place("Ort", 50.12, 8.57), Weather.place(JSONObject("""{"results":[{"name":"Ort","latitude":50.1234,"longitude":8.5678}]}""")))
        assertEquals(null, Weather.place(JSONObject("{}")))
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
