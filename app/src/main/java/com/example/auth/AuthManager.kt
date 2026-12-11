package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.example.R
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "Auth"
private const val PHONE_OTP_TIMEOUT_SECONDS = 60L
private const val AUTO_SIGN_IN_TIMEOUT_MS = 4_500L
private const val GOOGLE_SIGN_IN_TIMEOUT_MS = 30_000L
private const val PHONE_SEND_GUARD_TIMEOUT_MS = 35_000L
private const val PHONE_VERIFY_TIMEOUT_MS = 20_000L

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun checkPlayServicesFatalError(context: Context): String? {
    return try {
        val api = GoogleApiAvailability.getInstance()
        val status = api.isGooglePlayServicesAvailable(context)
        if (status == ConnectionResult.SERVICE_MISSING ||
            status == ConnectionResult.SERVICE_DISABLED ||
            status == ConnectionResult.SERVICE_INVALID
        ) {
            val statusName = api.getErrorString(status)
            Log.e(TAG, "[AuthErrorDetector] flow=play_services_check code=PLAY_SERVICES_$statusName status=$status")
            "Google Play Services is unavailable ($statusName). Please update/enable Google Play Services or sign in with Phone OTP. [PLAY_SERVICES_$statusName]"
        } else {
            null
        }
    } catch (e: Exception) {
        Log.w(TAG, "[AuthErrorDetector] Play Services check skipped: ${e.message}")
        null
    }
}

private suspend fun syncGoogleProfileToFirebaseUser(googleCred: GoogleIdTokenCredential) {
    val user = Firebase.auth.currentUser ?: return
    val needsName = user.displayName.isNullOrBlank() && !googleCred.displayName.isNullOrBlank()
    val needsPhoto = user.photoUrl == null && googleCred.profilePictureUri != null
    if (!needsName && !needsPhoto) return
    val update = userProfileChangeRequest {
        if (needsName) displayName = googleCred.displayName
        if (needsPhoto) photoUri = googleCred.profilePictureUri
    }
    try {
        user.updateProfile(update).await()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Optional FirebaseUser profile sync skipped: ${e.message}")
    }
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope,
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    if (checkPlayServicesFatalError(activity) != null) {
        onUnauthenticated()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id).takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    } ?: run {
        Log.w(TAG, "[AuthErrorDetector] flow=auto_signin code=MISSING_DEFAULT_WEB_CLIENT_ID")
        onUnauthenticated()
        return
    }

    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val signedIn = withTimeoutOrNull(AUTO_SIGN_IN_TIMEOUT_MS) {
                val result = credentialManager.getCredential(activity, request)
                val credential = result.credential
                if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                    val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
                    Firebase.auth.signInWithCredential(firebaseCredential).await()
                    syncGoogleProfileToFirebaseUser(googleIdTokenCredential)
                    true
                } else {
                    false
                }
            }
            if (signedIn == true) {
                onAuthSuccess()
            } else {
                if (signedIn == null) {
                    Log.w(TAG, "[AuthErrorDetector] flow=auto_signin code=AUTO_SIGN_IN_TIMEOUT after ${AUTO_SIGN_IN_TIMEOUT_MS}ms")
                }
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "[AuthErrorDetector] flow=auto_signin type=${e::class.java.simpleName} msg=${e.message}")
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
) {
    val activity = context.findActivity() ?: run {
        Log.e(TAG, "[AuthErrorDetector] flow=google_signin code=MISSING_ACTIVITY")
        onAuthError("Unable to launch Google Sign-In without an Activity context. [MISSING_ACTIVITY]")
        return
    }
    val playServicesError = checkPlayServicesFatalError(activity)
    if (playServicesError != null) {
        onAuthError(playServicesError)
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id).takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    } ?: run {
        Log.e(TAG, "[AuthErrorDetector] flow=google_signin code=MISSING_DEFAULT_WEB_CLIENT_ID")
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found in google-services.json. [MISSING_DEFAULT_WEB_CLIENT_ID]")
        return
    }

    val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInWithGoogleOption)
        .build()

    scope.launch {
        try {
            val result = withTimeout(GOOGLE_SIGN_IN_TIMEOUT_MS) {
                credentialManager.getCredential(activity, request)
            }
            val credential = result.credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
                withTimeout(GOOGLE_SIGN_IN_TIMEOUT_MS) {
                    Firebase.auth.signInWithCredential(firebaseCredential).await()
                }
                syncGoogleProfileToFirebaseUser(googleIdTokenCredential)
                onAuthSuccess()
            } else {
                Log.e(TAG, "[AuthErrorDetector] flow=google_signin code=UNEXPECTED_CREDENTIAL type=${credential.type}")
                onAuthError("Unexpected credential type received (${credential.type}). [UNEXPECTED_CREDENTIAL]")
            }
        } catch (e: GetCredentialCancellationException) {
            AuthErrorDetector.logCancellation("google_signin", e)
            onAuthCancelled()
        } catch (e: TimeoutCancellationException) {
            onAuthError(AuthErrorDetector.diagnoseGoogleException("google_signin", e).userMessage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialException) {
            onAuthError(mapGoogleSignInException(e))
        } catch (e: Exception) {
            onAuthError(mapGoogleSignInException(e))
        }
    }
}

