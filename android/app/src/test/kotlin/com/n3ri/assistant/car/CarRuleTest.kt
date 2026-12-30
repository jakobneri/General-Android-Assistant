package com.n3ri.assistant.car

import org.junit.Assert.assertEquals
import org.junit.Test

class CarRuleTest {
    private val now = 1_000_000L
    private val driving = CarState(connected = true, serverOn = true)

    @Test
    fun startsWhenTheCarConnects() {
        val state = CarRule.onBluetooth(CarState(), connected = true, now)
        assertEquals(CarStep.Start, CarRule.next(state, unlocked = true, now))
    }

    @Test
    fun asksForTheUnlockWhenLocked() {
        val state = CarRule.onBluetooth(CarState(), connected = true, now)
        assertEquals(CarStep.AskUnlock, CarRule.next(state, unlocked = false, now))
    }

    @Test
    fun stopsAfter60Seconds() {
        val state = CarRule.onBluetooth(driving, connected = false, now)
        assertEquals(CarStep.Wait(60_000), CarRule.next(state, unlocked = true, now))
        assertEquals(CarStep.Wait(1), CarRule.next(state, unlocked = true, now + 59_999))
        assertEquals(CarStep.Stop, CarRule.next(state, unlocked = true, now + 60_000))
    }

    @Test
    fun aLockedPhoneStopsAtTheNextUnlock() {
        val state = CarRule.onBluetooth(driving, connected = false, now)
        assertEquals(CarStep.Nothing, CarRule.next(state, unlocked = false, now + 600_000))
        assertEquals(CarStep.Stop, CarRule.next(state, unlocked = true, now + 600_000))
    }

    @Test
    fun aNewConnectionCancelsTheStop() {
        val away = CarRule.onBluetooth(driving, connected = false, now)
        val back = CarRule.onBluetooth(away, connected = true, now + 30_000)
        assertEquals(CarStep.Nothing, CarRule.next(back, unlocked = true, now + 90_000))
    }

    @Test
    fun aRepeatedDisconnectDoesNotRestartTheTimer() {
        val away = CarRule.onBluetooth(driving, connected = false, now)
        assertEquals(away, CarRule.onBluetooth(away, connected = false, now + 50_000))
    }

    @Test
    fun aServerStartedByHandStaysOn() {
        assertEquals(CarStep.Nothing, CarRule.next(CarState(serverOn = true), unlocked = true, now))
    }

    @Test
    fun aHoldEndsWithTheNextConnection() {
        val held = CarState(connected = true, hold = true)
        assertEquals(CarStep.Nothing, CarRule.next(held, unlocked = true, now))
        val again = CarRule.onBluetooth(held, connected = true, now)
        assertEquals(CarStep.Start, CarRule.next(again, unlocked = true, now))
    }

    @Test
    fun aPhoneRestartClearsTheState() {
        assertEquals(CarState(bootCount = 8), CarRule.afterBoot(driving.copy(bootCount = 7), 8))
    }
}
