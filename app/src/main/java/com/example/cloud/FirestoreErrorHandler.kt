package com.example.cloud

import android.util.Log
import com.example.diagnostics.SaraErrorLogger
import com.google.firebase.auth.FirebaseAuth
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types

private const val TAG = "FirestoreError"

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE,
}

data class FirestoreErrorInfo(
    val error: String,
    val operationType: OperationType,
    val path: String?,
    val authUserId: String?,
    val providerCount: Int,
)

fun handleFirestoreError(
    error: Throwable,
    operationType: OperationType,
    path: String?,
): Nothing {
    val auth = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
    val moshi = Moshi.Builder().build()
    val adapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )
    val errJson = adapter.toJson(
        mapOf(
            "error" to (error.localizedMessage ?: error.toString()),
            "operationType" to operationType.name.lowercase(),
            "path" to path,
            "authInfo" to mapOf(
                "userId" to auth?.uid,
                "email" to auth?.email,
                "emailVerified" to auth?.isEmailVerified,
                "providerCount" to (auth?.providerData?.size ?: 0),
            ),
        ),
    )
    Log.e(TAG, "Firestore Error: $errJson", error)
    SaraErrorLogger.error(TAG, "Firestore ${operationType.name} failed ($path): ${error.localizedMessage}", error)
    throw RuntimeException(errJson, error)
}
