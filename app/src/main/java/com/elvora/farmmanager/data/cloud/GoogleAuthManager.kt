package com.elvora.farmmanager.data.cloud

import android.accounts.Account
import android.accounts.AccountManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AuthorizedDriveSession(
    val accessToken: String,
    val email: String?,
    val displayName: String?,
)

sealed interface DriveAuthOutcome {
    data class Ready(val session: AuthorizedDriveSession) : DriveAuthOutcome
    data class NeedsConsent(val pendingIntent: PendingIntent) : DriveAuthOutcome
}

class PlayServicesUnavailableException(
    val statusCode: Int,
    message: String,
) : IllegalStateException(message)

/**
 * Normal Android Google account connection + Drive appDataFolder authorization flow.
 * Uses Android's native Google account picker and Google Play Services AuthorizationClient —
 * no Web Client ID required.
 *
 * Scope is strictly least-privilege: https://www.googleapis.com/auth/drive.appdata
 * (hidden app-private folder; cannot see or edit any other Drive files).
 */
class GoogleAuthManager(private val context: Context) {

    /** Creates the standard Android "Choose a Google account" picker intent. */
    fun createAccountPickerIntent(currentEmail: String? = null): Intent {
        val selectedAccount = currentEmail?.takeIf { it.isNotBlank() }?.let { Account(it, GOOGLE_ACCOUNT_TYPE) }
        return AccountManager.newChooseAccountIntent(
            selectedAccount,
            null,
            arrayOf(GOOGLE_ACCOUNT_TYPE),
            null,
            null,
            null,
            null,
        )
    }

    /** Extracts the chosen Google account email from the picker Activity result. */
    fun extractChosenAccountEmail(data: Intent?): String? =
        data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.trim()?.takeIf { it.isNotBlank() }

    /**
     * Checks Google Play Services availability on this device.
     * Returns null when available, or an actionable error message when unavailable/outdated/disabled.
     */
    fun checkPlayServicesAvailability(): PlayServicesUnavailableException? {
        val availability = GoogleApiAvailability.getInstance()
        val status = availability.isGooglePlayServicesAvailable(context)
        val message = formatPlayServicesAvailabilityError(status, availability.getErrorString(status))
            ?: return null
        return PlayServicesUnavailableException(status, message)
    }

