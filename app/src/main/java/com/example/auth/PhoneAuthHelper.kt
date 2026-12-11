package com.example.auth

import android.util.Log
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthMissingActivityForRecaptchaException
import kotlinx.coroutines.TimeoutCancellationException

data class CountryCodeOption(
    val countryName: String,
    val dialCode: String,
    val flagEmoji: String,
    val placeholder: String,
)

data class AuthDiagnosticResult(
    val code: String,
    val userMessage: String,
    val cause: String,
)

object PhoneAuthCatalog {
    val countries: List<CountryCodeOption> = listOf(
        CountryCodeOption("Bangladesh", "+880", "🇧🇩", "01712345678"),
        CountryCodeOption("India", "+91", "🇮🇳", "9876543210"),
        CountryCodeOption("United States", "+1", "🇺🇸", "4155552671"),
        CountryCodeOption("United Kingdom", "+44", "🇬🇧", "7911123456"),
        CountryCodeOption("UAE", "+971", "🇦🇪", "501234567"),
        CountryCodeOption("Saudi Arabia", "+966", "🇸🇦", "512345678"),
        CountryCodeOption("Malaysia", "+60", "🇲🇾", "123456789"),
        CountryCodeOption("Singapore", "+65", "🇸🇬", "81234567"),
    )
}

object PhoneNumberValidator {

    private val dialCodeRegex = Regex("^\\+[1-9]\\d{0,3}$")
    private val e164Regex = Regex("^\\+[1-9]\\d{6,14}$")
    private val bangladeshMobileRegex = Regex("^\\+8801[3-9]\\d{8}$")

    fun normalizeToE164(dialCode: String, rawLocalNumber: String): Result<String> {
        val cleanDial = dialCode.trim().replace(Regex("[\\s\\-()]"), "").let {
            if (it.startsWith("+")) it else "+$it"
        }
        if (!dialCodeRegex.matches(cleanDial)) {
            return Result.failure(IllegalArgumentException("Please enter a valid country code (e.g., +880)."))
        }

        val strippedInput = rawLocalNumber.trim().replace(Regex("[\\s\\-().]"), "")
        if (strippedInput.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter your phone number."))
        }

        // If user pasted full E.164 directly into the phone box, normalize intelligently
        val digitsOnly = strippedInput.removePrefix("+")
        if (!digitsOnly.all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("Phone number can only contain digits."))
        }

        val dialDigits = cleanDial.removePrefix("+")
        var subscriberDigits = if (strippedInput.startsWith("+") && digitsOnly.startsWith(dialDigits)) {
            digitsOnly.removePrefix(dialDigits)
        } else if (digitsOnly.startsWith(dialDigits) && digitsOnly.length > dialDigits.length + 6) {
            digitsOnly.removePrefix(dialDigits)
        } else {
            digitsOnly
        }

        if (cleanDial == "+880") {
            if (subscriberDigits.startsWith("0")) {
                subscriberDigits = subscriberDigits.drop(1)
            }
            val fullNumber = "$cleanDial$subscriberDigits"
            if (!bangladeshMobileRegex.matches(fullNumber)) {
                return Result.failure(
                    IllegalArgumentException("Enter a valid Bangladesh mobile number (e.g., 01712345678 or 1712345678).")
                )
            }
            return Result.success(fullNumber)
        }

        // Strip single leading trunk '0' for non-NANP countries if user included it
        if (cleanDial != "+1" && subscriberDigits.startsWith("0")) {
            subscriberDigits = subscriberDigits.drop(1)
        }

        val fullNumber = "$cleanDial$subscriberDigits"
        if (!e164Regex.matches(fullNumber)) {
            return Result.failure(
                IllegalArgumentException("Enter a valid phone number with country code (7–15 digits).")
            )
        }
        return Result.success(fullNumber)
    }

    fun isValidOtp(code: String): Boolean {
        val trimmed = code.trim()
        return trimmed.length == 6 && trimmed.all { it.isDigit() }
    }
}

object AuthErrorDetector {
    private const val TAG = "Auth"

