package com.example.core.engine

import com.example.core.model.LanguageMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class PendingSyncQuery(
    val id: String = UUID.randomUUID().toString(),
    val prompt: String,
    val conversationId: Long?,
    val languageMode: LanguageMode,
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Queues open-ended AI prompts made while offline or when cloud AI was unreachable,
 * so SARA automatically syncs and enriches them as soon as online connectivity resumes.
 */
class OfflineSyncQueue(private val maxCapacity: Int = 25) {

    private val lock = Any()
    private val queue = ArrayDeque<PendingSyncQuery>()

    private val _pendingItems = MutableStateFlow<List<PendingSyncQuery>>(emptyList())
    val pendingItems: StateFlow<List<PendingSyncQuery>> = _pendingItems.asStateFlow()

    fun enqueue(
        prompt: String,
        conversationId: Long?,
        languageMode: LanguageMode,
    ) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        synchronized(lock) {
            if (queue.any { it.prompt.equals(clean, ignoreCase = true) }) {
                return
            }
            if (queue.size >= maxCapacity) {
                queue.removeFirst()
            }
            queue.addLast(
                PendingSyncQuery(
                    prompt = clean,
                    conversationId = conversationId,
                    languageMode = languageMode,
                ),
            )
            _pendingItems.value = queue.toList()
        }
    }

    fun drainAll(): List<PendingSyncQuery> {
        synchronized(lock) {
            val snapshot = queue.toList()
            queue.clear()
            _pendingItems.value = emptyList()
            return snapshot
        }
    }

    fun clear() {
        synchronized(lock) {
            queue.clear()
            _pendingItems.value = emptyList()
        }
    }

    fun size(): Int = synchronized(lock) { queue.size }
}
