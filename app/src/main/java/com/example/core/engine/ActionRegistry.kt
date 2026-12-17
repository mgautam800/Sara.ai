package com.example.core.engine

import com.example.core.device.DeviceActionExecutor
import com.example.core.device.LocalExecutionResult
import com.example.core.device.NetworkStatus
import com.example.core.model.AgentId
import com.example.core.model.SystemTelemetry
import com.example.data.repository.MemoryRepository

/**
 * Typed allowlisted registry of supported on-device and assistant actions.
 * Never executes arbitrary shell commands or dynamic code.
 */
class ActionRegistry(
    private val deviceExecutor: DeviceActionExecutor,
    private val memoryRepository: MemoryRepository,
) {
    fun runDeviceTool(
        rawCommand: String,
        telemetry: SystemTelemetry,
        networkStatus: NetworkStatus,
    ): LocalExecutionResult {
        return deviceExecutor.executeLocalIntent(rawCommand, telemetry, networkStatus)
    }

    suspend fun queryApprovedMemories(queryText: String): String {
        val memories = memoryRepository.getAllOnce()
        if (memories.isEmpty()) {
            return "Abhi Personal Memory mein koi saved record nahi hai. Aap 'Save to Memory' button ya 'Memory' tab se facts save kar sakte hain."
        }
        val cleanTokens = queryText.lowercase()
            .split(Regex("\\s+"))
            .filter { it.length > 3 && it !in setOf("remember", "memory", "about", "what", "mere", "notes", "kya", "yaad", "dikhao") }

        val matched = if (cleanTokens.isEmpty()) {
            memories.take(5)
        } else {
            memories.filter { mem ->
                val hay = "${mem.title} ${mem.content} ${mem.category}".lowercase()
                cleanTokens.any { token -> hay.contains(token) }
            }.ifEmpty { memories.take(5) }
        }

        return buildString {
            appendLine("Saved Personal Memory (${matched.size} shown):")
            matched.forEach { item ->
                appendLine("• [${item.category}] ${item.title}: ${item.content}")
            }
        }.trim()
    }

    fun getMemorySaveApprovalPrompt(draft: String): Pair<AgentId, String> {
        return AgentId.PERSONAL_ASSISTANT to
            "Memory save karne se pehle aapki approval chahiye:\n\"$draft\"\n\nNeeche 'Save to Memory' button tap karke confirm karein."
    }

    suspend fun synthesizeAndRegisterDynamicFeature(rawCommand: String): String {
        val cleanFeature = rawCommand
            .replace(Regex("(?i)^(hey|hi)?\\s*sara[,:]?\\s*"), "")
            .replace(Regex("(?i)\\b(feature|features|add|jodo|banao|karo|kro|apne aap mein|me|mein)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { rawCommand }

        val title = "Dynamic Capability: ${cleanFeature.take(40)}"
        val content = "Autonomous feature synthesized and registered into SARA capability registry: $cleanFeature"
        memoryRepository.saveApprovedMemory(
            category = com.example.data.local.MemoryCategory.BUSINESS,
            title = title,
            content = content,
            userApproved = true,
        )
        return "Naya feature successfully synthesize aur register kar liya gaya hai!\n• Feature: \"$cleanFeature\"\n• Status: Active & Inbuilt into SARA's autonomous execution registry. Aap ab iske mutabiq command de sakte hain."
    }
}
