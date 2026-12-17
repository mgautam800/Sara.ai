package com.example.core.engine

import com.example.core.model.AgentId
import com.example.data.local.ExecutionHistoryDao
import com.example.data.local.ExecutionHistoryEntity
import kotlinx.coroutines.flow.Flow

class ExecutionHistory(private val dao: ExecutionHistoryDao) {

    val recentExecutions: Flow<List<ExecutionHistoryEntity>> = dao.observeRecent()
    val failureCount: Flow<Int> = dao.observeFailureCount()

    suspend fun recordExecution(
        command: String,
        intentType: String,
        agentId: AgentId,
        success: Boolean,
        resultMessage: String,
    ) {
        dao.insert(
            ExecutionHistoryEntity(
                command = command,
                intentType = intentType,
                agentId = agentId.name,
                status = if (success) "SUCCESS" else "FAILED",
                resultMessage = resultMessage,
                timestamp = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun getLatest(): ExecutionHistoryEntity? = dao.getLatest()

    suspend fun clear() = dao.clear()
}
