package com.example.core.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.core.model.LanguageMode
import com.example.diagnostics.SaraErrorLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "VoiceRecognitionEngine"

data class RecognitionState(
    val isListening: Boolean = false,
    val partialText: String = "",
    val rmsNormalized: Float = 0f,
    val isAvailable: Boolean = true,
    val lastError: String? = null,
)

class VoiceRecognitionEngine(
    context: Context,
    private val sessionManager: SaraAudioSessionManager,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(
        RecognitionState(isAvailable = SpeechRecognizer.isRecognitionAvailable(appContext)),
    )
    val state: StateFlow<RecognitionState> = _state.asStateFlow()

    private var recognizer: SpeechRecognizer? = null
    private var timeoutWatchdogRunnable: Runnable? = null
    @Volatile
    private var sessionGeneration: Long = 0L

    fun isServiceAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening(
        languageMode: LanguageMode,
        onResult: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        startListeningInternal(
            languageMode = languageMode,
            preferOffline = false,
            allowOfflineRetry = true,
            onResult = onResult,
            onError = onError,
        )
    }

    private fun startListeningInternal(
        languageMode: LanguageMode,
        preferOffline: Boolean,
        allowOfflineRetry: Boolean,
        onResult: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                val msg = "Android Speech Recognition service unavailable on this device. Use keyboard input."
                _state.value = _state.value.copy(
                    isListening = false,
                    isAvailable = false,
                    lastError = msg,
                )
                SaraErrorLogger.warn(TAG, msg)
                onError(msg)
                return@post
            }

            if (!sessionManager.tryAcquireMicOwnerSync(MicSessionOwner.SPEECH_RECOGNIZER)) {
                val msg = "Microphone busy with another audio session."
                SaraErrorLogger.warn(TAG, msg)
                onError(msg)
                return@post
            }

            destroyInternal()
            val myGen = ++sessionGeneration

            runCatching {
                val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
                recognizer = sr

                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        if (myGen != sessionGeneration) return
                        sessionManager.transitionTo(AudioPipelineState.LISTENING)
                        _state.value = _state.value.copy(
                            isListening = true,
                            partialText = "",
                            lastError = null,
                        )
                        scheduleWatchdog(myGen, onError)
                    }

                    override fun onBeginningOfSpeech() = Unit

                    override fun onRmsChanged(rmsdB: Float) {
                        if (myGen != sessionGeneration) return
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        _state.value = _state.value.copy(rmsNormalized = normalized)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        if (myGen != sessionGeneration) return
                        _state.value = _state.value.copy(isListening = false, rmsNormalized = 0f)
                    }

                    override fun onError(error: Int) {
                        if (myGen != sessionGeneration) return
                        sessionGeneration++
                        cancelWatchdog()
                        destroyInternal()
                        sessionManager.releaseMicOwnerSync(MicSessionOwner.SPEECH_RECOGNIZER)

                        if (allowOfflineRetry &&
                            !preferOffline &&
                            (error == SpeechRecognizer.ERROR_NETWORK ||
                                error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                                error == SpeechRecognizer.ERROR_SERVER)
                        ) {
                            SaraErrorLogger.warn(TAG, "Speech network error=$error; retrying with offline recognizer.")
                            startListeningInternal(
                                languageMode = languageMode,
                                preferOffline = true,
                                allowOfflineRetry = false,
                                onResult = onResult,
                                onError = onError,
                            )
                            return
                        }

                        val message = mapSpeechError(error)
                        _state.value = _state.value.copy(
                            isListening = false,
                            rmsNormalized = 0f,
                            lastError = message,
                        )
                        SaraErrorLogger.warn(TAG, "SpeechRecognizer error=$error: $message")
                        onError(message)
                    }

                    override fun onResults(results: Bundle?) {
                        if (myGen != sessionGeneration) return
                        sessionGeneration++
                        cancelWatchdog()
                        val best = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        _state.value = _state.value.copy(
                            isListening = false,
                            rmsNormalized = 0f,
                            partialText = best,
                        )
                        sessionManager.releaseMicOwnerSync(MicSessionOwner.SPEECH_RECOGNIZER)
                        if (best.isNotEmpty()) {
                            onResult(best)
                        } else {
                            onError("Koi awaz sunayi nahi di. Phir se bolein.")
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (myGen != sessionGeneration) return
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        if (partial.isNotBlank()) {
                            _state.value = _state.value.copy(partialText = partial)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageMode.speechLocaleTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 400L)
                    if (preferOffline) {
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    }
                }
                scheduleWatchdog(myGen, onError, timeoutMs = 6_000L)
                sr.startListening(intent)
            }.onFailure { e ->
                sessionGeneration++
                sessionManager.releaseMicOwnerSync(MicSessionOwner.SPEECH_RECOGNIZER)
                val msg = "Failed to start microphone recognition: ${e.localizedMessage}"
                SaraErrorLogger.error(TAG, msg, e)
                _state.value = _state.value.copy(isListening = false, lastError = msg)
                onError(msg)
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            cancelWatchdog()
            runCatching { recognizer?.stopListening() }
            _state.value = _state.value.copy(isListening = false, rmsNormalized = 0f)
            sessionManager.releaseMicOwnerSync(MicSessionOwner.SPEECH_RECOGNIZER)
        }
    }

    fun cancelAndRelease() {
        mainHandler.post {
            sessionGeneration++
            cancelWatchdog()
            destroyInternal()
            _state.value = _state.value.copy(isListening = false, rmsNormalized = 0f)
            sessionManager.releaseMicOwnerSync(MicSessionOwner.SPEECH_RECOGNIZER)
        }
    }

    private fun scheduleWatchdog(
        expectedGen: Long,
        onError: (String) -> Unit,
        timeoutMs: Long = 14_000L,
    ) {
        cancelWatchdog()
        val runnable = Runnable {
            if (expectedGen == sessionGeneration) {
                sessionGeneration++
                SaraErrorLogger.warn(TAG, "SpeechRecognizer watchdog recovered hung listening session.")
                destroyInternal()
                _state.value = _state.value.copy(
                    isListening = false,
                    rmsNormalized = 0f,
                    lastError = "Voice session timed out and was auto-recovered.",
                )
                sessionManager.releaseMicOwnerSync(MicSessionOwner.SPEECH_RECOGNIZER)
                onError("Voice session reset — tap Mic to speak again.")
            }
        }
        timeoutWatchdogRunnable = runnable
        mainHandler.postDelayed(runnable, timeoutMs)
    }

    private fun cancelWatchdog() {
        timeoutWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutWatchdogRunnable = null
    }

    private fun destroyInternal() {
        cancelWatchdog()
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
    }

    private fun mapSpeechError(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio capture failed."
        SpeechRecognizer.ERROR_CLIENT -> "Speech client cancelled."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission not granted."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Speech recognition network unavailable. Type command or retry."
        SpeechRecognizer.ERROR_NO_MATCH -> "Awaz samajh nahi aayi — phir se bolein."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Microphone busy — ek second baad try karein."
        SpeechRecognizer.ERROR_SERVER -> "Speech server error."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Awaz nahi mili. Dobara bolne ke liye tap karein."
        else -> "Speech recognition error ($error)."
    }
}
