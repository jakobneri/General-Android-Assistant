package com.n3ri.assistant.tools

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ClockTest {
    // A Wednesday
    private val now = ZonedDateTime.parse("2026-12-30T22:00:00+01:00[Europe/Berlin]")

    @Test
    fun `an alarm without days rings the next time that this time comes`() {
        assertEquals(ZonedDateTime.parse("2026-12-30T23:15:00+01:00[Europe/Berlin]"), nextRing(LocalTime.of(23, 15), emptySet(), now))
        assertEquals(ZonedDateTime.parse("2026-12-31T06:30:00+01:00[Europe/Berlin]"), nextRing(LocalTime.of(6, 30), emptySet(), now))
        assertEquals(ZonedDateTime.parse("2026-12-31T22:00:00+01:00[Europe/Berlin]"), nextRing(LocalTime.of(22, 0), emptySet(), now))
    }

    @Test
    fun `an alarm with days rings on the next of them`() {
        assertEquals(DayOfWeek.MONDAY, nextRing(LocalTime.of(6, 30), setOf(DayOfWeek.MONDAY), now).dayOfWeek)
        assertEquals(now.plusDays(7).toLocalDate(), nextRing(LocalTime.of(21, 0), setOf(DayOfWeek.WEDNESDAY), now).toLocalDate())
    }

    @Test
    fun `input from an AI client is checked`() {
        assertEquals(LocalTime.of(6, 30), parseTime("6:30"))
        assertThrows(ToolProblem::class.java) { parseTime("25:00") }
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY), parseDays(JSONArray(listOf("su", "mo"))))
        assertThrows(ToolProblem::class.java) { parseDays(JSONArray(listOf("montag"))) }
        assertEquals(emptySet<DayOfWeek>(), parseDays(null))
    }

    @Test
    fun `durations read like speech`() {
        assertEquals("10 Minuten", duration(600))
        assertEquals("1 Stunde 1 Sekunde", duration(3601))
    }
}
