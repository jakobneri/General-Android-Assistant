package com.n3ri.assistant.wake

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.n3ri.assistant.Sensitivity

/** Finds "Hey Claude" in 16 kHz audio, on the phone. Use it from one thread only. */
class Detector(assets: AssetManager, sensitivity: Sensitivity) : AutoCloseable {
    private val gate = SpeechGate()
    private val spotter = KeywordSpotter(
        assets,
        KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "wake/encoder.int8.onnx",
                    decoder = "wake/decoder.onnx",
                    joiner = "wake/joiner.int8.onnx",
                ),
                tokens = "wake/tokens.txt",
                numThreads = 1,
            ),
            keywordsFile = "wake/keywords.txt",
            keywordsScore = sensitivity.score,
            keywordsThreshold = sensitivity.threshold,
            numTrailingBlanks = 0,
        ),
    )
    /**
     * The model works in steps of 320 ms. Two streams, half a step apart, find the phrase earlier
     * and also when one of them cuts it at a bad place.
     */
    private var streams = emptyList<OnlineStream>()

    val nextBlock get() = gate.nextBlock
    val isLoud get() = gate.isLoud

    fun accept(block: FloatArray): Boolean {
        for (part in gate.accept(block)) {
            if (streams.isEmpty()) {
                streams = List(2) { spotter.createStream("") }
                streams[1].acceptWaveform(FloatArray(HALF_STEP), SAMPLE_RATE)
            }
            if (streams.any { finds(it, part) }) {
                dropStreams()
                return true
            }
        }
        if (!gate.isOpen) dropStreams()
        return false
    }

    private fun finds(stream: OnlineStream, part: FloatArray): Boolean {
        stream.acceptWaveform(part, SAMPLE_RATE)
        while (spotter.isReady(stream)) {
            spotter.decode(stream)
            if (spotter.getResult(stream).keyword.isNotEmpty()) return true
        }
        return false
    }

    private fun dropStreams() {
        streams.forEach { it.release() }
        streams = emptyList()
    }

    override fun close() {
        dropStreams()
        spotter.release()
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val HALF_STEP = 2_560
    }
}
