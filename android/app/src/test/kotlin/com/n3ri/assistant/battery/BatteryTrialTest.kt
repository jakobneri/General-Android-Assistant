package com.n3ri.assistant.battery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryTrialTest {
    private val hour = 3_600_000L

    @Test
    fun givesTheExtraUseOfListening() {
        val trial = BatteryTrial(BatteryTotals(), listening = true)
        trial.open(0, 4_000_000)
        trial.close(2 * hour, 3_940_000, 80) // 30 mA
        assertNull(trial.totals.percentPerDay())
        trial.listening = false
        trial.open(2 * hour, 4_020_000)
        trial.close(4 * hour, 4_000_000, 80) // 10 mA, capacity 5000 mAh
        assertEquals(9.6, trial.totals.percentPerDay()!!, 0.001) // 20 mA * 24 h / 5000 mAh
    }

    @Test
    fun ignoresShortSegmentsAndCharging() {
        val trial = BatteryTrial(BatteryTotals(), listening = true)
        trial.open(0, 4_000_000)
        trial.close(60_000, 3_999_000, 80)
        trial.open(0, 4_000_000)
        trial.close(hour, 4_100_000, 82)
        assertEquals(BatteryTotals(), trial.totals)
    }
}
