package com.example.cloud

import android.content.Context
import com.example.R
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.core.model.OperatingMode
import com.example.core.model.VoiceGender
import com.example.data.local.MemoryEntity
import com.example.data.local.SaraUserPreferences
import com.example.diagnostics.SaraErrorLogger
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.persistentCacheSettings
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val TAG = "SaraCloudSyncRepo"

class SaraCloudSyncRepository(context: Context) {
    private val appContext = context.applicationContext

    private val databaseId: String by lazy {
        appContext.getString(R.string.firestore_database_id)
    }

    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(databaseId).also { instance ->
            runCatching {
                instance.firestoreSettings = firestoreSettings {
                    setLocalCacheSettings(persistentCacheSettings {})
                }
            }
        }
    }

    private fun authenticatedUidMatches(uid: String): Boolean {
        val current = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
        return !current.isNullOrBlank() && current == uid
    }

    fun observeUserMemories(uid: String): Flow<List<CloudMemoryDoc>> {
        if (!authenticatedUidMatches(uid)) return flowOf(emptyList())
        val path = "users/$uid/memories"
        return db.collection("users").document(uid)
            .collection("memories")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots(MetadataChanges.EXCLUDE)
            .map { snap ->
                snap.toObjects(
                    CloudMemoryDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
            }
            .catch { err ->
                if (err is CancellationException) throw err
                val code = (err as? FirebaseFirestoreException)?.code
                if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    SaraErrorLogger.warn(TAG, "Firestore memories read denied cleanly for $path")
                    emit(emptyList())
                } else {
                    SaraErrorLogger.warn(TAG, "Firestore memories stream fallback ($path): ${err.localizedMessage}")
                    emit(emptyList())
                }
            }
    }

    fun observeUserConversations(uid: String): Flow<List<CloudConversationDoc>> {
        if (!authenticatedUidMatches(uid)) return flowOf(emptyList())
        val path = "users/$uid/conversations"
        return db.collection("users").document(uid)
            .collection("conversations")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(50)
            .snapshots(MetadataChanges.EXCLUDE)
            .map { snap ->
                snap.toObjects(
                    CloudConversationDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
            }
            .catch { err ->
                if (err is CancellationException) throw err
                SaraErrorLogger.warn(TAG, "Firestore conversations stream fallback ($path): ${err.localizedMessage}")
                emit(emptyList())
            }
    }

    suspend fun syncUserProfile(
        uid: String,
        displayName: String,
        email: String,
        prefs: SaraUserPreferences,
    ): Result<Unit> {
        if (!authenticatedUidMatches(uid)) return Result.success(Unit)
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val cached = runCatching { docRef.get(Source.CACHE).await() }.getOrNull()
            val exists = cached?.exists() ?: runCatching { docRef.get().await().exists() }.getOrDefault(false)

            val mutableFields = hashMapOf<String, Any?>(
                "displayName" to displayName.trim().ifBlank { "SARA User" }.take(120),
                "email" to email.trim().take(200),
                "languageMode" to prefs.languageMode.name,
                "operatingMode" to prefs.operatingMode.name,
                "voiceGender" to prefs.voiceGender.name,
                "speechSpeed" to prefs.speechSpeed.toDouble().coerceIn(0.5, 2.0),
                "speechPitch" to prefs.speechPitch.toDouble().coerceIn(0.5, 2.0),
                "speakResponsesAloud" to prefs.speakResponsesAloud,
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            if (exists) {
                docRef.update(mutableFields).await()
            } else {
                val createFields = HashMap(mutableFields).apply {
                    put("uid", uid)
                    put("createdAt", FieldValue.serverTimestamp())
                }
                docRef.set(createFields).await()
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: FirebaseFirestoreException) {
            SaraErrorLogger.warn(TAG, "Profile sync deferred/cached ($path): ${e.code}")
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                handleFirestoreError(e, OperationType.WRITE, path)
            }
            Result.failure(e)
        } catch (t: Throwable) {
            SaraErrorLogger.warn(TAG, "Profile sync warning ($path): ${t.localizedMessage}")
            Result.failure(t)
        }
    }

    suspend fun fetchUserProfileOnce(uid: String): CloudUserProfile? {
        if (!authenticatedUidMatches(uid)) return null
        return runCatching {
            val snap = db.collection("users").document(uid).get().await()
            if (snap.exists()) snap.toObject(CloudUserProfile::class.java) else null
        }.getOrNull()
    }

    suspend fun upsertMemory(
        uid: String,
        memory: MemoryEntity,
    ): Result<Unit> {
        if (!authenticatedUidMatches(uid)) return Result.success(Unit)
        val docId = "mem_${memory.id.coerceAtLeast(1L)}"
        val path = "users/$uid/memories/$docId"
        return try {
            val docRef = db.collection("users").document(uid)
                .collection("memories").document(docId)
            val cached = runCatching { docRef.get(Source.CACHE).await() }.getOrNull()
            val exists = cached?.exists() ?: runCatching { docRef.get().await().exists() }.getOrDefault(false)

            val mutableFields = hashMapOf<String, Any?>(
                "title" to memory.title.trim().take(160),
                "content" to memory.content.trim().ifBlank { memory.title.trim() }.take(4000),
                "category" to sanitizeMemoryCategory(memory.category),
                "isUserApproved" to memory.isUserApproved,
                "localId" to memory.id.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            if (exists) {
                docRef.update(mutableFields).await()
            } else {
                val createFields = HashMap(mutableFields).apply {
                    put("createdAt", FieldValue.serverTimestamp())
                }
                docRef.set(createFields).await()
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            SaraErrorLogger.warn(TAG, "Memory cloud sync queued/failed ($path): ${t.localizedMessage}")
            Result.failure(t)
        }
    }

    suspend fun deleteMemory(uid: String, localMemoryId: Long): Result<Unit> {
        if (!authenticatedUidMatches(uid)) return Result.success(Unit)
        val docId = "mem_${localMemoryId.coerceAtLeast(1L)}"
        return try {
            db.collection("users").document(uid)
                .collection("memories").document(docId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun upsertConversationSummary(
        uid: String,
        conversationId: Long,
        title: String,
        lastMessage: String,
        agentId: String,
        runMode: EffectiveRunMode,
    ): Result<Unit> {
        if (!authenticatedUidMatches(uid)) return Result.success(Unit)
        val docId = "conv_${conversationId.coerceAtLeast(1L)}"
        val path = "users/$uid/conversations/$docId"
        return try {
            val docRef = db.collection("users").document(uid)
                .collection("conversations").document(docId)
            val cached = runCatching { docRef.get(Source.CACHE).await() }.getOrNull()
            val exists = cached?.exists() ?: runCatching { docRef.get().await().exists() }.getOrDefault(false)

            val safeRunMode = when (runMode) {
                EffectiveRunMode.ONLINE -> "ONLINE"
                EffectiveRunMode.OFFLINE -> "OFFLINE"
            }

            val mutableFields = hashMapOf<String, Any?>(
                "title" to title.trim().ifBlank { "SARA Session" }.take(200),
                "lastMessage" to lastMessage.trim().take(4000),
                "agentId" to agentId.trim().ifBlank { "PERSONAL_ASSISTANT" }.take(64),
                "runMode" to safeRunMode,
                "localId" to conversationId.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            if (exists) {
                docRef.update(mutableFields).await()
            } else {
                val createFields = HashMap(mutableFields).apply {
                    put("createdAt", FieldValue.serverTimestamp())
                }
                docRef.set(createFields).await()
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            SaraErrorLogger.warn(TAG, "Conversation cloud sync queued/failed ($path): ${t.localizedMessage}")
            Result.failure(t)
        }
    }

    suspend fun checkFirestoreConnectivity(uid: String?): Boolean {
        if (uid.isNullOrBlank() || !authenticatedUidMatches(uid)) return false
        return runCatching {
            db.collection("users").document(uid).get(Source.SERVER).await()
            true
        }.getOrDefault(false)
    }

    private fun sanitizeMemoryCategory(raw: String): String {
        val allowed = setOf("PREFERENCE", "PERSONAL_FACT", "TASK", "NOTE", "BUSINESS", "SUMMARY")
        val upper = raw.trim().uppercase()
        return if (upper in allowed) upper else "NOTE"
    }

    companion object {
        fun parseLanguageMode(raw: String): LanguageMode =
            runCatching { LanguageMode.valueOf(raw) }.getOrDefault(LanguageMode.HINGLISH)

        fun parseOperatingMode(raw: String): OperatingMode =
            runCatching { OperatingMode.valueOf(raw) }.getOrDefault(OperatingMode.AUTO)

        fun parseVoiceGender(raw: String): VoiceGender =
            runCatching { VoiceGender.valueOf(raw) }.getOrDefault(VoiceGender.FEMALE)
    }
}
