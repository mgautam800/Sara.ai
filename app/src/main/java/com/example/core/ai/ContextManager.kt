package com.example.core.ai

import com.example.core.model.LanguageMode
import com.example.data.local.MessageRole
import com.example.data.local.SaraPreferencesStore
import com.example.data.repository.ConversationRepository
import com.example.data.repository.MemoryRepository
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content

data class BuiltAiContext(
    val systemPrompt: String,
    val history: List<Content>,
)

class ContextManager(
    private val conversationRepository: ConversationRepository,
    private val memoryRepository: MemoryRepository,
    private val preferencesStore: SaraPreferencesStore,
) {
    suspend fun buildMultiTurnContext(
        conversationId: Long?,
        languageMode: LanguageMode,
        excludeLatestMessageId: Long? = null,
    ): BuiltAiContext {
        val prefs = preferencesStore.getSnapshot()
        val approvedMemories = if (prefs.useMemoryInContext) {
            memoryRepository.getAllOnce().filter { it.isUserApproved }.take(12)
        } else {
            emptyList()
        }

        val systemPrompt = buildString {
            appendLine("You are SARA (Smart Advanced Responsive Assistant), a Google Gemini-style intelligent personal AI operating assistant.")
            appendLine("Understand Hindi, Hinglish, and English naturally, including multi-turn follow-ups.")
            appendLine("You excel at: writing clean code (Kotlin, Python, JS, HTML), drafting structured forms/applications/invoices, summarizing research on companies or public figures, organizing notes/memories, and guiding Android actions.")
            appendLine("Honest Android 15 boundaries: never pretend you bypassed the system PIN/fingerprint lock screen, ran while the phone CPU was completely powered OFF, silently sideloaded/uninstalled APKs without user dialog, or silently spied inside other apps.")
            appendLine("Native tools already inside SARA handle: MediaProjection Screenshots, App Launching, Play Store App Downloads, Official App Uninstall dialogs, All Android Settings shortcuts, Flashlight, Volume, Battery, Alarms, and Personal Memory.")
            when (languageMode) {
                LanguageMode.HINDI -> appendLine("Primary response language: Hindi (Devanagari).")
                LanguageMode.HINGLISH -> appendLine("Primary response language: natural conversational Hinglish (Roman Hindi + English).")
                LanguageMode.ENGLISH -> appendLine("Primary response language: clear English.")
                LanguageMode.AUTO -> appendLine("Automatically match the user's language (Hindi, Hinglish, or English).")
            }
            if (approvedMemories.isNotEmpty()) {
                appendLine()
                appendLine("User-approved personal memories & notes you may reference accurately:")
                approvedMemories.forEach { mem ->
                    appendLine("- [${mem.category}] ${mem.title}: ${mem.content}")
                }
            }
        }

        val recentMessages = if (conversationId != null) {
            conversationRepository.getRecentContextMessages(conversationId, limit = 12)
                .filter { it.id != excludeLatestMessageId && it.text.isNotBlank() }
        } else {
            emptyList()
        }

        val sanitizedHistory = mutableListOf<Content>()
        var lastRole: String? = null
        for (msg in recentMessages) {
            val role = if (msg.role == MessageRole.USER.name) "user" else "model"
            if (sanitizedHistory.isEmpty() && role != "user") {
                continue
            }
            if (role == lastRole) {
                sanitizedHistory[sanitizedHistory.lastIndex] = content(role = role) {
                    text(msg.text.take(1500))
                }
            } else {
                sanitizedHistory.add(
                    content(role = role) {
                        text(msg.text.take(1500))
                    },
                )
                lastRole = role
            }
        }
        if (sanitizedHistory.size % 2 != 0) {
            sanitizedHistory.removeAt(sanitizedHistory.lastIndex)
        }

        return BuiltAiContext(
            systemPrompt = systemPrompt,
            history = sanitizedHistory,
        )
    }
}
