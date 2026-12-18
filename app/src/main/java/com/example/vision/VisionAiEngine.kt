package com.example.vision

import android.graphics.Bitmap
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

private const val TAG = "VisionAiEngine"
private const val VISION_PRIMARY_TIMEOUT_MS = 28_000L
private const val VISION_FALLBACK_TIMEOUT_MS = 35_000L

sealed interface VisionAnalysisEvent {
    data class Streaming(
        val partialText: String,
        val offlineSnapshot: OfflineVisionSnapshot?,
    ) : VisionAnalysisEvent

    data class Completed(
        val finalText: String,
        val isOnlineResult: Boolean,
        val offlineSnapshot: OfflineVisionSnapshot?,
        val isError: Boolean = false,
    ) : VisionAnalysisEvent
}

class VisionAiEngine(
    private val frameBuffer: VisionFrameBuffer,
    private val offlineAnalyzer: OfflineVisionAnalyzer = OfflineVisionAnalyzer(),
) {
    private fun buildSystemPrompt(languageMode: LanguageMode): String = buildString {
        appendLine("You are SARA AI Vision — an intelligent real-time camera vision assistant on Android.")
        appendLine("You are looking directly at a live camera frame captured by the user's Front or Back camera.")
        appendLine("Capabilities you handle accurately:")
        appendLine("1. Object & scene understanding (describe clearly what is in front of the camera).")
        appendLine("2. Product, mobile phone, electronics, tool, machine, plant, and landmark identification.")
        appendLine("3. OCR text reading, document scanning & summary, and translating visible text into Hindi/English/Hinglish.")
        appendLine("4. Color, shape, condition, and visible damage / repair troubleshooting assessment.")
        appendLine("5. Approximate specs or price range ONLY when brand/model is clearly identifiable.")
        appendLine()
        appendLine("CRITICAL HONESTY & VOICE RULES:")
        appendLine("- Never invent or guess an exact smartphone model, brand, serial number, or price if logos/text/details are blurry or obscured.")
        appendLine("- If uncertain, clearly explain what visual features are visible and what cannot be confirmed with certainty.")
        appendLine("- Keep the answer clear, natural, and well-structured so it sounds great when SARA speaks it aloud.")
        when (languageMode) {
            LanguageMode.HINDI -> appendLine("- Respond in natural Hindi (Devanagari).")
            LanguageMode.HINGLISH -> appendLine("- Respond in natural conversational Hinglish (Roman Hindi + English).")
            LanguageMode.ENGLISH -> appendLine("- Respond in clear English.")
            LanguageMode.AUTO -> appendLine("- Match the user's language automatically (Hindi, Hinglish, or English).")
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

    fun analyzeCurrentScene(
        question: String,
        languageMode: LanguageMode,
        isOnline: Boolean,
        historyTurns: List<Pair<String, String>> = emptyList(),
        providedFrame: Bitmap? = null,
    ): Flow<VisionAnalysisEvent> = flow {
        val frame = providedFrame ?: frameBuffer.copyLatestFrame()
        if (frame == null) {
            emit(
                VisionAnalysisEvent.Completed(
                    finalText = "Camera frame abhi ready nahi hai. Camera ko open karke ek second wait karein aur dubara poochein.",
                    isOnlineResult = false,
                    offlineSnapshot = frameBuffer.latestSnapshot.value,
                    isError = true,
                ),
            )
            return@flow
        }

        val isFront = frameBuffer.isFrontCamera.value
        val snapshot = frameBuffer.latestSnapshot.value
            ?: offlineAnalyzer.analyzeBitmap(frame, languageMode, isFront)

        val cleanQuestion = question.trim().ifBlank {
            "Mere saamne camera mein kya dikhai de raha hai? Sab kuch detail mein batao."
        }

        if (!isOnline) {
            val offlineText = offlineAnalyzer.formatOfflineAnswer(
                question = cleanQuestion,
                snapshot = snapshot,
                languageMode = languageMode,
                offlineReasonNote = true,
            )
            emit(
                VisionAnalysisEvent.Completed(
                    finalText = offlineText,
                    isOnlineResult = false,
                    offlineSnapshot = snapshot,
                ),
            )
            return@flow
        }

        emit(
            VisionAnalysisEvent.Streaming(
                partialText = "SARA camera view dekh rahi hai...",
                offlineSnapshot = snapshot,
            ),
        )

        val promptText = buildString {
            appendLine("Active Camera Lens: ${if (isFront) "Front Camera" else "Back Camera"}")
            appendLine("On-device Pre-Scan Telemetry: ${snapshot.shortTelemetryLine()}")
            if (historyTurns.isNotEmpty()) {
                appendLine()
                appendLine("Recent visual conversation context:")
                historyTurns.takeLast(4).forEach { (role, msg) ->
                    appendLine("$role: $msg")
                }
            }
            appendLine()
            appendLine("User question: $cleanQuestion")
        }

        val inputContent = content {
            image(frame)
            text(promptText)
        }

        val primary = primaryModels.getValue(languageMode)
        val fallback = fallbackModels.getValue(languageMode)
        val accumulated = StringBuilder()
        var usedFallback = false

        try {
            withTimeout(VISION_PRIMARY_TIMEOUT_MS) {
                primary.generateContentStream(inputContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        emit(VisionAnalysisEvent.Streaming(accumulated.toString(), snapshot))
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary vision model timed out; failing over", e)
            usedFallback = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isTransientFailure(e)) {
                Log.w(TAG, "Primary vision model transient error; failing over", e)
                usedFallback = true
            } else {
                Log.e(TAG, "Vision AI error; falling back to offline vision", e)
                val offlineText = offlineAnalyzer.formatOfflineAnswer(
                    question = cleanQuestion,
                    snapshot = snapshot,
                    languageMode = languageMode,
                    offlineReasonNote = true,
                )
                emit(
                    VisionAnalysisEvent.Completed(
                        finalText = offlineText,
                        isOnlineResult = false,
                        offlineSnapshot = snapshot,
                    ),
                )
                return@flow
            }
        }

        if (usedFallback) {
            accumulated.clear()
            try {
                withTimeout(VISION_FALLBACK_TIMEOUT_MS) {
                    fallback.generateContentStream(inputContent).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            emit(VisionAnalysisEvent.Streaming(accumulated.toString(), snapshot))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Fallback vision model failed; using offline vision", e)
                val offlineText = offlineAnalyzer.formatOfflineAnswer(
                    question = cleanQuestion,
                    snapshot = snapshot,
                    languageMode = languageMode,
                    offlineReasonNote = true,
                )
                emit(
                    VisionAnalysisEvent.Completed(
                        finalText = offlineText,
                        isOnlineResult = false,
                        offlineSnapshot = snapshot,
                    ),
                )
                return@flow
            }
        }

        val finalReply = accumulated.toString().trim()
        if (finalReply.isEmpty()) {
            val offlineText = offlineAnalyzer.formatOfflineAnswer(
                question = cleanQuestion,
                snapshot = snapshot,
                languageMode = languageMode,
                offlineReasonNote = true,
            )
            emit(
                VisionAnalysisEvent.Completed(
                    finalText = offlineText,
                    isOnlineResult = false,
                    offlineSnapshot = snapshot,
                ),
            )
        } else {
            emit(
                VisionAnalysisEvent.Completed(
                    finalText = finalReply,
                    isOnlineResult = true,
                    offlineSnapshot = snapshot,
                ),
            )
        }
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException || e is java.io.IOException) {
            return true
        }
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            return "429" in msg || "503" in msg || "504" in msg || "unavailable" in msg || "overloaded" in msg
        }
        return false
    }
}
