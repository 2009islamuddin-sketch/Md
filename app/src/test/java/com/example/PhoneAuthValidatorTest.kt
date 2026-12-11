package com.example

import com.example.auth.AuthErrorDetector
import com.example.auth.PhoneAuthCatalog
import com.example.auth.PhoneNumberValidator
import com.example.auth.mapPhoneAuthErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneAuthValidatorTest {

    @Test
    fun bangladeshIsDefaultCountryCode() {
        assertEquals("+880", PhoneAuthCatalog.countries.first().dialCode)
    }

    @Test
    fun bangladeshNumberWithLeadingZero_normalizesToE164() {
        val result = PhoneNumberValidator.normalizeToE164("+880", "01712-345678")
        assertTrue(result.isSuccess)
        assertEquals("+8801712345678", result.getOrNull())
    }

    @Test
    fun bangladeshNumberWithoutLeadingZero_normalizesToE164() {
        val result = PhoneNumberValidator.normalizeToE164("+880", "1819 876543")
        assertTrue(result.isSuccess)
        assertEquals("+8801819876543", result.getOrNull())
    }

    @Test
    fun bangladeshNumberPastedWithCountryCode_normalizesWithoutDuplicatingPrefix() {
        val result = PhoneNumberValidator.normalizeToE164("+880", "+8801911223344")
        assertTrue(result.isSuccess)
        assertEquals("+8801911223344", result.getOrNull())
    }

    @Test
    fun bangladeshInvalidOperatorOrLength_failsValidation() {
        val shortResult = PhoneNumberValidator.normalizeToE164("+880", "0171234")
        assertTrue(shortResult.isFailure)

        val invalidPrefixResult = PhoneNumberValidator.normalizeToE164("+880", "01112345678")
        assertTrue(invalidPrefixResult.isFailure)
    }

    @Test
    fun internationalNumbers_normalizeCorrectly() {
        val usResult = PhoneNumberValidator.normalizeToE164("+1", "(415) 555-2671")
        assertEquals("+14155552671", usResult.getOrNull())

        val inResult = PhoneNumberValidator.normalizeToE164("+91", "9876543210")
        assertEquals("+919876543210", inResult.getOrNull())
    }

    @Test
    fun otpValidation_requiresSixDigits() {
        assertTrue(PhoneNumberValidator.isValidOtp("123456"))
        assertFalse(PhoneNumberValidator.isValidOtp("12345"))
        assertFalse(PhoneNumberValidator.isValidOtp("12ab56"))
        assertFalse(PhoneNumberValidator.isValidOtp(""))
    }

    @Test
    fun errorMapping_handlesAllFirebasePhoneErrorCodes() {
        assertTrue(mapPhoneAuthErrorCode("ERROR_INVALID_VERIFICATION_CODE").contains("Incorrect OTP", ignoreCase = true))
        assertTrue(mapPhoneAuthErrorCode("ERROR_SESSION_EXPIRED").contains("expired", ignoreCase = true))
        assertTrue(mapPhoneAuthErrorCode("ERROR_INVALID_PHONE_NUMBER").contains("Invalid phone", ignoreCase = true))
        assertTrue(mapPhoneAuthErrorCode("ERROR_QUOTA_EXCEEDED").contains("quota", ignoreCase = true))
        assertTrue(mapPhoneAuthErrorCode("ERROR_OPERATION_NOT_ALLOWED").contains("Firebase Console", ignoreCase = true))
        assertTrue(mapPhoneAuthErrorCode("ERROR_APP_NOT_AUTHORIZED").contains("SHA-1", ignoreCase = true))
        assertTrue(mapPhoneAuthErrorCode("ERROR_INTERNAL_ERROR").contains("[ERROR_INTERNAL_ERROR]"))
        assertTrue(mapPhoneAuthErrorCode("ERROR_CAPTCHA_CHECK_FAILED").contains("[ERROR_CAPTCHA_CHECK_FAILED]"))
        assertTrue(mapPhoneAuthErrorCode("TIMEOUT").contains("[PHONE_AUTH_TIMEOUT]"))
    }

    @Test
    fun googleErrorDetector_diagnosesAllFailureModesWithErrorCodes() {
        val timeout = AuthErrorDetector.diagnoseGoogleErrorCode("TIMEOUT", "TimeoutCancellationException")
        assertEquals("AUTH_TIMEOUT", timeout.code)
        assertTrue(timeout.userMessage.contains("[AUTH_TIMEOUT]"))

        val noCred = AuthErrorDetector.diagnoseGoogleErrorCode(null, "NoCredentialException")
        assertEquals("NO_CREDENTIAL", noCred.code)
        assertTrue(noCred.userMessage.contains("[NO_CREDENTIAL]"))

        val providerErr = AuthErrorDetector.diagnoseGoogleErrorCode(null, "GetCredentialProviderConfigurationException")
        assertEquals("PROVIDER_CONFIG_ERROR", providerErr.code)
        assertTrue(providerErr.userMessage.contains("Play Services", ignoreCase = true))

        val disabledProvider = AuthErrorDetector.diagnoseGoogleErrorCode("ERROR_OPERATION_NOT_ALLOWED")
        assertEquals("ERROR_OPERATION_NOT_ALLOWED", disabledProvider.code)
        assertTrue(disabledProvider.userMessage.contains("Firebase Console", ignoreCase = true))

        val badCred = AuthErrorDetector.diagnoseGoogleErrorCode("ERROR_INVALID_CREDENTIAL")
        assertEquals("ERROR_INVALID_CREDENTIAL", badCred.code)
        assertTrue(badCred.userMessage.contains("SHA-1", ignoreCase = true))

        val netErr = AuthErrorDetector.diagnoseGoogleErrorCode("ERROR_NETWORK_REQUEST_FAILED")
        assertEquals("ERROR_NETWORK_REQUEST_FAILED", netErr.code)
        assertTrue(netErr.userMessage.contains("Network", ignoreCase = true))
    }
}
