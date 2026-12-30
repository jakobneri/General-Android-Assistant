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
            numTrailingBlanks = 1,
        ),
    )
    private var stream: OnlineStream? = null

    fun accept(block: FloatArray): Boolean {
        for (part in gate.accept(block)) {
            val current = stream ?: spotter.createStream("").also { stream = it }
            current.acceptWaveform(part, SAMPLE_RATE)
            while (spotter.isReady(current)) {
                spotter.decode(current)
                if (spotter.getResult(current).keyword.isNotEmpty()) {
                    dropStream()
                    return true
                }
            }
        }
        if (!gate.isOpen) dropStream()
        return false
    }

    private fun dropStream() {
        stream?.release()
        stream = null
    }

    override fun close() {
        dropStream()
        spotter.release()
    }

    companion object {
        const val SAMPLE_RATE = 16_000
    }
}
