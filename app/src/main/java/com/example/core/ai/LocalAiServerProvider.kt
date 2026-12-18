package com.example.core.ai

import com.example.core.model.LanguageMode
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private const val UNREACHABLE_COOLDOWN_MS = 15_000L

data class LocalServerHealth(
    val reachable: Boolean,
    val endpoint: String,
    val models: List<String> = emptyList(),
    val latencyMs: Long = 0L,
    val detail: String = "",
)

class LocalAiServerProvider(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(900, TimeUnit.MILLISECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build(),
) {
    private val moshi = Moshi.Builder().build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )
    private val lastUnreachableAtMs = ConcurrentHashMap<String, Long>()

    suspend fun checkHealth(
        endpoint: String,
        forceRefresh: Boolean = false,
    ): LocalServerHealth = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(endpoint)
        val now = System.currentTimeMillis()
        val lastFail = lastUnreachableAtMs[base]
        if (!forceRefresh && lastFail != null && (now - lastFail) < UNREACHABLE_COOLDOWN_MS) {
            return@withContext LocalServerHealth(
                reachable = false,
                endpoint = base,
                latencyMs = 0L,
                detail = "Standby (fast failover active for ${(UNREACHABLE_COOLDOWN_MS - (now - lastFail)) / 1000}s)",
            )
        }
        val startMs = now
        runCatching {
            val request = Request.Builder()
                .url("$base/v1/models")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                if (!response.isSuccessful) {
                    lastUnreachableAtMs[base] = System.currentTimeMillis()
                    return@withContext LocalServerHealth(
                        reachable = false,
                        endpoint = base,
                        latencyMs = latency,
                        detail = "HTTP ${response.code} from $base/v1/models",
                    )
                }
                lastUnreachableAtMs.remove(base)
                val rawBody = response.body?.string().orEmpty()
                val models = parseModels(rawBody)
                LocalServerHealth(
                    reachable = true,
                    endpoint = base,
                    models = models,
                    latencyMs = latency,
                    detail = if (models.isNotEmpty()) {
                        "Connected (${latency}ms) • Models: ${models.take(3).joinToString(", ")}"
                    } else {
                        "Connected (${latency}ms)"
                    },
                )
            }
        }.getOrElse { err ->
            lastUnreachableAtMs[base] = System.currentTimeMillis()
            LocalServerHealth(
                reachable = false,
                endpoint = base,
                latencyMs = System.currentTimeMillis() - startMs,
                detail = err.localizedMessage ?: "Connection refused",
            )
        }
    }

    fun streamChatCompletion(
        endpoint: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        languageMode: LanguageMode,
    ): Flow<String> = flow {
        val base = normalizeBaseUrl(endpoint)
        val effectivePrompt = systemPrompt.ifBlank { defaultSystemPrompt(languageMode) }
        val payload = mapOf(
            "model" to model.ifBlank { "llama-3.2-3b-instruct" },
            "stream" to true,
            "temperature" to 0.5,
            "messages" to listOf(
                mapOf("role" to "system", "content" to effectivePrompt),
                mapOf("role" to "user", "content" to userPrompt),
            ),
        )
        val payloadJson = mapAdapter.toJson(payload)

        val request = Request.Builder()
            .url("$base/v1/chat/completions")
            .post(payloadJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        val accumulated = StringBuilder()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Local AI server returned HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("Empty response body from local AI server")
            val contentType = response.header("Content-Type").orEmpty().lowercase()

            if (contentType.contains("text/event-stream")) {
                body.charStream().buffered().use { reader ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val line = reader.readLine() ?: break
                        val trimmed = line.trim()
                        if (!trimmed.startsWith("data:")) continue
                        val data = trimmed.removePrefix("data:").trim()
                        if (data == "[DONE]") break
                        val delta = extractSseDelta(data)
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            emit(accumulated.toString())
                        }
                    }
                }
            } else {
                val jsonText = body.string()
                val fullText = extractJsonContent(jsonText)
                if (!fullText.isNullOrBlank()) {
                    accumulated.append(fullText)
                    emit(accumulated.toString())
                }
            }
        }

        if (accumulated.isBlank()) {
            throw IOException("Local AI server returned an empty completion.")
        }
    }.flowOn(Dispatchers.IO)

    @Suppress("UNCHECKED_CAST")
    private fun parseModels(rawJson: String): List<String> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val map = mapAdapter.fromJson(rawJson) ?: return@runCatching emptyList()
            val data = map["data"] as? List<*> ?: return@runCatching emptyList()
            data.mapNotNull { item ->
                val obj = item as? Map<*, *>
                (obj?.get("id") as? String)?.takeIf { it.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    @Suppress("UNCHECKED_CAST")
    private fun extractSseDelta(data: String): String? = runCatching {
        val obj = mapAdapter.fromJson(data) ?: return null
        val choices = obj["choices"] as? List<*> ?: return null
        val choice = choices.firstOrNull() as? Map<*, *> ?: return null
        val delta = choice["delta"] as? Map<*, *>
        val deltaContent = delta?.get("content") as? String
        if (!deltaContent.isNullOrEmpty()) {
            deltaContent
        } else {
            val msg = choice["message"] as? Map<*, *>
            (msg?.get("content") as? String)?.takeIf { it.isNotEmpty() }
        }
    }.getOrNull()

    private fun extractJsonContent(raw: String): String? = runCatching {
        val obj = mapAdapter.fromJson(raw) ?: return null
        val choices = obj["choices"] as? List<*> ?: return null
        val choice = choices.firstOrNull() as? Map<*, *> ?: return null
        val msg = choice["message"] as? Map<*, *>
        (msg?.get("content") as? String)?.takeIf { it.isNotBlank() }
            ?: (choice["text"] as? String)?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun normalizeBaseUrl(endpoint: String): String {
        val cleaned = endpoint.trim().ifBlank { "http://127.0.0.1:8080" }.trimEnd('/')
        return cleaned.removeSuffix("/v1/chat/completions").removeSuffix("/v1/models").trimEnd('/')
    }

    private fun defaultSystemPrompt(languageMode: LanguageMode): String = when (languageMode) {
        LanguageMode.HINDI -> "You are SARA, a helpful concise AI assistant. Respond in natural Hindi (Devanagari)."
        LanguageMode.HINGLISH -> "You are SARA, a helpful concise AI assistant. Respond in natural Hinglish."
        LanguageMode.ENGLISH -> "You are SARA, a helpful concise AI assistant. Respond in clear English."
        LanguageMode.AUTO -> "You are SARA, a helpful concise AI assistant. Match the user's language."
    }
}
