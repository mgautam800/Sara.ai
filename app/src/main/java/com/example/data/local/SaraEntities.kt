package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class MemoryCategory(val label: String) {
    PREFERENCE("Preference"),
    PERSONAL_FACT("Personal Fact"),
    TASK("Task"),
    NOTE("Note"),
    BUSINESS("Business"),
    SUMMARY("Summary"),
}

@Entity(
    tableName = "memories",
    indices = [Index(value = ["category"]), Index(value = ["updatedAt"])],
)
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String,
    val title: String,
    val content: String,
    val isUserApproved: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "conversations",
    indices = [Index(value = ["updatedAt"])],
)
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

enum class MessageRole {
    USER,
    SARA,
}

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["conversationId"]), Index(value = ["timestamp"])],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val role: String,
    val text: String,
    val agentId: String,
    val runMode: String,
    val attachmentUri: String? = null,
    val screenshotUri: String? = null,
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "execution_history",
    indices = [Index(value = ["timestamp"]), Index(value = ["status"])],
)
data class ExecutionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val command: String,
    val intentType: String,
    val agentId: String,
    val status: String,
    val resultMessage: String,
    val timestamp: Long = System.currentTimeMillis(),
)
