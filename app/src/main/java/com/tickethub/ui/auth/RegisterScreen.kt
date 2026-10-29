package com.tickethub.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.ui.theme.TicketHubTheme

@Composable
fun RegisterScreen(onLoggedIn: () -> Unit, onBackToLogin: () -> Unit) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel { RegisterViewModel(app.container.authRepository) }
    val state = viewModel.state
    LaunchedEffect(state.loggedIn) { if (state.loggedIn) onLoggedIn() }
    RegisterContent(
        state = state,
        onNameChange = viewModel::onNameChange,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onTogglePasswordVisible = viewModel::onTogglePasswordVisible,
        onSubmit = viewModel::onSubmit,
        onBackToLogin = onBackToLogin,
    )
}

@Composable
fun RegisterContent(
    state: RegisterUiState,
    onNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePasswordVisible: () -> Unit,
    onSubmit: () -> Unit,
    onBackToLogin: () -> Unit,
) {
    val editable = !state.loading && !state.accountCreated
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.register_title), style = MaterialTheme.typography.headlineMedium)
            FormField(state.name, onNameChange, R.string.field_name, state.nameError, editable)
            FormField(state.email, onEmailChange, R.string.field_email, state.emailError, editable, KeyboardType.Email)
            PasswordField(
                state.password, onPasswordChange, state.passwordVisible, onTogglePasswordVisible,
                state.passwordError, editable, hint = R.string.password_rules,
            )
            state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
            Button(onClick = onSubmit, enabled = editable, modifier = Modifier.fillMaxWidth()) {
                if (state.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.register_submit))
            }
            TextButton(onClick = onBackToLogin, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.register_go_login))
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun RegisterPreview() {
    TicketHubTheme {
        RegisterContent(RegisterUiState(name = "Ana López"), {}, {}, {}, {}, {}, {})
    }
}

@Preview(showBackground = true)
@Composable
private fun RegisterErrorPreview() {
    TicketHubTheme {
        RegisterContent(
            RegisterUiState(
                name = "Ana López", email = "ana.lopez@example.com", password = "ñ".repeat(37),
                passwordError = R.string.error_password_too_long, error = UiText.Res(R.string.error_email_taken),
            ),
            {}, {}, {}, {}, {}, {},
        )
    }
}
