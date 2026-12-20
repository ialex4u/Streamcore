package com.streamcore.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamcore.app.engine.AuthManager
import com.streamcore.app.engine.AuthType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val OledAuthBg = Color(0xFF0A0A0F)

@Composable
fun AuthScreen(authManager: AuthManager) {
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableStateOf(0) } // 0 email, 1 phone
    var identifier by remember { mutableStateOf("") }
    var otpSent by remember { mutableStateOf(false) }
    val otpDigits = remember { mutableStateListOf("", "", "", "", "", "") }
    var isLoading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var resendSeconds by remember { mutableIntStateOf(0) }
    val focusRequesters = remember { List(6) { FocusRequester() } }

    val isLocal = !authManager.isSupabaseConfigured()

    LaunchedEffect(otpSent, resendSeconds) {
        if (otpSent && resendSeconds > 0) {
            delay(1000L)
            resendSeconds -= 1
        }
    }

    fun normalizedIdentifier(): String {
        val trimmed = identifier.trim()
        return if (selectedTab == 1 && !trimmed.startsWith("+")) {
            "+91$trimmed"
        } else {
            trimmed
        }
    }

    fun sendCode() {
        scope.launch {
            isLoading = true
            error = null
            val type = if (selectedTab == 0) AuthType.EMAIL else AuthType.PHONE
            val result = authManager.sendOtp(normalizedIdentifier(), type)
            isLoading = false
            result.onSuccess {
                otpSent = true
                resendSeconds = 30
                otpDigits.indices.forEach { otpDigits[it] = "" }
            }.onFailure { throwable ->
                error = throwable.message ?: "Could not send code"
            }
        }
    }

    fun verifyCode() {
        val code = otpDigits.joinToString("")
        if (code.length != 6) {
            error = "Enter the 6-digit code"
            return
        }
        scope.launch {
            isLoading = true
            error = null
            val type = if (selectedTab == 0) AuthType.EMAIL else AuthType.PHONE
            val result = authManager.verifyOtp(normalizedIdentifier(), code, type)
            isLoading = false
            result.onFailure { throwable ->
                error = throwable.message ?: "Verification failed"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledAuthBg)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "StreamCore",
            style = MaterialTheme.typography.headlineLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Sign in to continue",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.7f),
        )
        Spacer(modifier = Modifier.height(28.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SegmentedTab(
                label = "Email",
                selected = selectedTab == 0,
                onClick = { selectedTab = 0; otpSent = false; error = null },
            )
            SegmentedTab(
                label = "Mobile",
                selected = selectedTab == 1,
                onClick = { selectedTab = 1; otpSent = false; error = null },
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        OutlinedTextField(
            value = identifier,
            onValueChange = { identifier = it; error = null },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    text = if (selectedTab == 0) "Email address" else "Mobile number",
                    color = Color.White.copy(alpha = 0.5f),
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF7C5CFC),
                unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                focusedContainerColor = Color.White.copy(alpha = 0.06f),
                unfocusedContainerColor = Color.White.copy(alpha = 0.06f),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                cursorColor = Color(0xFF7C5CFC),
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (selectedTab == 0) KeyboardType.Email else KeyboardType.Phone,
            ),
        )

        Spacer(modifier = Modifier.height(14.dp))

        if (!otpSent) {
            Button(
                onClick = { sendCode() },
                enabled = !isLoading && identifier.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(text = "Send OTP", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            if (isLocal) {
                Text(
                    text = "Test OTP: 123456",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.55f),
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                otpDigits.indices.forEach { index ->
                    OtpBox(
                        value = otpDigits[index],
                        onValueChange = { newValue ->
                            val filtered = newValue.filter { it.isDigit() }.take(1)
                            otpDigits[index] = filtered
                            if (filtered.isNotEmpty() && index < 5) {
                                focusRequesters[index + 1].requestFocus()
                            }
                            error = null
                        },
                        focusRequester = focusRequesters[index],
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = { verifyCode() },
                enabled = !isLoading && otpDigits.all { it.length == 1 },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(text = "Verify & Continue", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            TextButton(
                onClick = {
                    if (resendSeconds == 0) sendCode()
                },
                enabled = resendSeconds == 0 && !isLoading,
            ) {
                Text(
                    text = if (resendSeconds > 0) "Resend OTP in ${resendSeconds}s" else "Resend OTP",
                    color = if (resendSeconds > 0) Color.White.copy(alpha = 0.4f) else Color(0xFF7C5CFC),
                )
            }
        }

        error?.let { message ->
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = message,
                color = Color(0xFFFF6B6B),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.15f)),
            )
            Text(
                text = "  — OR —  ",
                color = Color.White.copy(alpha = 0.4f),
                style = MaterialTheme.typography.labelSmall,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.15f)),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedButton(
            onClick = { authManager.continueAsGuest() },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(50),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
        ) {
            Text(text = "Continue as Guest", fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun SegmentedTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clickable(onClick = onClick)
            .background(
                color = if (selected) Color(0xFF7C5CFC) else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(50),
            )
            .padding(horizontal = 22.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.7f),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun OtpBox(
    value: String,
    onValueChange: (String) -> Unit,
    focusRequester: FocusRequester,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .size(46.dp)
            .focusRequester(focusRequester)
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(10.dp)),
        textStyle = TextStyle(
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        ),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                inner()
            }
        },
    )
}
