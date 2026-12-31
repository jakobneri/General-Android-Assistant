package com.n3ri.assistant.wake

import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Lets audio through to the keyword model only while it is louder than the background.
 * The model is the expensive part, so this keeps the processor idle in a quiet room.
 */
class SpeechGate {
    private val preRoll = ArrayDeque<FloatArray>()
    private var preRollSamples = 0
    private var floor = START_FLOOR
    private var quietSamples = 0

    var isOpen = false
        private set

    /** True if the last block was louder than the background. */
    var isLoud = false
        private set

    /** Short blocks save time at the end of the phrase, long ones save power while nobody speaks. */
    val nextBlock get() = if (isOpen) OPEN_BLOCK else CLOSED_BLOCK

    /** Returns the blocks that the model must process now. The list is empty while the gate is closed. */
    fun accept(block: FloatArray): List<FloatArray> {
        val level = rms(block)
        isLoud = level > max(floor * RATIO, MIN_LEVEL)
        floor = max(if (level < floor) level else floor * RISE.pow(block.size.toFloat() / CLOSED_BLOCK), MIN_FLOOR)

        if (isLoud) {
            quietSamples = 0
            if (!isOpen) {
                isOpen = true
                return (preRoll + listOf(block)).also {
                    preRoll.clear()
                    preRollSamples = 0
                }
            }
            return listOf(block)
        }
        if (isOpen) {
            quietSamples += block.size
            if (quietSamples >= HOLD) isOpen = false
            return listOf(block)
        }
        preRoll.addLast(block)
        preRollSamples += block.size
        while (preRollSamples - preRoll.first().size >= PRE_ROLL) preRollSamples -= preRoll.removeFirst().size
        return emptyList()
    }

    private fun rms(block: FloatArray): Float {
        var sum = 0f
        for (sample in block) sum += sample * sample
        return sqrt(sum / block.size)
    }

    companion object {
        // Samples at 16 kHz
        const val CLOSED_BLOCK = 3_200
        const val OPEN_BLOCK = 1_280
        private const val PRE_ROLL = 25_600 // the model misses the phrase without 1.6 s of lead-in
        private const val HOLD = 19_200
        private const val RATIO = 1.6f
        private const val RISE = 1.005f
        private const val START_FLOOR = 0.003f
        private const val MIN_FLOOR = 0.0003f
        private const val MIN_LEVEL = 0.0015f
    }
}
