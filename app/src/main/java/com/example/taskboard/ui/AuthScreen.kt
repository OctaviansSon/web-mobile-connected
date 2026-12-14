package com.example.taskboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.taskboard.vm.AuthUiState

/**
 * Sign in / sign up, plus the guest entry point. Guests get the offline study tools;
 * teams and account need an account.
 */
@Composable
fun AuthScreen(
    state: AuthUiState,
    onBaseUrlChange: (String) -> Unit,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit,
    onGuest: () -> Unit
) {
    var registering by rememberSaveable { mutableStateOf(false) }
    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf(state.email) }
    var password by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    fun submit() {
        val mail = email.trim()
        localError = when {
            !mail.contains("@") -> "Enter a valid email address"
            password.length < MIN_PASSWORD -> "Password must be at least $MIN_PASSWORD characters"
            registering && username.trim().length < 3 -> "Username must be at least 3 characters"
            else -> null
        }
        if (localError != null) return
        if (registering) onRegister(username.trim(), mail, password) else onLogin(mail, password)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("TaskBoard", style = MaterialTheme.typography.headlineMedium)
            Text(
                if (registering) "Create your account" else "Sign in to your account",
                style = MaterialTheme.typography.titleMedium
            )

            OutlinedTextField(
                value = state.baseUrl,
                onValueChange = onBaseUrlChange,
                label = { Text("Server address") },
                singleLine = true,
                enabled = !state.loading,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
            )
            if (registering) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    enabled = !state.loading,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email") },
                singleLine = true,
                enabled = !state.loading,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                singleLine = true,
                enabled = !state.loading,
                modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
            )

            val error = localError ?: state.error
            if (error != null) {
                Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            Button(
                onClick = { submit() },
                enabled = !state.loading,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                if (state.loading) {
                    CircularProgressIndicator(Modifier.height(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(if (registering) "Create account" else "Sign in")
                }
            }

            TextButton(
                onClick = {
                    registering = !registering
                    localError = null
                },
                enabled = !state.loading,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text(if (registering) "Already have an account? Sign in" else "No account yet? Create one")
            }

            Text(
                "Guests can use the study plan, focus timer and cheat sheet without an account. " +
                    "Teams and your profile need an account.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButtonGuest(enabled = !state.loading, onClick = onGuest)
        }
    }
}

private const val MIN_PASSWORD = 6

@Composable
private fun OutlinedButtonGuest(enabled: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(48.dp)
    ) {
        Text("Continue as guest")
    }
}
