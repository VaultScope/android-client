package com.vaultscope.client.features.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vaultscope.client.app.LocalAppState
import com.vaultscope.client.app.VaultMark
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.LoginOutcome
import com.vaultscope.client.core.forgotPassword
import com.vaultscope.client.core.login
import com.vaultscope.client.core.rethrowIfCancelled
import com.vaultscope.client.core.userMessage
import com.vaultscope.client.ui.PasswordField
import kotlinx.coroutines.launch

@Composable
fun LoginScreen() {
    val app = LocalAppState.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    var identifier by rememberSaveable { mutableStateOf("") }
    val passwordState = rememberTextFieldState()
    val password = passwordState.text.toString()
    var code by rememberSaveable { mutableStateOf("") }
    var needsCode by rememberSaveable { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showForgot by remember { mutableStateOf(false) }
    val codeFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }

    val canSubmit = identifier.isNotBlank() && password.isNotEmpty() && (!needsCode || code.isNotBlank()) && !working

    fun submit() {
        if (!canSubmit) return
        scope.launch {
            working = true
            error = null
            try {
                when (val outcome = Api.login(identifier.trim(), password, if (needsCode) code.trim() else null)) {
                    LoginOutcome.NeedsCode -> needsCode = true
                    is LoginOutcome.SignedIn -> app.signedIn(outcome.token)
                }
            } catch (e: Exception) {
                e.rethrowIfCancelled()
                error = e.userMessage
            } finally {
                working = false
            }
        }
    }

    LaunchedEffect(needsCode) { if (needsCode) codeFocus.requestFocus() }

    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            VaultMark(Modifier.height(56.dp))
            Text("VaultScope", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Sign in to manage your services.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            OutlinedTextField(
                value = identifier,
                onValueChange = { identifier = it },
                label = { Text("Email or username") },
                singleLine = true,
                enabled = !needsCode,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username + ContentType.EmailAddress },
            )
            PasswordField(
                state = passwordState,
                label = "Password",
                enabled = !needsCode,
                imeAction = ImeAction.Go,
                onSubmit = ::submit,
                modifier = Modifier.focusRequester(passwordFocus).semantics { contentType = ContentType.Password },
            )

            if (needsCode) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Authentication code") },
                    supportingText = { Text("The 6-digit code from your authenticator app, or a recovery code.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(codeFocus).semantics { contentType = ContentType.SmsOtpCode },
                )
            }

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }

            Button(onClick = ::submit, enabled = canSubmit, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                if (working) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text(if (needsCode) "Verify" else "Sign in")
                }
            }

            if (needsCode) {
                TextButton(onClick = {
                    needsCode = false
                    code = ""
                    passwordState.clearText()
                }) { Text("Use a different account") }
            } else {
                TextButton(onClick = { showForgot = true }) { Text("Forgot password?") }
            }
            TextButton(onClick = { uri.openUri("https://vaultscope.de/register") }) { Text("Create an account") }
        }
    }

    if (showForgot) {
        ForgotPasswordDialog(prefilled = identifier.takeIf { "@" in it } ?: "", onDismiss = { showForgot = false })
    }
}

@Composable
private fun ForgotPasswordDialog(prefilled: String, onDismiss: () -> Unit) {
    var email by remember { mutableStateOf(prefilled) }
    var working by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (sent) "Check your email" else "Reset password") },
        text = {
            if (sent) {
                Text("If an account exists for $email, we've sent a link to reset your password.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Enter your account email and we'll send you a reset link.")
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            if (sent) {
                TextButton(onClick = onDismiss) { Text("Done") }
            } else {
                TextButton(
                    enabled = "@" in email && !working,
                    onClick = {
                        scope.launch {
                            working = true
                            try {
                                Api.forgotPassword(email.trim())
                                sent = true
                            } catch (e: Exception) {
                                e.rethrowIfCancelled()
                                error = e.userMessage
                            } finally {
                                working = false
                            }
                        }
                    },
                ) { Text("Send link") }
            }
        },
        dismissButton = if (sent) null else ({ TextButton(onClick = onDismiss) { Text("Cancel") } }),
    )
}
