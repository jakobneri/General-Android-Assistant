package com.n3ri.assistant.car

/** What the app knows about the car and the Head Unit Server. [disconnectedAt] is wall clock time, 0 if the car did not disconnect. */
data class CarState(
    val connected: Boolean = false,
    val disconnectedAt: Long = 0,
    val serverOn: Boolean = false,
    /** Wall clock time of the last start. */
    val startedAt: Long = 0,
    /** The last attempt failed or the owner stopped the server. The rule waits for the next connection event. */
    val hold: Boolean = false,
    val bootCount: Int = 0,
)

sealed interface CarStep {
    data object Nothing : CarStep
    data object Start : CarStep
    data object Stop : CarStep
    data object AskUnlock : CarStep
    data class Wait(val millis: Long) : CarStep
}

/**
 * Car Bluetooth on: start the server. Off for 60 seconds: stop it. A server that runs without
 * the car stops after the limit that the owner chose. All of this needs an unlocked phone.
 */
object CarRule {
    const val STOP_DELAY_MS = 60_000L

    /** The server and all connections end with a restart of the phone. */
    fun afterBoot(state: CarState, bootCount: Int): CarState =
        if (state.bootCount == bootCount) state else CarState(bootCount = bootCount)

    fun onBluetooth(state: CarState, connected: Boolean, now: Long): CarState = when {
        connected -> state.copy(connected = true, disconnectedAt = 0, hold = false)
        !state.connected -> state
        else -> state.copy(connected = false, disconnectedAt = now, hold = false)
    }

    fun next(state: CarState, unlocked: Boolean, now: Long, withoutCarMs: Long): CarStep = when {
        state.hold -> CarStep.Nothing
        state.connected && !state.serverOn -> if (unlocked) CarStep.Start else CarStep.AskUnlock
        !state.connected && state.serverOn -> {
            val leftCar = state.disconnectedAt > state.startedAt
            val delay = if (leftCar) STOP_DELAY_MS else withoutCarMs
            val left = delay - (now - if (leftCar) state.disconnectedAt else state.startedAt)
            when {
                left in 1..delay -> CarStep.Wait(left)
                unlocked -> CarStep.Stop
                else -> CarStep.Nothing
            }
        }
        else -> CarStep.Nothing
    }
}