    /**
     * Authorizes Google Drive appDataFolder access for [accountEmail] (or prompts if needed).
     * Returns [DriveAuthOutcome.NeedsConsent] if the user hasn't granted Drive access yet.
     */
    suspend fun authorizeDriveAppData(accountEmail: String? = null): Result<DriveAuthOutcome> {
        checkPlayServicesAvailability()?.let { return Result.failure(it) }
        return try {
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_APP_DATA_SCOPE)))
        if (!accountEmail.isNullOrBlank()) {
            builder.setAccount(Account(accountEmail.trim(), GOOGLE_ACCOUNT_TYPE))
        }

        val result = suspendCancellableCoroutine<AuthorizationResult> { cont ->
            Identity.getAuthorizationClient(context)
                .authorize(builder.build())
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
                val cleanEmail = accountEmail?.trim()?.takeIf { it.isNotBlank() }
                Result.success(
                    DriveAuthOutcome.Ready(
                        AuthorizedDriveSession(
                            accessToken = token,
                            email = cleanEmail,
                            displayName = cleanEmail?.substringBefore('@'),
                        ),
                    ),
                )
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
    }

    fun extractSessionFromConsentResult(intent: Intent?, fallbackEmail: String? = null): Result<AuthorizedDriveSession> {
        if (intent == null) {
            return Result.failure(IllegalStateException("Google Drive connection was cancelled."))
        }
        return try {
            val authResult = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(intent)
            val token = authResult.accessToken
            if (token.isNullOrBlank()) {
                Result.failure(IllegalStateException("Google Drive access was not granted."))
            } else {
                val cleanEmail = fallbackEmail?.trim()?.takeIf { it.isNotBlank() }
                Result.success(
                    AuthorizedDriveSession(
                        accessToken = token,
                        email = cleanEmail,
                        displayName = cleanEmail?.substringBefore('@'),
                    ),
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Clears a rejected/expired OAuth access token from Play Services cache so the next authorize() fetches a fresh one. */
    suspend fun invalidateToken(accessToken: String): Result<Unit> {
        if (accessToken.isBlank()) return Result.success(Unit)
        return try {
            val request = ClearTokenRequest.builder()
                .setToken(accessToken)
                .build()
            suspendCancellableCoroutine<Unit> { cont ->
                Identity.getAuthorizationClient(context)
                    .clearToken(request)
                    .addOnSuccessListener { if (cont.isActive) cont.resume(Unit) }
                    .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Revokes this app's Google Drive access server-side and clears local cached tokens for [accountEmail]. */
    suspend fun revokeDriveAccess(accountEmail: String): Result<Unit> {
        val cleanEmail = accountEmail.trim()
        if (cleanEmail.isBlank()) return Result.success(Unit)
        return try {
            val request = RevokeAccessRequest.builder()
                .setAccount(Account(cleanEmail, GOOGLE_ACCOUNT_TYPE))
                .setScopes(listOf(Scope(DRIVE_APP_DATA_SCOPE)))
                .build()
            suspendCancellableCoroutine<Unit> { cont ->
                Identity.getAuthorizationClient(context)
                    .revokeAccess(request)
                    .addOnSuccessListener { if (cont.isActive) cont.resume(Unit) }
                    .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val GOOGLE_ACCOUNT_TYPE = "com.google"
        const val DRIVE_APP_DATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"

        /** Formats Google Play Services availability status into actionable user-facing text. */
        fun formatPlayServicesAvailabilityError(statusCode: Int, fallback: String = ""): String? =
            when (statusCode) {
                ConnectionResult.SUCCESS -> null
                ConnectionResult.SERVICE_MISSING ->
                    "Google Play Services is not installed on this device. Install it to use Google Drive backup."
                ConnectionResult.SERVICE_UPDATING ->
                    "Google Play Services is currently updating. Please try again in a moment."
                ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED ->
                    "Google Play Services needs to be updated to use Google Drive backup."
                ConnectionResult.SERVICE_DISABLED ->
                    "Google Play Services is disabled. Enable it in Android Settings to use Google Drive backup."
                ConnectionResult.SERVICE_INVALID ->
                    "Google Play Services on this device is invalid. Update or reinstall it to use Google Drive backup."
                else ->
                    fallback.takeIf { it.isNotBlank() }
                        ?.let { "Google Play Services is unavailable ($it). Try again after updating Play Services." }
                        ?: "Google Play Services is unavailable (code $statusCode)."
            }

        /** Formats Play Services / Drive authorization errors into actionable user-facing text. */
        fun formatAuthError(error: Throwable): String {
            if (error is PlayServicesUnavailableException) {
                return error.message ?: "Google Play Services is unavailable."
            }
            if (error is ApiException) {
                return when (error.statusCode) {
                    CommonStatusCodes.DEVELOPER_ERROR ->
                        "Google OAuth mismatch (code 10). Check Android OAuth client package name (com.elvora.farmmanager) and signing SHA-1."
                    CommonStatusCodes.NETWORK_ERROR ->
                        "Network error while contacting Google Play Services. Check internet and try again."
                    CommonStatusCodes.INVALID_ACCOUNT ->
                        "Selected Google account is unavailable. Please choose a Google account again."
                    CommonStatusCodes.SIGN_IN_REQUIRED ->
                        "Google account sign-in is required. Please reconnect your Google account."
                    CommonStatusCodes.API_NOT_CONNECTED ->
                        "Google Play Services authorization is unavailable on this device. Update Google Play Services and retry."
                    CommonStatusCodes.CANCELED ->
                        "Google Drive authorization was cancelled."
                    else ->
                        error.message?.takeIf { it.isNotBlank() }
                            ?: "Google authorization failed (code ${error.statusCode})."
                }
            }
            return error.message?.takeIf { it.isNotBlank() } ?: "Google Drive authorization failed."
        }
    }
}
