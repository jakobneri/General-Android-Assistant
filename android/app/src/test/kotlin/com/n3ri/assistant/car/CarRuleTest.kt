package com.n3ri.assistant.car

import org.junit.Assert.assertEquals
import org.junit.Test

class CarRuleTest {
    private val now = 1_000_000L
    private val limit = 300_000L
    private val driving = CarState(connected = true, serverOn = true)

    @Test
    fun startsWhenTheCarConnects() {
        val state = CarRule.onBluetooth(CarState(), connected = true, now)
        assertEquals(CarStep.Start, CarRule.next(state, unlocked = true, now, limit))
    }

    @Test
    fun asksForTheUnlockWhenLocked() {
        val state = CarRule.onBluetooth(CarState(), connected = true, now)
        assertEquals(CarStep.AskUnlock, CarRule.next(state, unlocked = false, now, limit))
    }

    @Test
    fun stopsAfter60Seconds() {
        val state = CarRule.onBluetooth(driving, connected = false, now)
        assertEquals(CarStep.Wait(60_000), CarRule.next(state, unlocked = true, now, limit))
        assertEquals(CarStep.Wait(1), CarRule.next(state, unlocked = true, now + 59_999, limit))
        assertEquals(CarStep.Stop, CarRule.next(state, unlocked = true, now + 60_000, limit))
    }

    @Test
    fun aLockedPhoneStopsAtTheNextUnlock() {
        val state = CarRule.onBluetooth(driving, connected = false, now)
        assertEquals(CarStep.Nothing, CarRule.next(state, unlocked = false, now + 600_000, limit))
        assertEquals(CarStep.Stop, CarRule.next(state, unlocked = true, now + 600_000, limit))
    }

    @Test
    fun aNewConnectionCancelsTheStop() {
        val away = CarRule.onBluetooth(driving, connected = false, now)
        val back = CarRule.onBluetooth(away, connected = true, now + 30_000)
        assertEquals(CarStep.Nothing, CarRule.next(back, unlocked = true, now + 90_000, limit))
    }

    @Test
    fun aRepeatedDisconnectDoesNotRestartTheTimer() {
        val away = CarRule.onBluetooth(driving, connected = false, now)
        assertEquals(away, CarRule.onBluetooth(away, connected = false, now + 50_000))
    }

    @Test
    fun aServerWithoutTheCarStopsAfterTheLimit() {
        val byHand = CarState(serverOn = true, startedAt = now)
        assertEquals(CarStep.Wait(300_000), CarRule.next(byHand, unlocked = true, now, limit))
        assertEquals(CarStep.Nothing, CarRule.next(byHand, unlocked = false, now + 300_000, limit))
        assertEquals(CarStep.Stop, CarRule.next(byHand, unlocked = true, now + 300_000, limit))
    }

    @Test
    fun anOldDisconnectDoesNotStopAServerStartedByHand() {
        val byHand = CarState(serverOn = true, disconnectedAt = now - 900_000, startedAt = now)
        assertEquals(CarStep.Wait(240_000), CarRule.next(byHand, unlocked = true, now + 60_000, limit))
    }

    @Test
    fun aConnectedCarKeepsTheServerOn() {
        val byHand = CarRule.onBluetooth(CarState(serverOn = true, startedAt = now), connected = true, now + 1_000)
        assertEquals(CarStep.Nothing, CarRule.next(byHand, unlocked = true, now + 900_000, limit))
    }

    @Test
    fun aHoldEndsWithTheNextConnection() {
        val held = CarState(connected = true, hold = true)
        assertEquals(CarStep.Nothing, CarRule.next(held, unlocked = true, now, limit))
        val again = CarRule.onBluetooth(held, connected = true, now)
        assertEquals(CarStep.Start, CarRule.next(again, unlocked = true, now, limit))
    }

    @Test
    fun aPhoneRestartClearsTheState() {
        assertEquals(CarState(bootCount = 8), CarRule.afterBoot(driving.copy(bootCount = 7), 8))
    }
}
