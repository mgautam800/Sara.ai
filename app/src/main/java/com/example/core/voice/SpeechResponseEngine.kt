package com.example.core.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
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
private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]")
private val MARKDOWN_CLEANUP_REGEX = Regex("[*`#_~]+")
private val MULTI_SPACE_REGEX = Regex("\\s+")

class SpeechResponseEngine(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager: AudioManager? = runCatching {
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }.getOrNull()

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
    private var isInitializing = false
    @Volatile
    private var activeUtteranceId: String? = null
    @Volatile
    private var pendingOnComplete: (() -> Unit)? = null
    @Volatile
    private var isPendingSpeak: Boolean = false
    @Volatile
    private var queuedRequest: PendingSpeakRequest? = null
    private var focusRequest: AudioFocusRequest? = null

    val isTtsActive: Boolean
        get() = isPendingSpeak || _isSpeaking.value

    init {
        initTts()
    }

    private fun initTts() {
        if (isInitializing) return
        isInitializing = true
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                isInitializing = false
                isReady = status == TextToSpeech.SUCCESS
                if (isReady) {
                    runCatching {
                        tts?.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build(),
                        )
                    }
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            if (utteranceId == activeUtteranceId) {
                                _isSpeaking.value = false
                                _activeMessageId.value = null
                                abandonAudioFocus()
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
                            abandonAudioFocus()
                            if (utteranceId == activeUtteranceId) {
                                val cb = pendingOnComplete
                                pendingOnComplete = null
                                activeUtteranceId = null
                                cb?.let { mainHandler.post(it) }
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _isSpeaking.value = false
                            _activeMessageId.value = null
                            abandonAudioFocus()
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
            isInitializing = false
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
        val clean = sanitizeForSpeech(text)
        if (clean.isBlank()) {
            onComplete?.invoke()
            return
        }
        if (!isReady || tts == null) {
            isPendingSpeak = true
            queuedRequest = PendingSpeakRequest(
                text = clean,
                languageMode = languageMode,
                voiceGender = voiceGender,
                speed = speed,
                pitch = pitch,
                messageId = messageId,
                onComplete = onComplete,
            )
            if (tts == null && !isInitializing) {
                initTts()
            }
            return
        }

        isPendingSpeak = true
        mainHandler.post {
            val engine = tts ?: run {
                isPendingSpeak = false
                onComplete?.invoke()
                return@post
            }

            requestAudioFocus()
            val activeLocale = resolveBestLocale(engine, clean, languageMode)
            @Suppress("DEPRECATION")
            runCatching { engine.language = activeLocale }

            runCatching {
                val matchingVoices = engine.voices?.filter {
                    it.locale.language == activeLocale.language && !it.isNetworkConnectionRequired
                }.orEmpty().ifEmpty {
                    engine.voices?.filter { it.locale.language == activeLocale.language }.orEmpty()
                }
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
            val chunks = splitIntoSpeechChunks(clean)
            val finalUtteranceId = UUID.randomUUID().toString()
            activeUtteranceId = finalUtteranceId
            pendingOnComplete = onComplete

            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }

            var speakStatus = TextToSpeech.ERROR
            chunks.forEachIndexed { index, chunk ->
                val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                val uttId = if (index == chunks.lastIndex) finalUtteranceId else "${finalUtteranceId}_$index"
                val status = engine.speak(chunk, queueMode, params, uttId)
                if (index == 0) {
                    speakStatus = status
                }
            }

            if (speakStatus != TextToSpeech.SUCCESS) {
                @Suppress("DEPRECATION")
                runCatching {
                    engine.language = Locale.getDefault()
                    engine.defaultVoice?.let { engine.voice = it }
                }
                chunks.forEachIndexed { index, chunk ->
                    val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                    val uttId = if (index == chunks.lastIndex) finalUtteranceId else "${finalUtteranceId}_$index"
                    val status = engine.speak(chunk, queueMode, params, uttId)
                    if (index == 0) {
                        speakStatus = status
                    }
                }
            }

            isPendingSpeak = false
            if (speakStatus == TextToSpeech.SUCCESS) {
                _isSpeaking.value = true
            } else {
                _isSpeaking.value = false
                _activeMessageId.value = null
                activeUtteranceId = null
                abandonAudioFocus()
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
            abandonAudioFocus()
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
            abandonAudioFocus()
            tts = null
            isReady = false
            _isSpeaking.value = false
            _activeMessageId.value = null
        }
    }

    private fun resolveBestLocale(
        engine: TextToSpeech,
        text: String,
        languageMode: LanguageMode,
    ): Locale {
        val hasDevanagari = DEVANAGARI_REGEX.containsMatchIn(text)
        val candidates = when {
            hasDevanagari || languageMode == LanguageMode.HINDI -> listOf(
                Locale.forLanguageTag("hi-IN"),
                Locale("hi"),
                Locale.forLanguageTag("en-IN"),
                Locale.US,
                Locale.getDefault(),
            )
            languageMode == LanguageMode.HINGLISH || languageMode == LanguageMode.AUTO -> listOf(
                Locale.forLanguageTag("en-IN"),
                Locale.forLanguageTag("hi-IN"),
                Locale.US,
                Locale.getDefault(),
            )
            else -> listOf(
                Locale.forLanguageTag("en-IN"),
                Locale.US,
                Locale.UK,
                Locale.getDefault(),
            )
        }
        return candidates.firstOrNull { candidate ->
            val availability = runCatching { engine.isLanguageAvailable(candidate) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            availability >= TextToSpeech.LANG_AVAILABLE
        } ?: Locale.getDefault()
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener { }
                    .build()
                focusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
                )
            }
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        }
    }

    companion object {
        internal fun sanitizeForSpeech(text: String): String {
            return text
                .replace("http://", "")
                .replace("https://", "")
                .replace(MARKDOWN_CLEANUP_REGEX, " ")
                .replace("•", ", ")
                .replace("\n", ". ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
                .take(1200)
        }

        internal fun splitIntoSpeechChunks(clean: String, maxChunkChars: Int = 340): List<String> {
            if (clean.length <= maxChunkChars) return listOf(clean)
            val result = mutableListOf<String>()
            val sentences = clean.split(Regex("(?<=[.!?।])\\s+"))
            val buffer = StringBuilder()
            for (sentence in sentences) {
                val trimmed = sentence.trim()
                if (trimmed.isEmpty()) continue
                if (buffer.isNotEmpty() && buffer.length + trimmed.length + 1 > maxChunkChars) {
                    result += buffer.toString().trim()
                    buffer.clear()
                }
                if (trimmed.length > maxChunkChars) {
                    var start = 0
                    while (start < trimmed.length) {
                        val end = (start + maxChunkChars).coerceAtMost(trimmed.length)
                        result += trimmed.substring(start, end).trim()
                        start = end
                    }
                } else {
                    if (buffer.isNotEmpty()) buffer.append(' ')
                    buffer.append(trimmed)
                }
            }
            if (buffer.isNotEmpty()) {
                result += buffer.toString().trim()
            }
            return result.ifEmpty { listOf(clean.take(maxChunkChars)) }
        }
    }
}
