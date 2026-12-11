package com.example.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.CountryCodeOption
import com.example.auth.PhoneAuthCatalog
import com.example.auth.PhoneNumberValidator
import com.example.auth.attemptAutoSignIn
import com.example.auth.onGoogleSignInClicked
import com.example.auth.sendPhoneVerificationCode
import com.example.auth.verifyPhoneOtpCode
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.NeonCrimson
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.delay

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isGoogleLoading by remember { mutableStateOf(false) }
    var isCheckingAutoSignIn by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Phone OTP state
    var selectedCountry by remember { mutableStateOf(PhoneAuthCatalog.countries.first()) }
    var isCustomDialCode by remember { mutableStateOf(false) }
    var customDialCode by remember { mutableStateOf("+880") }
    var showCountryMenu by remember { mutableStateOf(false) }

    var phoneInput by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var verificationId by remember { mutableStateOf<String?>(null) }
    var resendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var activePhoneE164 by remember { mutableStateOf("") }

    var isSendingOtp by remember { mutableStateOf(false) }
    var isVerifyingOtp by remember { mutableStateOf(false) }
    var resendCountdown by remember { mutableIntStateOf(0) }
    var otpSentMessage by remember { mutableStateOf<String?>(null) }

    val activeDialCode = if (isCustomDialCode) customDialCode else selectedCountry.dialCode
    val normalizedPreview = remember(activeDialCode, phoneInput) {
        if (phoneInput.isBlank()) null
        else PhoneNumberValidator.normalizeToE164(activeDialCode, phoneInput).getOrNull()
    }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isCheckingAutoSignIn = false
                onAuthSuccess()
            },
            onUnauthenticated = {
                isCheckingAutoSignIn = false
            },
            scope = scope,
        )
    }

    LaunchedEffect(resendCountdown) {
        if (resendCountdown > 0) {
            delay(1000L)
            resendCountdown -= 1
        }
    }

    if (verificationId != null) {
        BackHandler(enabled = !isVerifyingOtp) {
            verificationId = null
            otpCode = ""
            otpSentMessage = null
            errorMessage = null
        }
    }

    val isAnyBusy = isGoogleLoading || isCheckingAutoSignIn || isSendingOtp || isVerifyingOtp

    fun triggerSendOtp(e164Phone: String, token: PhoneAuthProvider.ForceResendingToken?) {
        errorMessage = null
        otpSentMessage = null
        isSendingOtp = true
        sendPhoneVerificationCode(
            context = context,
            phoneNumberE164 = e164Phone,
            resendToken = token,
            scope = scope,
            onCodeSent = { verId, newToken ->
                isSendingOtp = false
                verificationId = verId
                resendToken = newToken
                activePhoneE164 = e164Phone
                resendCountdown = 60
                otpSentMessage = "SMS OTP sent to $e164Phone"
            },
            onAutoVerified = {
                isSendingOtp = false
                onAuthSuccess()
            },
            onVerificationFailed = { msg ->
                isSendingOtp = false
                errorMessage = msg
            },
            onCodeTimeout = { timedOutId ->
                isSendingOtp = false
                if (verificationId == null) {
                    verificationId = timedOutId
                }
            },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        // Hero background image with vertical dark gradient scrim
        Image(
            painter = painterResource(id = R.drawable.img_auth_hero_1796811638769),
            contentDescription = stringResource(R.string.cd_auth_hero),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .align(Alignment.TopCenter),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x330A0A0F),
                            Color(0xBB0A0A0F),
                            ObsidianBlack,
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .widthIn(max = 520.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Brand header
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(NeonCrimson, NeonCyan)
                            )
                        )
                        .padding(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(18.dp))
                            .background(SurfaceDark),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = NeonCrimson,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.displaySmall,
                    color = TextPrimary,
                )

                Text(
                    text = stringResource(R.string.auth_tagline),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )
            }

            // Existing feature highlights card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceDark.copy(alpha = 0.88f))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FeatureHighlightRow(
                    icon = Icons.Rounded.AutoAwesome,
                    tint = NeonCyan,
                    title = stringResource(R.string.auth_feature_swipe_title),
                    subtitle = stringResource(R.string.auth_feature_swipe_desc),
                )
                FeatureHighlightRow(
                    icon = Icons.Rounded.Favorite,
                    tint = NeonCrimson,
                    title = stringResource(R.string.auth_feature_react_title),
                    subtitle = stringResource(R.string.auth_feature_react_desc),
                )
                FeatureHighlightRow(
                    icon = Icons.Rounded.Videocam,
                    tint = NeonCyan,
                    title = stringResource(R.string.auth_feature_create_title),
                    subtitle = stringResource(R.string.auth_feature_create_desc),
                )
            }

            // Error / Info banner
            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    color = NeonCrimson.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_error_banner"),
                ) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFF8FA3),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            } else if (!otpSentMessage.isNullOrBlank()) {
                Surface(
                    color = NeonCyan.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = otpSentMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = NeonCyan,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // Phone Number + SMS OTP Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceDark.copy(alpha = 0.94f))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(NeonCyan.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (verificationId == null) Icons.Rounded.PhoneAndroid else Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = NeonCyan,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.auth_phone_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                        )
                        Text(
                            text = stringResource(R.string.auth_phone_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }

                if (verificationId == null) {
                    // Step 1: Country Code + Phone Number Input
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box {
                            if (isCustomDialCode) {
                                OutlinedTextField(
                                    value = customDialCode,
                                    onValueChange = { input ->
                                        val cleaned = input.filter { it.isDigit() || it == '+' }.take(5)
                                        customDialCode = if (cleaned.startsWith("+")) cleaned else "+$cleaned"
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Phone,
                                        imeAction = ImeAction.Next,
                                    ),
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowDropDown,
                                            contentDescription = "Select country code",
                                            tint = TextSecondary,
                                            modifier = Modifier.clickable { showCountryMenu = true },
                                        )
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = authInputColors(),
                                    modifier = Modifier
                                        .width(116.dp)
                                        .testTag("country_code_input"),
                                )
                            } else {
                                OutlinedButton(
                                    onClick = { showCountryMenu = true },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .height(56.dp)
                                        .testTag("country_code_button"),
                                ) {
                                    Text(
                                        text = "${selectedCountry.flagEmoji} ${selectedCountry.dialCode}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDropDown,
                                        contentDescription = "Select country code",
                                        tint = TextSecondary,
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showCountryMenu,
                                onDismissRequest = { showCountryMenu = false },
                                modifier = Modifier.background(SurfaceElevated),
                            ) {
                                PhoneAuthCatalog.countries.forEach { option: CountryCodeOption ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${option.flagEmoji} ${option.countryName} (${option.dialCode})",
                                                color = TextPrimary,
                                            )
                                        },
                                        onClick = {
                                            selectedCountry = option
                                            isCustomDialCode = false
                                            showCountryMenu = false
                                            errorMessage = null
                                        },
                                    )
                                }
                                HorizontalDivider(color = BorderSubtle)
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Other country code (+...)",
                                            color = NeonCyan,
                                        )
                                    },
                                    onClick = {
                                        isCustomDialCode = true
                                        customDialCode = selectedCountry.dialCode
                                        showCountryMenu = false
                                    },
                                )
                            }
                        }

                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = { input ->
                                if (input.length <= 18) {
                                    phoneInput = input
                                    errorMessage = null
                                }
                            },
                            placeholder = {
                                Text(
                                    text = if (isCustomDialCode) "Phone number" else selectedCountry.placeholder,
                                    color = TextMuted,
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Phone,
                                imeAction = ImeAction.Done,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            colors = authInputColors(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("phone_number_input"),
                        )
                    }

                    if (normalizedPreview != null) {
                        Text(
                            text = "SMS OTP will be sent to $normalizedPreview",
                            style = MaterialTheme.typography.labelSmall,
                            color = NeonCyan,
                        )
                    }

                    Button(
                        onClick = {
                            val validation = PhoneNumberValidator.normalizeToE164(activeDialCode, phoneInput)
                            validation.onSuccess { e164 ->
                                triggerSendOtp(e164, null)
                            }.onFailure { err ->
                                errorMessage = err.message
                            }
                        },
                        enabled = !isAnyBusy && phoneInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonCyan,
                            contentColor = ObsidianBlack,
                            disabledContainerColor = SurfaceElevated,
                            disabledContentColor = TextMuted,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("send_otp_button"),
                    ) {
                        if (isSendingOtp) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = ObsidianBlack,
                                strokeWidth = 2.5.dp,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.auth_sending_otp),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.auth_send_otp),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                } else {
                    // Step 2: 6-Digit SMS OTP Verification + Countdown Resend
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Code sent to $activePhoneE164",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        TextButton(
                            onClick = {
                                verificationId = null
                                otpCode = ""
                                otpSentMessage = null
                                errorMessage = null
                            },
                            enabled = !isVerifyingOtp && !isSendingOtp,
                        ) {
                            Text(
                                text = stringResource(R.string.auth_change_number),
                                style = MaterialTheme.typography.labelMedium,
                                color = NeonCyan,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = otpCode,
                        onValueChange = { input ->
                            val digits = input.filter { it.isDigit() }.take(6)
                            otpCode = digits
                            errorMessage = null
                        },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.auth_otp_hint),
                                color = TextMuted,
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        colors = authInputColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("otp_code_input"),
                    )

                    Button(
                        onClick = {
                            val currentVerId = verificationId ?: return@Button
                            errorMessage = null
                            isVerifyingOtp = true
                            verifyPhoneOtpCode(
                                verificationId = currentVerId,
                                otpCode = otpCode,
                                scope = scope,
                                onAuthSuccess = {
                                    isVerifyingOtp = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isVerifyingOtp = false
                                    errorMessage = msg
                                },
                            )
                        },
                        enabled = !isAnyBusy && PhoneNumberValidator.isValidOtp(otpCode),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonCrimson,
                            contentColor = TextPrimary,
                            disabledContainerColor = SurfaceElevated,
                            disabledContentColor = TextMuted,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("verify_otp_button"),
                    ) {
                        if (isVerifyingOtp) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = TextPrimary,
                                strokeWidth = 2.5.dp,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.auth_verifying_otp),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.auth_verify_otp),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (resendCountdown > 0) {
                                "Resend OTP in 00:${resendCountdown.toString().padStart(2, '0')}"
                            } else {
                                "Didn't receive the SMS?"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        TextButton(
                            onClick = {
                                if (activePhoneE164.isNotBlank()) {
                                    triggerSendOtp(activePhoneE164, resendToken)
                                }
                            },
                            enabled = resendCountdown == 0 && !isAnyBusy,
                            modifier = Modifier.testTag("resend_otp_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.auth_resend_otp),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (resendCountdown == 0 && !isAnyBusy) NeonCyan else TextMuted,
                            )
                        }
                    }
                }
            }

            // OR divider preserving Google Sign-In option
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = BorderSubtle)
                Text(
                    text = stringResource(R.string.auth_or_divider),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                HorizontalDivider(modifier = Modifier.weight(1f), color = BorderSubtle)
            }

            // Existing Google Sign-In Button preserved intact
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        errorMessage = null
                        isGoogleLoading = true
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                isGoogleLoading = false
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                isGoogleLoading = false
                                errorMessage = msg
                            },
                            scope = scope,
                            onAuthCancelled = {
                                isGoogleLoading = false
                            },
                        )
                    },
                    enabled = !isAnyBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonCrimson,
                        contentColor = TextPrimary,
                        disabledContainerColor = SurfaceElevated,
                        disabledContentColor = TextSecondary,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("google_sign_in_button"),
                ) {
                    if (isGoogleLoading || isCheckingAutoSignIn) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = TextPrimary,
                            strokeWidth = 2.5.dp,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (isCheckingAutoSignIn) {
                                stringResource(R.string.auth_checking_session)
                            } else {
                                stringResource(R.string.auth_signing_in)
                            },
                            style = MaterialTheme.typography.labelLarge,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.sign_in_with_google),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.auth_cloud_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun authInputColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = NeonCyan,
    unfocusedBorderColor = BorderSubtle,
    focusedContainerColor = SurfaceElevated,
    unfocusedContainerColor = SurfaceElevated,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
)

@Composable
private fun FeatureHighlightRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
    }
}
