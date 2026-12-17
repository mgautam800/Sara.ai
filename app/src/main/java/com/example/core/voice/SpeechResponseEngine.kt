package com.example.core.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.core.model.LanguageMode
import com.example.core.model.VoiceGender
import com.example.diagnostics.SaraErrorLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "SpeechResponseEngine"

class SpeechResponseEngine(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _activeMessageId = MutableStateFlow<Long?>(null)
    val activeMessageId: StateFlow<Long?> = _activeMessageId.asStateFlow()

    private data class PendingSpeakRequest(
        val text: String,
        val languageMode: LanguageMode,
        val voiceGender: VoiceGender,
        val speed: Float,
        val pitch: Float,
        val messageId: Long?,
        val onComplete: (() -> Unit)?,
    )

    private var tts: TextToSpeech? = null
    @Volatile
    private var isReady = false
    @Volatile
    private var activeUtteranceId: String? = null
    @Volatile
    private var pendingOnComplete: (() -> Unit)? = null
    @Volatile
    private var isPendingSpeak: Boolean = false
    @Volatile
    private var queuedRequest: PendingSpeakRequest? = null

    val isTtsActive: Boolean
        get() = isPendingSpeak || _isSpeaking.value

    init {
        initTts()
    }

    private fun initTts() {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                isReady = status == TextToSpeech.SUCCESS
                if (isReady) {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                            _activeMessageId.value = null
                            if (utteranceId == activeUtteranceId) {
                                val cb = pendingOnComplete
                                pendingOnComplete = null
                                activeUtteranceId = null
                                cb?.let { mainHandler.post(it) }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                            _activeMessageId.value = null
                            if (utteranceId == activeUtteranceId) {
                                val cb = pendingOnComplete
                                pendingOnComplete = null
                                activeUtteranceId = null
                                cb?.let { mainHandler.post(it) }
                            }
                        }
                    })
                    queuedRequest?.let { req ->
                        queuedRequest = null
                        speak(
                            text = req.text,
                            languageMode = req.languageMode,
                            voiceGender = req.voiceGender,
                            speed = req.speed,
                            pitch = req.pitch,
                            messageId = req.messageId,
                            onComplete = req.onComplete,
                        )
                    }
                } else {
                    val dropped = queuedRequest
                    queuedRequest = null
                    isPendingSpeak = false
                    dropped?.onComplete?.let { mainHandler.post(it) }
                    SaraErrorLogger.warn(TAG, "TextToSpeech engine returned non-success status: $status")
                }
            }
        }.onFailure {
            val dropped = queuedRequest
            queuedRequest = null
            isPendingSpeak = false
            dropped?.onComplete?.let { cb -> mainHandler.post(cb) }
            SaraErrorLogger.error(TAG, "TextToSpeech init failed", it)
        }
    }

    fun speak(
        text: String,
        languageMode: LanguageMode,
        voiceGender: VoiceGender,
        speed: Float,
        pitch: Float,
        messageId: Long? = null,
        onComplete: (() -> Unit)? = null,
    ) {
        if (text.isBlank()) {
            onComplete?.invoke()
            return
        }
        if (!isReady) {
            isPendingSpeak = true
            queuedRequest = PendingSpeakRequest(
                text = text,
                languageMode = languageMode,
                voiceGender = voiceGender,
                speed = speed,
                pitch = pitch,
                messageId = messageId,
                onComplete = onComplete,
            )
            return
        }

        isPendingSpeak = true
        mainHandler.post {
            val engine = tts ?: run {
                isPendingSpeak = false
                onComplete?.invoke()
                return@post
            }

            val locale = when (languageMode) {
                LanguageMode.HINDI, LanguageMode.HINGLISH, LanguageMode.AUTO -> Locale.forLanguageTag("hi-IN")
                LanguageMode.ENGLISH -> Locale.forLanguageTag("en-IN")
            }

            val activeLocale = if (engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) {
                locale
            } else {
                Locale.US
            }
            @Suppress("DEPRECATION")
            engine.language = activeLocale

            // Pick natural female or male voice if installed on the device
            runCatching {
                val matchingVoices = engine.voices?.filter {
                    it.locale.language == activeLocale.language
                }.orEmpty()
                val preferred = when (voiceGender) {
                    VoiceGender.FEMALE -> matchingVoices.firstOrNull {
                        it.name.contains("female", ignoreCase = true) ||
                            it.name.contains("-f-", ignoreCase = true) ||
                            it.name.contains("hif", ignoreCase = true) ||
                            it.name.contains("sfg", ignoreCase = true)
                    }
                    VoiceGender.MALE -> matchingVoices.firstOrNull {
                        it.name.contains("male", ignoreCase = true) ||
                            it.name.contains("-m-", ignoreCase = true) ||
                            it.name.contains("him", ignoreCase = true)
                    }
                }
                if (preferred != null) {
                    engine.voice = preferred
                }
            }

            engine.setSpeechRate(speed.coerceIn(0.6f, 1.6f))
            val tunedPitch = when (voiceGender) {
                VoiceGender.FEMALE -> pitch.coerceIn(0.7f, 1.4f)
                VoiceGender.MALE -> (pitch * 0.88f).coerceIn(0.65f, 1.4f)
            }
            engine.setPitch(tunedPitch)

            _activeMessageId.value = messageId
            val clean = text
                .replace("**", "")
                .replace("`", "")
                .replace("#", "")
                .take(900)

            val utteranceId = UUID.randomUUID().toString()
            activeUtteranceId = utteranceId
            pendingOnComplete = onComplete

            val speakStatus = engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            isPendingSpeak = false
            if (speakStatus == TextToSpeech.SUCCESS) {
                _isSpeaking.value = true
            } else {
                _isSpeaking.value = false
                _activeMessageId.value = null
                activeUtteranceId = null
                val cb = pendingOnComplete
                pendingOnComplete = null
                cb?.invoke()
            }
        }
    }

    fun stop() {
        isPendingSpeak = false
        queuedRequest = null
        mainHandler.post {
            pendingOnComplete = null
            activeUtteranceId = null
            runCatching { tts?.stop() }
            _isSpeaking.value = false
            _activeMessageId.value = null
        }
    }

    fun release() {
        isPendingSpeak = false
        queuedRequest = null
        mainHandler.post {
            runCatching {
                tts?.stop()
                tts?.shutdown()
            }
            tts = null
            _isSpeaking.value = false
            _activeMessageId.value = null
        }
    }
}
