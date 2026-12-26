package com.elvora.farmmanager.data.cloud

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class SignedInGoogleAccount(
    val email: String,
    val displayName: String,
)

sealed interface DriveAuthOutcome {
    data class Token(val accessToken: String) : DriveAuthOutcome
    data class NeedsConsent(val pendingIntent: PendingIntent) : DriveAuthOutcome
}

/**
 * Modern Android Google Sign-In via Credential Manager + least-privilege Drive appDataFolder authorization.
 * Uses only https://www.googleapis.com/auth/drive.appdata (hidden app-private folder — no access to user's Drive files).
 */
class GoogleAuthManager(private val context: Context) {
    private val credentialManager = CredentialManager.create(context)

    suspend fun signIn(activity: Activity, webClientId: String): Result<SignedInGoogleAccount> {
        val cleanClientId = webClientId.trim()
        if (cleanClientId.isBlank()) {
            return Result.failure(
                IllegalStateException(
                    "Google Web Client ID is not configured yet. Add your OAuth 2.0 Web Client ID in the Setup section below.",
                ),
            )
        }
        return try {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setServerClientId(cleanClientId)
                .setFilterByAuthorizedAccounts(false)
                .setAutoSelectEnabled(false)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val response = credentialManager.getCredential(
                request = request,
                context = activity,
            )
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                Result.success(
                    SignedInGoogleAccount(
                        email = googleCred.id,
                        displayName = googleCred.displayName?.takeIf { it.isNotBlank() }
                            ?: googleCred.id.substringBefore('@'),
                    ),
                )
            } else {
                Result.failure(IllegalStateException("Unexpected credential type received from Google Sign-In."))
            }
        } catch (_: GetCredentialCancellationException) {
            Result.failure(IllegalStateException("Google Sign-In cancelled."))
        } catch (_: NoCredentialException) {
            Result.failure(IllegalStateException("No Google account found on this device. Add a Google account in Android Settings and check your OAuth Client ID + SHA-1."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signOut() {
        runCatching {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        }
    }

    /**
     * Requests a fresh OAuth access token scoped exclusively to Drive appDataFolder.
     * May return [DriveAuthOutcome.NeedsConsent] the first time so the Activity can launch the consent sheet.
     */
    suspend fun authorizeDriveAppData(): Result<DriveAuthOutcome> = try {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_APP_DATA_SCOPE)))
            .build()

        val result = suspendCancellableCoroutine<AuthorizationResult> { cont ->
            Identity.getAuthorizationClient(context)
                .authorize(request)
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
        }

        if (result.hasResolution() && result.pendingIntent != null) {
            Result.success(DriveAuthOutcome.NeedsConsent(result.pendingIntent!!))
        } else {
            val token = result.accessToken
            if (token.isNullOrBlank()) {
                Result.failure(IllegalStateException("Google Drive authorization returned an empty access token."))
            } else {
                Result.success(DriveAuthOutcome.Token(token))
            }
        }
    } catch (e: Exception) {
        Result.failure(e)
    }

    fun extractTokenFromConsentResult(intent: Intent?): Result<String> {
        if (intent == null) {
            return Result.failure(IllegalStateException("Drive permission request was cancelled."))
        }
        return try {
            val authResult = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(intent)
            val token = authResult.accessToken
            if (token.isNullOrBlank()) {
                Result.failure(IllegalStateException("Drive access token not granted."))
            } else {
                Result.success(token)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val DRIVE_APP_DATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    }
}