fun sendPhoneVerificationCode(
    context: Context,
    phoneNumberE164: String,
    resendToken: PhoneAuthProvider.ForceResendingToken?,
    scope: CoroutineScope,
    onCodeSent: (verificationId: String, token: PhoneAuthProvider.ForceResendingToken) -> Unit,
    onAutoVerified: () -> Unit,
    onVerificationFailed: (String) -> Unit,
    onCodeTimeout: (verificationId: String) -> Unit,
) {
    val activity = context.findActivity()
    if (activity == null) {
        Log.e(TAG, "[AuthErrorDetector] flow=phone_send_otp code=MISSING_ACTIVITY")
        onVerificationFailed("Activity context required for phone verification. [MISSING_ACTIVITY]")
        return
    }
    if (phoneNumberE164.isBlank()) {
        onVerificationFailed("Please enter a valid phone number with country code. [INVALID_PHONE]")
        return
    }

    val settled = AtomicBoolean(false)
    val guardJob = scope.launch {
        delay(PHONE_SEND_GUARD_TIMEOUT_MS)
        if (settled.compareAndSet(false, true)) {
            val diag = AuthErrorDetector.diagnosePhoneErrorCode("TIMEOUT")
            Log.e(TAG, "[AuthErrorDetector] flow=phone_send_otp code=${diag.code} cause=${diag.cause}")
            onVerificationFailed(diag.userMessage)
        }
    }

    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            settled.set(true)
            guardJob.cancel()
            scope.launch {
                try {
                    withTimeout(PHONE_VERIFY_TIMEOUT_MS) {
                        Firebase.auth.signInWithCredential(credential).await()
                    }
                    onAutoVerified()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onVerificationFailed(AuthErrorDetector.diagnosePhoneException("phone_auto_verify", e).userMessage)
                }
            }
        }

        override fun onVerificationFailed(e: FirebaseException) {
            settled.set(true)
            guardJob.cancel()
            onVerificationFailed(AuthErrorDetector.diagnosePhoneException("phone_send_otp", e).userMessage)
        }

        override fun onCodeSent(
            verificationId: String,
            token: PhoneAuthProvider.ForceResendingToken,
        ) {
            settled.set(true)
            guardJob.cancel()
            onCodeSent(verificationId, token)
        }

        override fun onCodeAutoRetrievalTimeOut(verificationId: String) {
            settled.set(true)
            guardJob.cancel()
            onCodeTimeout(verificationId)
        }
    }

    try {
        val optionsBuilder = PhoneAuthOptions.newBuilder(Firebase.auth)
            .setPhoneNumber(phoneNumberE164)
            .setTimeout(PHONE_OTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)

        if (resendToken != null) {
            optionsBuilder.setForceResendingToken(resendToken)
        }

        PhoneAuthProvider.verifyPhoneNumber(optionsBuilder.build())
    } catch (e: Exception) {
        if (settled.compareAndSet(false, true)) {
            guardJob.cancel()
            onVerificationFailed(AuthErrorDetector.diagnosePhoneException("phone_send_otp_init", e).userMessage)
        }
    }
}

fun verifyPhoneOtpCode(
    verificationId: String,
    otpCode: String,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
) {
    val trimmedOtp = otpCode.trim()
    if (!PhoneNumberValidator.isValidOtp(trimmedOtp)) {
        onAuthError("Please enter the 6-digit OTP code sent via SMS. [INVALID_OTP_FORMAT]")
        return
    }
    if (verificationId.isBlank()) {
        onAuthError("Verification session missing. Please request a new OTP. [MISSING_VERIFICATION_ID]")
        return
    }

    scope.launch {
        try {
            val credential = PhoneAuthProvider.getCredential(verificationId, trimmedOtp)
            withTimeout(PHONE_VERIFY_TIMEOUT_MS) {
                Firebase.auth.signInWithCredential(credential).await()
            }
            onAuthSuccess()
        } catch (e: TimeoutCancellationException) {
            onAuthError(AuthErrorDetector.diagnosePhoneException("phone_verify_otp", e).userMessage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onAuthError(AuthErrorDetector.diagnosePhoneException("phone_verify_otp", e).userMessage)
        }
    }
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {},
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
