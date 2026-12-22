package com.streamcore.app.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamcore.app.R
import com.streamcore.app.ui.viewmodel.MovieViewModel
import kotlinx.coroutines.launch

private val AuthObsidian = Color(0xFF08090C)
private val AuthPanel = Color(0xFF12141A)
private val AuthGold = Color(0xFFE5B94C)
private val AuthTextPrimary = Color(0xFFF5F3EE)
private val AuthTextSecondary = Color(0xFF9C9AA3)
private val AuthCrimson = Color(0xFFE5484D)
private val AuthEmerald = Color(0xFF3DD68C)

private enum class AuthMode { SIGN_IN, SIGN_UP }

@Composable
fun AuthScreen(
    viewModel: MovieViewModel,
    isLaunchGate: Boolean = false,
    onClose: () -> Unit = {}
) {
    var mode by remember { mutableStateOf(AuthMode.SIGN_IN) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AuthObsidian)
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_streamcore_logo),
                contentDescription = "StreamCore",
                modifier = Modifier.size(96.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "StreamCore",
                color = AuthTextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Sign in to your StreamCore account",
                color = AuthTextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AuthPanel, RoundedCornerShape(20.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(20.dp))
                    .padding(18.dp)
            ) {
                // Mode switcher
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                        .padding(4.dp)
                ) {
                    AuthModeTab(
                        label = "Sign In",
                        selected = mode == AuthMode.SIGN_IN,
                        modifier = Modifier.weight(1f)
                    ) {
                        mode = AuthMode.SIGN_IN
                        viewModel.clearAuthMessages()
                    }
                    AuthModeTab(
                        label = "Sign Up",
                        selected = mode == AuthMode.SIGN_UP,
                        modifier = Modifier.weight(1f)
                    ) {
                        mode = AuthMode.SIGN_UP
                        viewModel.clearAuthMessages()
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                if (mode == AuthMode.SIGN_UP) {
                    AuthField(
                        value = name,
                        onValueChange = { name = it },
                        label = "Display name",
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                AuthField(
                    value = email,
                    onValueChange = { email = it },
                    label = "Email",
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password",
                                tint = AuthTextSecondary
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = AuthTextPrimary,
                        unfocusedTextColor = AuthTextPrimary,
                        focusedBorderColor = AuthGold,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.12f),
                        focusedLabelColor = AuthGold,
                        unfocusedLabelColor = AuthTextSecondary,
                        cursorColor = AuthGold
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                val error = viewModel.authError
                val notice = viewModel.authNotice
                if (error != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = error,
                        color = AuthCrimson,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AuthCrimson.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
                if (notice != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = notice,
                        color = AuthEmerald,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AuthEmerald.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Button(
                    onClick = {
                        if (viewModel.authBusy) return@Button
                        scope.launch {
                            val signedInNow = if (mode == AuthMode.SIGN_IN) {
                                viewModel.signIn(email, password)
                            } else {
                                viewModel.signUp(email, password, name)
                            }
                            if (signedInNow) {
                                onClose()
                            }
                        }
                    },
                    enabled = !viewModel.authBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AuthGold,
                        contentColor = AuthObsidian,
                        disabledContainerColor = AuthGold.copy(alpha = 0.4f),
                        disabledContentColor = AuthObsidian
                    )
                ) {
                    if (viewModel.authBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = AuthObsidian,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = if (mode == AuthMode.SIGN_IN) "Sign In" else "Create Account",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (mode == AuthMode.SIGN_IN) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "New to StreamCore? Tap Sign Up above to create an account.",
                        color = AuthTextSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            if (isLaunchGate) {
                TextButton(
                    onClick = onClose,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        text = "Skip / Continue as Guest",
                        color = AuthTextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            } else {
                TextButton(
                    onClick = onClose,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(
                        text = "Back to StreamCore",
                        color = AuthTextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthModeTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .background(if (selected) AuthGold else Color.Transparent, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) AuthObsidian else AuthTextSecondary,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType,
    imeAction: ImeAction
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = AuthTextPrimary,
            unfocusedTextColor = AuthTextPrimary,
            focusedBorderColor = AuthGold,
            unfocusedBorderColor = Color.White.copy(alpha = 0.12f),
            focusedLabelColor = AuthGold,
            unfocusedLabelColor = AuthTextSecondary,
            cursorColor = AuthGold
        ),
        modifier = Modifier.fillMaxWidth()
    )
}
