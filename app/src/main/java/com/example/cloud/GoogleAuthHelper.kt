package com.example.cloud

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.diagnostics.SaraErrorLogger
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "GoogleAuthHelper"

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

object GoogleAuthHelper {

    fun authStateFlow(auth: FirebaseAuth = Firebase.auth): Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        trySend(auth.currentUser)
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    fun FirebaseUser.toSummary(): CloudUserSummary = CloudUserSummary(
        uid = uid,
        displayName = displayName?.takeIf { it.isNotBlank() } ?: email?.substringBefore("@") ?: "SARA User",
        email = email.orEmpty(),
        photoUrl = photoUrl?.toString(),
    )

    suspend fun attemptAutoSignIn(context: Context): Result<FirebaseUser?> {
        val existing = Firebase.auth.currentUser
        if (existing != null) return Result.success(existing)

        val activity = context.findActivity() ?: return Result.success(null)
        return try {
            val serverClientId = runCatching { context.getString(R.string.default_web_client_id) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: return Result.success(null)

            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(serverClientId)
                .setAutoSelectEnabled(true)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val credentialManager = CredentialManager.create(activity)
            val result = credentialManager.getCredential(request = request, context = activity)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                val authResult = Firebase.auth.signInWithCredential(firebaseCred).await()
                Result.success(authResult.user)
            } else {
                Result.success(null)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: NoCredentialException) {
            Result.success(null)
        } catch (t: Throwable) {
            SaraErrorLogger.warn(TAG, "Auto Google Sign-In skipped: ${t.localizedMessage}")
            Result.success(null)
        }
    }

    suspend fun signInWithGoogle(context: Context): Result<FirebaseUser> {
        val activity = context.findActivity()
            ?: return Result.failure(IllegalStateException("Google Sign-In requires an active screen (Activity)."))
        return try {
            val serverClientId = runCatching { context.getString(R.string.default_web_client_id) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: return Result.failure(IllegalStateException("Google Web Client ID not configured in google-services.json."))

            val signInOption = GetSignInWithGoogleOption.Builder(serverClientId)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()

            val credentialManager = CredentialManager.create(activity)
            val result = credentialManager.getCredential(request = request, context = activity)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                val authResult = Firebase.auth.signInWithCredential(firebaseCred).await()
                val user = authResult.user
                    ?: return Result.failure(IllegalStateException("Firebase Auth returned null user."))
                SaraErrorLogger.info(TAG, "Google Sign-In succeeded for ${user.email ?: user.uid}")
                Result.success(user)
            } else {
                Result.failure(IllegalStateException("Unexpected credential type returned by Google."))
            }
        } catch (e: GetCredentialCancellationException) {
            android.util.Log.w("Auth", "Google Sign-In cancelled by user or config", e)
            SaraErrorLogger.warn(TAG, "Google Sign-In cancel kar diya gaya.")
            Result.failure(IllegalStateException("Google Sign-In cancel kar diya gaya. Account select karke dubara try karein.", e))
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val friendly = when {
                t.localizedMessage?.contains("canceled", ignoreCase = true) == true ->
                    "Google Sign-In cancel kar diya gaya."
                t.localizedMessage?.contains("No credential", ignoreCase = true) == true ->
                    "Is device par Google account available nahi mila — offline/local mode chalta rahega."
                else -> "Google Sign-In fail hua: ${t.localizedMessage ?: "Retry karein"}"
            }
            SaraErrorLogger.warn(TAG, friendly)
            Result.failure(IllegalStateException(friendly, t))
        }
    }

    suspend fun signOut(
        context: Context,
        onBeforeAuthSignOut: () -> Unit = {},
    ) {
        withContext(NonCancellable) {
            runCatching { onBeforeAuthSignOut() }
            runCatching { Firebase.auth.signOut() }
            runCatching {
                CredentialManager.create(context.applicationContext)
                    .clearCredentialState(ClearCredentialStateRequest())
            }
            SaraErrorLogger.info(TAG, "Signed out from Firebase Cloud Sync cleanly.")
        }
    }
}
