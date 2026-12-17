package com.example.core.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.diagnostics.SaraErrorLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private const val TAG = "WakeWordEngine"

data class WakeWordConfig(
    val wakePhrase: String = "Hey SARA",
    val sensitivityThreshold: Float = 1100f,
    val triggerFramesRequired: Int = 3,
)

class WakeWordEngine(
    private val sessionManager: SaraAudioSessionManager,
) {
    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    @SuppressLint("MissingPermission")
    suspend fun awaitWakeTrigger(
        config: WakeWordConfig = WakeWordConfig(),
        isMicPrivacyEnabled: () -> Boolean,
        hasMicPermission: () -> Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isMicPrivacyEnabled() || !hasMicPermission()) {
            return@withContext false
        }

        val acquired = sessionManager.acquireMicOwner(MicSessionOwner.WAKE_WORD)
        if (!acquired) return@withContext false

        val sampleRate = 16_000
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, encoding)
            .coerceAtLeast(2048)

        val vad = VoiceActivityDetector(speechRmsThreshold = config.sensitivityThreshold)
        val buffer = ShortArray(minBuf / 2)
        var audioRecord: AudioRecord? = null

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                channelConfig,
                encoding,
                minBuf * 2,
            )

            if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                SaraErrorLogger.warn(TAG, "AudioRecord failed to initialize for wake-word monitor; backing off safely.")
                delay(1500L)
                return@withContext false
            }

            audioRecord.startRecording()
            var consecutiveSpeechFrames = 0

            while (currentCoroutineContext().isActive && isMicPrivacyEnabled()) {
                val read = audioRecord.read(buffer, 0, buffer.size)
                if (read > 0) {
                    val result = vad.analyzeFrame(buffer, read)
                    _audioLevel.value = result.normalizedLevel
                    if (result.isSpeechActive) {
                        consecutiveSpeechFrames++
                        if (consecutiveSpeechFrames >= config.triggerFramesRequired) {
                            SaraErrorLogger.info(TAG, "Voice energy burst detected; handing off to speech verifier for '${config.wakePhrase}'.")
                            return@withContext true
                        }
                    } else {
                        consecutiveSpeechFrames = 0
                    }
                } else {
                    delay(40)
                }
            }
            false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SaraErrorLogger.error(TAG, "AudioRecord wake-word monitor error", e)
            false
        } finally {
            _audioLevel.value = 0f
            runCatching {
                if (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop()
                }
            }
            runCatching { audioRecord?.release() }
            sessionManager.releaseMicOwner(MicSessionOwner.WAKE_WORD)
        }
    }

    fun matchesWakePhrase(transcript: String): Boolean {
        val lower = transcript.lowercase().trim()
        val wakeTokens = listOf("hey sara", "hi sara", "hello sara", "sara", "हे सारा", "सारा")
        return wakeTokens.any { lower.contains(it) }
    }

    fun stripWakePhrase(transcript: String): String {
        return transcript
            .replace(Regex("(?i)\\b(hey|hi|hello)?\\s*sara\\b[,:]?\\s*"), "")
            .replace("हे सारा", "")
            .replace("सारा", "")
            .trim()
    }
}
