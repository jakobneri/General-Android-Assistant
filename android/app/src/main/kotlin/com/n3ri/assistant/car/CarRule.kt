package com.n3ri.assistant.car

/** What the app knows about the car and the Head Unit Server. [disconnectedAt] is wall clock time, 0 if the car did not disconnect. */
data class CarState(
    val connected: Boolean = false,
    val disconnectedAt: Long = 0,
    val serverOn: Boolean = false,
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

/** Car Bluetooth on: start the server. Off for 60 seconds: stop it. Both need an unlocked phone. */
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

    fun next(state: CarState, unlocked: Boolean, now: Long): CarStep = when {
        state.hold -> CarStep.Nothing
        state.connected && !state.serverOn -> if (unlocked) CarStep.Start else CarStep.AskUnlock
        // Without a disconnect the owner started the server by hand. Then the rule leaves it on.
        !state.connected && state.serverOn && state.disconnectedAt > 0 -> {
            val left = STOP_DELAY_MS - (now - state.disconnectedAt)
            when {
                left in 1..STOP_DELAY_MS -> CarStep.Wait(left)
                unlocked -> CarStep.Stop
                else -> CarStep.Nothing
            }
        }
        else -> CarStep.Nothing
    }
}