    fun diagnoseGoogleErrorCode(
        errorCode: String?,
        exceptionType: String? = null,
        fallbackMessage: String? = null,
    ): AuthDiagnosticResult {
        return when {
            errorCode == "TIMEOUT" || exceptionType == "TimeoutCancellationException" -> AuthDiagnosticResult(
                code = "AUTH_TIMEOUT",
                userMessage = "Google Sign-In timed out waiting for account picker. Please check Google Play Services and internet connection, then try again. [AUTH_TIMEOUT]",
                cause = "Credential Manager or Firebase Auth did not respond before timeout.",
            )
            exceptionType == "NoCredentialException" || errorCode == "NO_CREDENTIAL" -> AuthDiagnosticResult(
                code = "NO_CREDENTIAL",
                userMessage = "No Google account found on this device. Add a Google account in device Settings or sign in with Phone OTP. [NO_CREDENTIAL]",
                cause = "Device has no active Google account available for Credential Manager.",
            )
            exceptionType == "GetCredentialProviderConfigurationException" || errorCode == "PROVIDER_CONFIG_ERROR" -> AuthDiagnosticResult(
                code = "PROVIDER_CONFIG_ERROR",
                userMessage = "Google Sign-In service is unavailable or Google Play Services needs an update on this device. [PROVIDER_CONFIG_ERROR]",
                cause = "Credential Manager Play Services provider missing, outdated, or misconfigured.",
            )
            exceptionType == "GetCredentialUnsupportedException" || errorCode == "CREDENTIAL_UNSUPPORTED" -> AuthDiagnosticResult(
                code = "CREDENTIAL_UNSUPPORTED",
                userMessage = "Credential Manager is not supported on this device/Play Services version. Please sign in with Phone OTP. [CREDENTIAL_UNSUPPORTED]",
                cause = "Device lacks Credential Manager support.",
            )
            exceptionType == "GetCredentialInterruptedException" || errorCode == "CREDENTIAL_INTERRUPTED" -> AuthDiagnosticResult(
                code = "CREDENTIAL_INTERRUPTED",
                userMessage = "Google Sign-In was interrupted. Please tap Sign in with Google again. [CREDENTIAL_INTERRUPTED]",
                cause = "System interrupted the credential selection flow.",
            )
            exceptionType == "GoogleIdTokenParsingException" || errorCode == "INVALID_ID_TOKEN" -> AuthDiagnosticResult(
                code = "INVALID_ID_TOKEN",
                userMessage = "Received an invalid Google ID token. Please verify default_web_client_id and SHA-1/SHA-256 in Firebase Console. [INVALID_ID_TOKEN]",
                cause = "Failed to parse GoogleIdTokenCredential from CustomCredential bundle.",
            )
            errorCode == "ERROR_OPERATION_NOT_ALLOWED" -> AuthDiagnosticResult(
                code = "ERROR_OPERATION_NOT_ALLOWED",
                userMessage = "Google Sign-In provider is disabled in Firebase Console. Enable Google under Authentication → Sign-in method. [ERROR_OPERATION_NOT_ALLOWED]",
                cause = "Google Sign-In provider disabled on Firebase project.",
            )
            errorCode == "ERROR_INVALID_CREDENTIAL" || errorCode == "ERROR_INVALID_CUSTOM_TOKEN" -> AuthDiagnosticResult(
                code = errorCode,
                userMessage = "Google Sign-In token rejected. Check Web Client ID (client_type 3) and SHA-1/SHA-256 fingerprints in Firebase Console. [$errorCode]",
                cause = "OAuth client ID or SHA fingerprint mismatch between APK and Firebase project.",
            )
            errorCode == "ERROR_USER_DISABLED" -> AuthDiagnosticResult(
                code = "ERROR_USER_DISABLED",
                userMessage = "This Google account has been disabled in Firebase Authentication. [ERROR_USER_DISABLED]",
                cause = "Firebase user account disabled.",
            )
            errorCode == "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" -> AuthDiagnosticResult(
                code = "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL",
                userMessage = "An account already exists with the same email using a different sign-in method. [ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL]",
                cause = "Account collision across providers.",
            )
            errorCode == "ERROR_NETWORK_REQUEST_FAILED" || exceptionType == "FirebaseNetworkException" -> AuthDiagnosticResult(
                code = "ERROR_NETWORK_REQUEST_FAILED",
                userMessage = "Network error while signing in with Google. Check your internet connection and try again. [ERROR_NETWORK_REQUEST_FAILED]",
                cause = "No internet connectivity or TLS failure reaching Google/Firebase.",
            )
            errorCode == "ERROR_INTERNAL_ERROR" -> AuthDiagnosticResult(
                code = "ERROR_INTERNAL_ERROR",
                userMessage = "Firebase internal authentication error. Verify SHA-1/SHA-256, OAuth Client ID, and Google provider in Firebase Console. [ERROR_INTERNAL_ERROR]",
                cause = "Firebase Auth backend returned internal error.",
            )
            else -> {
                val resolvedCode = errorCode?.takeIf { it.isNotBlank() }
                    ?: exceptionType?.takeIf { it.isNotBlank() }
                    ?: "GOOGLE_SIGN_IN_FAILED"
                val detail = fallbackMessage?.takeIf { it.isNotBlank() } ?: "Google Sign-In failed. Please try again."
                AuthDiagnosticResult(
                    code = resolvedCode,
                    userMessage = "$detail [$resolvedCode]",
                    cause = fallbackMessage ?: "Unhandled Google Sign-In failure.",
                )
            }
        }
    }

