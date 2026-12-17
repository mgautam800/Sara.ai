package com.example.core.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.core.model.LanguageMode
import com.example.core.model.VoiceGender
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceEngine"

data class VoiceStatus(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val partialTranscript: String = "",
    val lastError: String? = null,
    val isRecognitionAvailable: Boolean = true,
)

interface VoiceController {
    val voiceStatus: StateFlow<VoiceStatus>
    fun startListening(
        languageMode: LanguageMode,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit,
    )
    fun stopListening()
    fun speak(
        text: String,
        languageMode: LanguageMode,
        voiceGender: VoiceGender,
        speed: Float,
        pitch: Float,
    )
    fun stopSpeaking()
    fun release()
}

class AndroidVoiceController(
    context: Context,
) : VoiceController {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _voiceStatus = MutableStateFlow(
        VoiceStatus(isRecognitionAvailable = SpeechRecognizer.isRecognitionAvailable(appContext)),
    )
    override val voiceStatus: StateFlow<VoiceStatus> = _voiceStatus.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    init {
        initTts()
    }

    private fun initTts() {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                isTtsReady = status == TextToSpeech.SUCCESS
                if (isTtsReady) {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _voiceStatus.value = _voiceStatus.value.copy(isSpeaking = true)
                        }

                        override fun onDone(utteranceId: String?) {
                            _voiceStatus.value = _voiceStatus.value.copy(isSpeaking = false)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _voiceStatus.value = _voiceStatus.value.copy(isSpeaking = false)
                        }
                    })
                }
            }
        }.onFailure {
            Log.e(TAG, "Failed to initialize TextToSpeech", it)
        }
    }

    override fun startListening(
        languageMode: LanguageMode,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                val msg = "Device speech recognition service unavailable. Please type your command below."
                _voiceStatus.value = _voiceStatus.value.copy(
                    isListening = false,
                    isRecognitionAvailable = false,
                    lastError = msg,
                )
                onError(msg)
                return@post
            }

            stopSpeaking()
            destroyRecognizerInternal()

            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _voiceStatus.value = _voiceStatus.value.copy(
                        isListening = true,
                        partialTranscript = "",
                        lastError = null,
                    )
                }

                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _voiceStatus.value = _voiceStatus.value.copy(isListening = false)
                }

                override fun onError(error: Int) {
                    val message = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "Awaz samajh nahi aayi — phir se boliye ya type karein."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Koi awaz nahi mili. Phir se tap karein."
                        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Speech service network unavailable. Type command for instant offline run."
                        else -> "Speech recognition error ($error)."
                    }
                    _voiceStatus.value = _voiceStatus.value.copy(
                        isListening = false,
                        lastError = message,
                    )
                    onError(message)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    _voiceStatus.value = _voiceStatus.value.copy(
                        isListening = false,
                        partialTranscript = best,
                    )
                    if (best.isNotEmpty()) {
                        onFinalResult(best)
                    } else {
                        onError("No speech detected.")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (partial.isNotBlank()) {
                        _voiceStatus.value = _voiceStatus.value.copy(partialTranscript = partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageMode.speechLocaleTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            }
            recognizer.startListening(intent)
        }
    }

    override fun stopListening() {
        mainHandler.post {
            runCatching { speechRecognizer?.stopListening() }
            _voiceStatus.value = _voiceStatus.value.copy(isListening = false)
        }
    }

    override fun speak(
        text: String,
        languageMode: LanguageMode,
        voiceGender: VoiceGender,
        speed: Float,
        pitch: Float,
    ) {
        if (!isTtsReady || text.isBlank()) return
        mainHandler.post {
            val engine = tts ?: return@post
            val targetLocale = when (languageMode) {
                LanguageMode.HINDI, LanguageMode.HINGLISH, LanguageMode.AUTO -> Locale.forLanguageTag("hi-IN")
                LanguageMode.ENGLISH -> Locale.forLanguageTag("en-IN")
            }
            val availability = engine.isLanguageAvailable(targetLocale)
            @Suppress("DEPRECATION")
            if (availability >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = targetLocale
            } else {
                engine.language = Locale.US
            }

            engine.setSpeechRate(speed.coerceIn(0.6f, 1.6f))
            val adjustedPitch = when (voiceGender) {
                VoiceGender.MALE -> (pitch * 0.88f).coerceIn(0.65f, 1.4f)
                VoiceGender.FEMALE -> pitch.coerceIn(0.7f, 1.4f)
            }
            engine.setPitch(adjustedPitch)

            val cleanText = text.replace("**", "").replace("`", "").take(600)
            engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }
    }

    override fun stopSpeaking() {
        mainHandler.post {
            runCatching { tts?.stop() }
            _voiceStatus.value = _voiceStatus.value.copy(isSpeaking = false)
        }
    }

    private fun destroyRecognizerInternal() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    override fun release() {
        mainHandler.post {
            destroyRecognizerInternal()
            runCatching {
                tts?.stop()
                tts?.shutdown()
            }
            tts = null
        }
    }
}
