package com.n3ri.assistant.battery

/** Sums over all valid segments. Charge is in microampere hours. */
data class BatteryTotals(
    val listenMs: Long = 0,
    val listenUah: Long = 0,
    val idleMs: Long = 0,
    val idleUah: Long = 0,
    val capacityUah: Long = 0,
) {
    val enough get() = listenMs >= MIN_MS && idleMs >= MIN_MS && capacityUah > 0

    /** Battery share per 24 hours that listening adds to the normal use of the phone. */
    fun percentPerDay(): Double? {
        if (!enough) return null
        val extraPerMs = listenUah.toDouble() / listenMs - idleUah.toDouble() / idleMs
        return extraPerMs * DAY_MS / capacityUah * 100
    }

    companion object {
        private const val MIN_MS = 2 * 3_600_000L
        private const val DAY_MS = 24 * 3_600_000.0
    }
}

/** Compares the battery use with and without listening. */
class BatteryTrial(totals: BatteryTotals, var listening: Boolean) {
    var totals = totals
        private set
    private var openedAt = 0L
    private var openedCharge = 0L
    private var isOpen = false

    fun open(now: Long, chargeUah: Long) {
        openedAt = now
        openedCharge = chargeUah
        isOpen = true
    }

    fun close(now: Long, chargeUah: Long, levelPercent: Int) {
        if (!isOpen) return
        isOpen = false
        val time = now - openedAt
        val used = openedCharge - chargeUah
        if (time < MIN_SEGMENT_MS || used < 0 || chargeUah <= 0 || levelPercent !in 1..100) return
        val capacity = chargeUah * 100 / levelPercent
        totals = if (listening) {
            totals.copy(listenMs = totals.listenMs + time, listenUah = totals.listenUah + used, capacityUah = capacity)
        } else {
            totals.copy(idleMs = totals.idleMs + time, idleUah = totals.idleUah + used, capacityUah = capacity)
        }
    }

    companion object {
        const val PHASE_MS = 30 * 60_000L
        const val LENGTH_MS = 9 * 3_600_000L
        private const val MIN_SEGMENT_MS = 10 * 60_000L
    }
}