    fun diagnoseGoogleException(flow: String, exception: Throwable): AuthDiagnosticResult {
        val code = when (exception) {
            is FirebaseAuthException -> exception.errorCode
            is TimeoutCancellationException -> "TIMEOUT"
            is FirebaseNetworkException -> "ERROR_NETWORK_REQUEST_FAILED"
            else -> null
        }
        val typeName = exception::class.java.simpleName
        val result = diagnoseGoogleErrorCode(code, typeName, exception.localizedMessage)
        Log.e(
            TAG,
            "[AuthErrorDetector] flow=$flow type=$typeName code=${result.code} cause=${result.cause} raw=${exception.message}",
            exception,
        )
        return result
    }

    fun diagnosePhoneErrorCode(errorCode: String?, fallbackMessage: String? = null): AuthDiagnosticResult {
        return when (errorCode) {
            "ERROR_INVALID_VERIFICATION_CODE" -> AuthDiagnosticResult(
                code = "ERROR_INVALID_VERIFICATION_CODE",
                userMessage = "Incorrect OTP code. Please check the 6-digit SMS code and try again. [ERROR_INVALID_VERIFICATION_CODE]",
                cause = "User entered an incorrect SMS verification code.",
            )
            "ERROR_SESSION_EXPIRED" -> AuthDiagnosticResult(
                code = "ERROR_SESSION_EXPIRED",
                userMessage = "This OTP has expired. Tap Resend OTP to receive a new code. [ERROR_SESSION_EXPIRED]",
                cause = "Verification session expired before OTP submission.",
            )
            "ERROR_INVALID_PHONE_NUMBER" -> AuthDiagnosticResult(
                code = "ERROR_INVALID_PHONE_NUMBER",
                userMessage = "Invalid phone number format. Please verify your country code and number. [ERROR_INVALID_PHONE_NUMBER]",
                cause = "Phone number is not valid E.164 format.",
            )
            "ERROR_MISSING_VERIFICATION_CODE" -> AuthDiagnosticResult(
                code = "ERROR_MISSING_VERIFICATION_CODE",
                userMessage = "Please enter the 6-digit OTP code. [ERROR_MISSING_VERIFICATION_CODE]",
                cause = "Blank OTP code submitted.",
            )
            "ERROR_USER_DISABLED" -> AuthDiagnosticResult(
                code = "ERROR_USER_DISABLED",
                userMessage = "This account has been disabled. [ERROR_USER_DISABLED]",
                cause = "User account disabled in Firebase Auth.",
            )
            "ERROR_QUOTA_EXCEEDED" -> AuthDiagnosticResult(
                code = "ERROR_QUOTA_EXCEEDED",
                userMessage = "SMS quota exceeded for this project. Please try again later. [ERROR_QUOTA_EXCEEDED]",
                cause = "Firebase project SMS quota reached.",
            )
            "ERROR_TOO_MANY_REQUESTS" -> AuthDiagnosticResult(
                code = "ERROR_TOO_MANY_REQUESTS",
                userMessage = "Too many SMS verification attempts from this device/number. Please wait before trying again. [ERROR_TOO_MANY_REQUESTS]",
                cause = "Rate limit triggered on Identity Toolkit SMS endpoint.",
            )
            "ERROR_OPERATION_NOT_ALLOWED" -> AuthDiagnosticResult(
                code = "ERROR_OPERATION_NOT_ALLOWED",
                userMessage = "Phone Sign-In is not enabled in Firebase Console yet. Enable Phone under Authentication → Sign-in method. [ERROR_OPERATION_NOT_ALLOWED]",
                cause = "Phone provider disabled in Firebase Console.",
            )
            "ERROR_APP_NOT_AUTHORIZED", "ERROR_INVALID_APP_CREDENTIAL" -> AuthDiagnosticResult(
                code = errorCode,
                userMessage = "App verification failed. Ensure SHA-1/SHA-256 and Play Integrity API are configured in Firebase Console. [$errorCode]",
                cause = "App fingerprint or Play Integrity / SafetyNet token rejected by Firebase.",
            )
            "ERROR_CAPTCHA_CHECK_FAILED", "ERROR_MISSING_CLIENT_IDENTIFIER", "ERROR_WEB_CONTEXT_CANCELED" -> AuthDiagnosticResult(
                code = errorCode,
                userMessage = "reCAPTCHA / Play Integrity verification failed or was cancelled. Check network and SHA-1/SHA-256 in Firebase Console. [$errorCode]",
                cause = "reCAPTCHA or Play Integrity client verification failed.",
            )
            "ERROR_INTERNAL_ERROR", "ERROR_WEB_INTERNAL_ERROR" -> AuthDiagnosticResult(
                code = errorCode,
                userMessage = "Firebase internal error during Phone Auth. Verify Phone provider is enabled, SHA-1/SHA-256 are added, and Play Integrity API is enabled in Firebase Console. [$errorCode]",
                cause = "Firebase Identity Toolkit returned internal error.",
            )
            "ERROR_NETWORK_REQUEST_FAILED" -> AuthDiagnosticResult(
                code = "ERROR_NETWORK_REQUEST_FAILED",
                userMessage = "Network error. Please check your internet connection and try again. [ERROR_NETWORK_REQUEST_FAILED]",
                cause = "Network failure communicating with Firebase Auth.",
            )
            "TIMEOUT" -> AuthDiagnosticResult(
                code = "PHONE_AUTH_TIMEOUT",
                userMessage = "Phone verification timed out. Check your internet connection, SHA-1/SHA-256, and Phone provider settings in Firebase Console. [PHONE_AUTH_TIMEOUT]",
                cause = "PhoneAuthProvider did not invoke callbacks within timeout window.",
            )
            else -> {
                val resolvedCode = errorCode?.takeIf { it.isNotBlank() } ?: "PHONE_AUTH_ERROR"
                val detail = fallbackMessage?.takeIf { it.isNotBlank() } ?: "Phone authentication failed. Please try again."
                AuthDiagnosticResult(
                    code = resolvedCode,
                    userMessage = "$detail [$resolvedCode]",
                    cause = fallbackMessage ?: "Unhandled Phone Auth error.",
                )
            }
        }
    }

