package com.n3ri.assistant.wake

import kotlin.math.max
import kotlin.math.sqrt

/**
 * Lets audio through to the keyword model only while it is louder than the background.
 * The model is the expensive part, so this keeps the processor idle in a quiet room.
 */
class SpeechGate {
    private val preRoll = ArrayDeque<FloatArray>()
    private var floor = START_FLOOR
    private var quietBlocks = 0

    var isOpen = false
        private set

    /** Returns the blocks that the model must process now. The list is empty while the gate is closed. */
    fun accept(block: FloatArray): List<FloatArray> {
        val level = rms(block)
        val loud = level > max(floor * RATIO, MIN_LEVEL)
        floor = max(if (level < floor) level else floor * RISE, MIN_FLOOR)

        if (loud) {
            quietBlocks = 0
            if (!isOpen) {
                isOpen = true
                return (preRoll + listOf(block)).also { preRoll.clear() }
            }
            return listOf(block)
        }
        if (isOpen) {
            if (++quietBlocks >= HOLD_BLOCKS) isOpen = false
            return listOf(block)
        }
        preRoll.addLast(block)
        if (preRoll.size > PRE_ROLL_BLOCKS) preRoll.removeFirst()
        return emptyList()
    }

    private fun rms(block: FloatArray): Float {
        var sum = 0f
        for (sample in block) sum += sample * sample
        return sqrt(sum / block.size)
    }

    companion object {
        const val BLOCK_SAMPLES = 3200 // 200 ms at 16 kHz
        private const val PRE_ROLL_BLOCKS = 8 // the model misses the phrase without 1.6 s of lead-in
        private const val HOLD_BLOCKS = 6
        private const val RATIO = 1.6f
        private const val RISE = 1.005f
        private const val START_FLOOR = 0.003f
        private const val MIN_FLOOR = 0.0003f
        private const val MIN_LEVEL = 0.0015f
    }
}
