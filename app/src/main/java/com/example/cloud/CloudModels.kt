package com.example.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    val uid: String = "",
    val displayName: String = "",
    val email: String = "",
    val languageMode: String = "HINGLISH",
    val operatingMode: String = "AUTO",
    val voiceGender: String = "FEMALE",
    val speechSpeed: Double = 1.0,
    val speechPitch: Double = 1.0,
    val speakResponsesAloud: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudMemoryDoc(
    @DocumentId val docId: String = "",
    val title: String = "",
    val content: String = "",
    val category: String = "NOTE",
    @get:PropertyName("isUserApproved")
    @PropertyName("isUserApproved")
    val isUserApproved: Boolean = true,
    val localId: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudConversationDoc(
    @DocumentId val docId: String = "",
    val title: String = "",
    val lastMessage: String = "",
    val agentId: String = "PERSONAL_ASSISTANT",
    val runMode: String = "ONLINE",
    val localId: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class CloudUserSummary(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String? = null,
)

sealed interface CloudSyncState {
    data object SignedOut : CloudSyncState
    data object Syncing : CloudSyncState
    data class Active(
        val syncedMemories: Int = 0,
        val syncedConversations: Int = 0,
        val lastSyncMs: Long = System.currentTimeMillis(),
        val fromOfflineCache: Boolean = false,
    ) : CloudSyncState

    data class OfflineCached(
        val syncedMemories: Int = 0,
        val syncedConversations: Int = 0,
        val detail: String = "Offline cache active — auto-syncs on reconnect",
    ) : CloudSyncState

    data class Error(val message: String) : CloudSyncState
}
