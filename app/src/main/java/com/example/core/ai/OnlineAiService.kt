package com.example.core.ai

import android.util.Log
import com.example.core.model.LanguageMode
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "OnlineAiService"
private const val PRIMARY_TIMEOUT_MS = 12_000L
private const val FALLBACK_TIMEOUT_MS = 18_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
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

interface OnlineAiProvider {
    fun streamResponse(
        userCommand: String,
        languageMode: LanguageMode,
    ): Flow<String>
}

class FirebaseOnlineAiProvider : OnlineAiProvider {

    private fun buildSystemPrompt(languageMode: LanguageMode): String = buildString {
        appendLine("You are SARA (Smart Advanced Responsive Assistant), a helpful, respectful, concise personal AI operating assistant.")
        appendLine("Keep responses actionable, clear, and direct so they read well on mobile and sound natural when spoken aloud.")
        appendLine("Never claim you silently executed device actions you did not run, and never generate unsafe shell commands.")
        when (languageMode) {
            LanguageMode.HINDI -> appendLine("Respond in natural Hindi (Devanagari).")
            LanguageMode.HINGLISH -> appendLine("Respond in natural conversational Hinglish (Roman Hindi + English).")
            LanguageMode.ENGLISH -> appendLine("Respond in clear English.")
            LanguageMode.AUTO -> appendLine("Match the user's language automatically (Hindi, Hinglish, or English).")
        }
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        languageMode: LanguageMode,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(buildSystemPrompt(languageMode)) },
    )

    private val primaryModels by lazy {
        LanguageMode.entries.associateWith { mode ->
            createModel("gemini-4-hydrogen", ThinkingLevel.LOW, mode)
        }
    }

    private val fallbackModels by lazy {
        LanguageMode.entries.associateWith { mode ->
            createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, mode)
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException || e is java.io.IOException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    override fun streamResponse(
        userCommand: String,
        languageMode: LanguageMode,
    ): Flow<String> = flow {
        val primary = primaryModels.getValue(languageMode)
        val fallback = fallbackModels.getValue(languageMode)

        val accumulated = StringBuilder()
        var usedFallback = false

        try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                primary.generateContentStream(userCommand).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        emit(accumulated.toString())
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
            usedFallback = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                Log.e(TAG, "Non-transient Online AI error", e)
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; failing over", e)
            usedFallback = true
        }

        if (usedFallback) {
            accumulated.clear()
            withTimeout(FALLBACK_TIMEOUT_MS) {
                fallback.generateContentStream(userCommand).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        emit(accumulated.toString())
                    }
                }
            }
        }

        if (accumulated.isBlank()) {
            throw IllegalStateException("Online AI returned an empty response.")
        }
    }
}
