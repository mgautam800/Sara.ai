package com.example.data.repository

import com.example.core.model.AgentId
import com.example.core.model.EffectiveRunMode
import com.example.data.local.ConversationDao
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity
import com.example.data.local.MessageRole
import kotlinx.coroutines.flow.Flow

class ConversationRepository(private val conversationDao: ConversationDao) {

    val conversations: Flow<List<ConversationEntity>> = conversationDao.observeConversations()

    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>> {
        return conversationDao.observeMessages(conversationId)
    }

    suspend fun getOrCreateActiveConversation(): Long {
        val latest = conversationDao.getLatestConversation()
        if (latest != null) return latest.id
        return createNewConversation("New Conversation")
    }

    suspend fun createNewConversation(title: String = "New Conversation"): Long {
        val now = System.currentTimeMillis()
        return conversationDao.insertConversation(
            ConversationEntity(
                title = title,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    suspend fun deleteConversation(conversationId: Long) {
        conversationDao.deleteConversation(conversationId)
    }

    suspend fun getRecentContextMessages(conversationId: Long, limit: Int = 10): List<MessageEntity> {
        return conversationDao.getRecentMessages(conversationId, limit).reversed()
    }

    suspend fun appendMessage(
        conversationId: Long,
        role: MessageRole,
        text: String,
        agentId: AgentId,
        runMode: EffectiveRunMode,
        attachmentUri: String? = null,
        screenshotUri: String? = null,
        isError: Boolean = false,
        updateTitleFromPrompt: String? = null,
    ): Long {
        val now = System.currentTimeMillis()
        val msgId = conversationDao.insertMessage(
            MessageEntity(
                conversationId = conversationId,
                role = role.name,
                text = text,
                agentId = agentId.name,
                runMode = runMode.name,
                attachmentUri = attachmentUri,
                screenshotUri = screenshotUri,
                isError = isError,
                timestamp = now,
            ),
        )
        if (!updateTitleFromPrompt.isNullOrBlank()) {
            val shortTitle = updateTitleFromPrompt.trim().take(36)
            conversationDao.updateConversationMeta(conversationId, shortTitle, now)
        }
        return msgId
    }
}
