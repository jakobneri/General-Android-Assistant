package com.n3ri.assistant.wake

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechGateTest {
    private fun tone(level: Float) = FloatArray(SpeechGate.BLOCK_SAMPLES) { level * sin(2 * PI * 200 * it / 16_000).toFloat() }

    @Test
    fun staysClosedInAQuietRoom() {
        val gate = SpeechGate()
        repeat(500) { assertTrue(gate.accept(tone(0.0006f)).isEmpty()) }
    }

    @Test
    fun opensForSpeechAndKeepsTheStart() {
        val gate = SpeechGate()
        repeat(10) { gate.accept(tone(0.0006f)) }
        assertEquals(9, gate.accept(tone(0.05f)).size)
        assertTrue(gate.isOpen)
        repeat(6) { assertEquals(1, gate.accept(tone(0.0006f)).size) }
        assertFalse(gate.isOpen)
    }

    @Test
    fun getsUsedToSteadyNoise() {
        val gate = SpeechGate()
        repeat(600) { gate.accept(tone(0.02f)) }
        assertFalse(gate.isOpen)
        assertTrue(gate.accept(tone(0.06f)).isNotEmpty())
    }
}
