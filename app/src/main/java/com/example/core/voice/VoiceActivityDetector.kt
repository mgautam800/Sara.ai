package com.example.core.voice

import kotlin.math.sqrt

data class VadResult(
    val rmsEnergy: Float,
    val normalizedLevel: Float,
    val isSpeechActive: Boolean,
)

class VoiceActivityDetector(
    private val speechRmsThreshold: Float = 950f,
) {
    fun analyzeFrame(pcmBuffer: ShortArray, readSamples: Int): VadResult {
        if (readSamples <= 0) {
            return VadResult(rmsEnergy = 0f, normalizedLevel = 0f, isSpeechActive = false)
        }
        var sumSquares = 0.0
        for (i in 0 until readSamples) {
            val sample = pcmBuffer[i].toDouble()
            sumSquares += sample * sample
        }
        val rms = sqrt(sumSquares / readSamples).toFloat()
        val normalized = (rms / 6000f).coerceIn(0f, 1f)
        return VadResult(
            rmsEnergy = rms,
            normalizedLevel = normalized,
            isSpeechActive = rms >= speechRmsThreshold,
        )
    }
}
