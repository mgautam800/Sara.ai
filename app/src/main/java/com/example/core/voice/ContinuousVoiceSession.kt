package com.example.core.voice

import com.example.core.model.LanguageMode
import com.example.core.model.VoiceGender
import com.example.diagnostics.SaraErrorLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "ContinuousVoiceSession"

class ContinuousVoiceSession(
    private val sessionManager: SaraAudioSessionManager,
    private val wakeWordEngine: WakeWordEngine,
    private val recognitionEngine: VoiceRecognitionEngine,
    private val speechEngine: SpeechResponseEngine,
) {
    private val _isBackgroundModeActive = MutableStateFlow(false)
    val isBackgroundModeActive: StateFlow<Boolean> = _isBackgroundModeActive.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private var loopJob: Job? = null

    fun startBackgroundLoop(
        scope: CoroutineScope,
        languageProvider: () -> LanguageMode,
        isMicPrivacyEnabled: () -> Boolean,
        hasMicPermission: () -> Boolean,
        allowDirectSpeechWithoutWakeWord: () -> Boolean = { false },
        onCommandRecognized: suspend (String) -> Unit,
    ) {
        if (loopJob?.isActive == true) return
        _isBackgroundModeActive.value = true
        _isPaused.value = false

        loopJob = scope.launch {
            SaraErrorLogger.info(TAG, "Always-ready background voice loop active.")
            var consecutiveErrors = 0
            while (_isBackgroundModeActive.value) {
                if (_isPaused.value || !isMicPrivacyEnabled() || !hasMicPermission()) {
                    sessionManager.transitionTo(
                        if (_isPaused.value) AudioPipelineState.PAUSED else AudioPipelineState.IDLE,
                    )
                    delay(600L)
                    continue
                }

                if (!recognitionEngine.isServiceAvailable()) {
                    SaraErrorLogger.warn(TAG, "Speech recognition service unavailable; sleeping 5s.")
                    delay(5000L)
                    continue
                }

                // Wait for TTS playback (including queued utterance) to finish before re-opening mic
                while (speechEngine.isTtsActive && _isBackgroundModeActive.value && !_isPaused.value) {
                    delay(150L)
                }

                val triggered = wakeWordEngine.awaitWakeTrigger(
                    isMicPrivacyEnabled = isMicPrivacyEnabled,
                    hasMicPermission = hasMicPermission,
                )

                if (!triggered || !_isBackgroundModeActive.value || _isPaused.value) {
                    delay(400L)
                    continue
                }

                var capturedTranscript: String? = null
                var recognitionErrored = false
                var recognitionDone = false

                recognitionEngine.startListening(
                    languageMode = languageProvider(),
                    onResult = { text ->
                        capturedTranscript = text
                        recognitionDone = true
                    },
                    onError = {
                        capturedTranscript = null
                        recognitionErrored = true
                        recognitionDone = true
                    },
                )

                var waitedMs = 0
                while (!recognitionDone && waitedMs < 9500 && _isBackgroundModeActive.value) {
                    delay(100L)
                    waitedMs += 100
                }
                if (!recognitionDone) {
                    recognitionEngine.stopListening()
                }

                if (recognitionErrored) {
                    consecutiveErrors++
                    val backoffMs = (1500L shl (consecutiveErrors - 1).coerceAtMost(2)).coerceAtMost(6000L)
                    delay(backoffMs)
                    continue
                }

                val transcript = capturedTranscript?.trim().orEmpty()
                if (transcript.isNotEmpty()) {
                    consecutiveErrors = 0
                }
                val directAllowed = allowDirectSpeechWithoutWakeWord()
                if (transcript.isNotEmpty() && (wakeWordEngine.matchesWakePhrase(transcript) || directAllowed)) {
                    val cleanedCommand = if (wakeWordEngine.matchesWakePhrase(transcript)) {
                        wakeWordEngine.stripWakePhrase(transcript)
                    } else {
                        transcript
                    }
                    if (cleanedCommand.isNotBlank()) {
                        sessionManager.transitionTo(AudioPipelineState.PROCESSING)
                        try {
                            onCommandRecognized(cleanedCommand)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            SaraErrorLogger.error(TAG, "Error handling background command", t)
                        }
                        while (speechEngine.isTtsActive && _isBackgroundModeActive.value && !_isPaused.value) {
                            delay(150L)
                        }
                        delay(300L)
                    } else {
                        sessionManager.transitionTo(AudioPipelineState.RESPONDING)
                        speechEngine.speak(
                            text = "Ji, main sun rahi hoon — boliye?",
                            languageMode = languageProvider(),
                            voiceGender = VoiceGender.FEMALE,
                            speed = 1.0f,
                            pitch = 1.0f,
                        )
                        while (speechEngine.isTtsActive && _isBackgroundModeActive.value && !_isPaused.value) {
                            delay(150L)
                        }
                        delay(300L)
                    }
                }
                delay(350L)
            }
            sessionManager.forceReset()
        }
    }

    fun pause() {
        _isPaused.value = true
        recognitionEngine.stopListening()
        speechEngine.stop()
        sessionManager.transitionTo(AudioPipelineState.PAUSED)
    }

    fun resume() {
        _isPaused.value = false
        sessionManager.transitionTo(AudioPipelineState.IDLE)
    }

    fun stop() {
        _isBackgroundModeActive.value = false
        _isPaused.value = false
        loopJob?.cancel()
        loopJob = null
        recognitionEngine.cancelAndRelease()
        speechEngine.stop()
        sessionManager.forceReset()
    }
}