    fun diagnosePhoneException(flow: String, exception: Throwable): AuthDiagnosticResult {
        val result = when (exception) {
            is FirebaseAuthInvalidCredentialsException ->
                diagnosePhoneErrorCode(
                    exception.errorCode,
                    "Invalid phone number or OTP code. Please check and try again.",
                )
            is FirebaseTooManyRequestsException ->
                diagnosePhoneErrorCode("ERROR_TOO_MANY_REQUESTS", exception.localizedMessage)
            is FirebaseNetworkException ->
                diagnosePhoneErrorCode("ERROR_NETWORK_REQUEST_FAILED", exception.localizedMessage)
            is FirebaseAuthMissingActivityForRecaptchaException ->
                AuthDiagnosticResult(
                    code = "MISSING_RECAPTCHA_ACTIVITY",
                    userMessage = "reCAPTCHA verification requires an active screen. Please try again. [MISSING_RECAPTCHA_ACTIVITY]",
                    cause = "Activity reference missing for reCAPTCHA fallback.",
                )
            is TimeoutCancellationException ->
                diagnosePhoneErrorCode("TIMEOUT", exception.localizedMessage)
            is FirebaseAuthException ->
                diagnosePhoneErrorCode(exception.errorCode, exception.localizedMessage)
            is FirebaseException -> {
                val msg = exception.message.orEmpty()
                val inferredCode = when {
                    msg.contains("internal", ignoreCase = true) -> "ERROR_INTERNAL_ERROR"
                    msg.contains("app not authorized", ignoreCase = true) -> "ERROR_APP_NOT_AUTHORIZED"
                    msg.contains("captcha", ignoreCase = true) -> "ERROR_CAPTCHA_CHECK_FAILED"
                    else -> "FIREBASE_EXCEPTION"
                }
                diagnosePhoneErrorCode(inferredCode, exception.localizedMessage)
            }
            else -> diagnosePhoneErrorCode(null, exception.localizedMessage)
        }
        Log.e(
            TAG,
            "[AuthErrorDetector] flow=$flow type=${exception::class.java.simpleName} code=${result.code} cause=${result.cause} raw=${exception.message}",
            exception,
        )
        return result
    }

    fun logCancellation(flow: String, exception: GetCredentialCancellationException) {
        Log.w(TAG, "[AuthErrorDetector] flow=$flow status=cancelled msg=${exception.message}", exception)
    }

    fun isUnrecoverableCredentialError(exception: GetCredentialException): Boolean =
        exception is GetCredentialProviderConfigurationException ||
            exception is GetCredentialUnsupportedException ||
            exception is NoCredentialException ||
            exception is GetCredentialInterruptedException ||
            exception is GetCredentialUnknownException
}

fun mapPhoneAuthErrorCode(errorCode: String?, fallbackMessage: String? = null): String =
    AuthErrorDetector.diagnosePhoneErrorCode(errorCode, fallbackMessage).userMessage

fun mapPhoneAuthException(exception: Exception): String =
    AuthErrorDetector.diagnosePhoneException("phone_auth", exception).userMessage

fun mapGoogleSignInException(exception: Exception): String =
    AuthErrorDetector.diagnoseGoogleException("google_signin", exception).userMessage
