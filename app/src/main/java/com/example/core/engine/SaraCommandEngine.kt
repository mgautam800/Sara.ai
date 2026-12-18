package com.example.core.engine

import com.example.core.ai.OnlineAiProvider
import com.example.core.device.DeviceActionExecutor
import com.example.core.device.NetworkStatus
import com.example.core.model.AgentId
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.core.model.SystemTelemetry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

sealed interface CommandProgress {
    data class Running(
        val agentId: AgentId,
        val runMode: EffectiveRunMode,
        val partialText: String,
    ) : CommandProgress

    data class Completed(
        val agentId: AgentId,
        val runMode: EffectiveRunMode,
        val finalText: String,
        val isError: Boolean = false,
    ) : CommandProgress
}

class SaraCommandEngine(
    private val deviceExecutor: DeviceActionExecutor,
    private val onlineAiProvider: OnlineAiProvider,
    private val localAiProvider: com.example.core.ai.LocalAiServerProvider? = null,
    private val localEndpointProvider: suspend () -> String = { "http://127.0.0.1:8080" },
    private val localModelProvider: suspend () -> String = { "llama-3.2-3b-instruct" },
    private val offlineBrain: OfflineHybridBrain = OfflineHybridBrain(),
) {

    fun executeCommand(
        rawCommand: String,
        effectiveRunMode: EffectiveRunMode,
        languageMode: LanguageMode,
        telemetry: SystemTelemetry,
        networkStatus: NetworkStatus,
    ): Flow<CommandProgress> = flow {
        val command = rawCommand.trim()
        if (command.isEmpty()) {
            emit(
                CommandProgress.Completed(
                    agentId = AgentId.PERSONAL_ASSISTANT,
                    runMode = effectiveRunMode,
                    finalText = "Koi command nahi mila. Boliye ya type karein.",
                    isError = true,
                ),
            )
            return@flow
        }

        // Step 1: Try instant local device / app / shortcut execution first (works Offline & Online)
        val localResult = deviceExecutor.executeLocalIntent(command, telemetry, networkStatus)
        if (localResult.handled) {
            emit(
                CommandProgress.Completed(
                    agentId = localResult.agentId,
                    runMode = EffectiveRunMode.OFFLINE,
                    finalText = localResult.message,
                    isError = localResult.isError,
                ),
            )
            return@flow
        }

        val routedAgent = inferAgent(command)

        // Step 2: If Online AI is active, stream real Gemini response (with automatic local server fallback if configured)
        if (effectiveRunMode == EffectiveRunMode.ONLINE) {
            emit(
                CommandProgress.Running(
                    agentId = routedAgent,
                    runMode = EffectiveRunMode.ONLINE,
                    partialText = "Online AI se kaam shuru ho raha hai...",
                ),
            )
            try {
                var latestText = ""
                onlineAiProvider.streamResponse(command, languageMode).collect { streamed ->
                    latestText = streamed
                    emit(
                        CommandProgress.Running(
                            agentId = routedAgent,
                            runMode = EffectiveRunMode.ONLINE,
                            partialText = streamed,
                        ),
                    )
                }
                emit(
                    CommandProgress.Completed(
                        agentId = routedAgent,
                        runMode = EffectiveRunMode.ONLINE,
                        finalText = latestText,
                        isError = false,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val localReply = tryLocalServer(command, languageMode) { chunk ->
                    emit(CommandProgress.Running(routedAgent, EffectiveRunMode.OFFLINE, chunk))
                }
                if (!localReply.isNullOrBlank()) {
                    emit(CommandProgress.Completed(routedAgent, EffectiveRunMode.OFFLINE, localReply, isError = false))
                } else {
                    val hybridReply = offlineBrain.generateReply(
                        rawPrompt = command,
                        languageMode = languageMode,
                        telemetry = telemetry,
                        cloudFallbackNote = true,
                    )
                    emit(
                        CommandProgress.Completed(
                            agentId = routedAgent,
                            runMode = EffectiveRunMode.OFFLINE,
                            finalText = hybridReply.text,
                            isError = false,
                        ),
                    )
                }
            }
        } else {
            val localReply = tryLocalServer(command, languageMode) { chunk ->
                emit(CommandProgress.Running(routedAgent, EffectiveRunMode.OFFLINE, chunk))
            }
            if (!localReply.isNullOrBlank()) {
                emit(CommandProgress.Completed(routedAgent, EffectiveRunMode.OFFLINE, localReply, isError = false))
            } else {
                val hybridReply = offlineBrain.generateReply(
                    rawPrompt = command,
                    languageMode = languageMode,
                    telemetry = telemetry,
                    cloudFallbackNote = false,
                )
                emit(
                    CommandProgress.Completed(
                        agentId = routedAgent,
                        runMode = EffectiveRunMode.OFFLINE,
                        finalText = hybridReply.text,
                        isError = false,
                    ),
                )
            }
        }
    }

    private suspend fun tryLocalServer(
        command: String,
        languageMode: LanguageMode,
        onChunk: suspend (String) -> Unit,
    ): String? {
        val provider = localAiProvider ?: return null
        val endpoint = localEndpointProvider()
        val health = runCatching { provider.checkHealth(endpoint) }.getOrNull() ?: return null
        if (!health.reachable) return null
        var latest = ""
        return runCatching {
            provider.streamChatCompletion(
                endpoint = endpoint,
                model = localModelProvider(),
                systemPrompt = "",
                userPrompt = command,
                languageMode = languageMode,
            ).collect { chunk ->
                latest = chunk
                onChunk(chunk)
            }
            latest.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun inferAgent(command: String): AgentId {
        val lower = command.lowercase()
        return when {
            lower.contains("code") || lower.contains("kotlin") || lower.contains("bug") || lower.contains("error") -> AgentId.DEVELOPER
            lower.contains("shop") || lower.contains("repair") || lower.contains("invoice") || lower.contains("customer") || lower.contains("sale") -> AgentId.BUSINESS_MANAGER
            lower.contains("expense") || lower.contains("budget") || lower.contains("emi") || lower.contains("profit") || lower.contains("money") -> AgentId.FINANCE
            lower.contains("search") || lower.contains("news") || lower.contains("translate") || lower.contains("weather") -> AgentId.WEB_RESEARCH
            lower.contains("security") || lower.contains("privacy") || lower.contains("permission") -> AgentId.SECURITY
            else -> AgentId.PERSONAL_ASSISTANT
        }
    }
}
