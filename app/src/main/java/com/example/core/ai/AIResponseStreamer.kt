package com.example.core.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.core.model.LanguageMode
import com.example.data.local.SaraPreferencesStore
import com.example.diagnostics.SaraErrorLogger
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val TAG = "AIResponseStreamer"
private const val PRIMARY_TIMEOUT_MS = 12_000L
private const val FALLBACK_TIMEOUT_MS = 18_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

interface ConversationalAiStreamer {
    fun streamConversationTurn(
        userPrompt: String,
        conversationId: Long?,
        languageMode: LanguageMode,
        attachmentUri: String? = null,
        excludeMessageId: Long? = null,
    ): Flow<String>

    fun streamLocalServerTurn(
        userPrompt: String,
        conversationId: Long?,
        languageMode: LanguageMode,
        excludeMessageId: Long? = null,
    ): Flow<String>? = null
}

class AIResponseStreamer(
    context: Context,
    private val contextManager: ContextManager,
    private val localAiProvider: LocalAiServerProvider? = null,
    private val preferencesStore: SaraPreferencesStore? = null,
) : ConversationalAiStreamer {

    private val appContext = context.applicationContext
    private val modelCacheLock = Any()
    private var cachedPrompt: String? = null
    private var cachedPrimaryModel: GenerativeModel? = null
    private var cachedFallbackModel: GenerativeModel? = null

    suspend fun warmUp(languageMode: LanguageMode = LanguageMode.HINGLISH) {
        runCatching {
            val ctx = contextManager.buildMultiTurnContext(
                conversationId = null,
                languageMode = languageMode,
                excludeLatestMessageId = null,
            )
            getOrCreateModels(ctx.systemPrompt)
        }
    }

    private fun buildModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(systemPrompt) },
    )

    private fun getOrCreateModels(systemPrompt: String): Pair<GenerativeModel, GenerativeModel> {
        synchronized(modelCacheLock) {
            val primary = cachedPrimaryModel
            val fallback = cachedFallbackModel
            if (cachedPrompt == systemPrompt && primary != null && fallback != null) {
                return primary to fallback
            }
            // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW keeps latency low safely.
            val newPrimary = buildModel("gemini-4-hydrogen", ThinkingLevel.LOW, systemPrompt)
            val newFallback = buildModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, systemPrompt)
            cachedPrompt = systemPrompt
            cachedPrimaryModel = newPrimary
            cachedFallbackModel = newFallback
            return newPrimary to newFallback
        }
    }

    override fun streamConversationTurn(
        userPrompt: String,
        conversationId: Long?,
        languageMode: LanguageMode,
        attachmentUri: String?,
        excludeMessageId: Long?,
    ): Flow<String> = flow {
        val ctx = contextManager.buildMultiTurnContext(
            conversationId = conversationId,
            languageMode = languageMode,
            excludeLatestMessageId = excludeMessageId,
        )
        val (primaryModel, fallbackModel) = getOrCreateModels(ctx.systemPrompt)
        val attachedBitmap = attachmentUri?.let { decodeScaledBitmap(it) }
        val userContent: Content = content(role = "user") {
            if (attachedBitmap != null) {
                image(attachedBitmap)
            }
            text(userPrompt)
        }

        val accumulated = StringBuilder()
        var useFallback = false

        try {
            try {
                val chat = primaryModel.startChat(history = ctx.history)
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    chat.sendMessageStream(userContent).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            emit(accumulated.toString())
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                SaraErrorLogger.warn(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to gemini-3.5-flash-lite.")
                useFallback = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientFailure(e)) {
                    SaraErrorLogger.error(TAG, "Non-transient Gemini AI failure", e)
                    throw e
                }
                SaraErrorLogger.warn(TAG, "Primary model transient error; failing over: ${e.localizedMessage}")
                useFallback = true
            }

            if (useFallback) {
                accumulated.clear()
                val chat = fallbackModel.startChat(history = ctx.history)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    chat.sendMessageStream(userContent).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            emit(accumulated.toString())
                        }
                    }
                }
            }

            if (accumulated.isBlank()) {
                throw IllegalStateException("AI returned an empty response.")
            }
        } finally {
            if (attachedBitmap != null && !attachedBitmap.isRecycled) {
                attachedBitmap.recycle()
            }
        }
    }

    override fun streamLocalServerTurn(
        userPrompt: String,
        conversationId: Long?,
        languageMode: LanguageMode,
        excludeMessageId: Long?,
    ): Flow<String>? {
        val local = localAiProvider ?: return null
        val store = preferencesStore ?: return null
        return flow {
            val prefs = store.getSnapshot()
            if (!prefs.localAiEnabled) return@flow
            val health = local.checkHealth(prefs.localAiEndpoint)
            if (!health.reachable) return@flow
            val ctx = contextManager.buildMultiTurnContext(
                conversationId = conversationId,
                languageMode = languageMode,
                excludeLatestMessageId = excludeMessageId,
            )
            local.streamChatCompletion(
                endpoint = prefs.localAiEndpoint,
                model = prefs.localAiModel,
                systemPrompt = ctx.systemPrompt,
                userPrompt = userPrompt,
                languageMode = languageMode,
            ).collect { emit(it) }
        }
    }

    private suspend fun decodeScaledBitmap(uriString: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(uriString)
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                val raw = BitmapFactory.decodeStream(stream) ?: return@withContext null
                val maxSide = 1024
                if (raw.width <= maxSide && raw.height <= maxSide) {
                    raw
                } else {
                    val ratio = minOf(maxSide.toFloat() / raw.width, maxSide.toFloat() / raw.height)
                    val targetW = (raw.width * ratio).toInt().coerceAtLeast(1)
                    val targetH = (raw.height * ratio).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(raw, targetW, targetH, true).also {
                        raw.recycle()
                    }
                }
            }
        }.onFailure {
            Log.w(TAG, "Unable to decode attachment image: $uriString", it)
        }.getOrNull()
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException || e is java.io.IOException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }
}
