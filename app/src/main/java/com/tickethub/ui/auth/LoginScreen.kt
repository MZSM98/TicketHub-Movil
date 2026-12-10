package com.tickethub.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.ui.theme.TicketHubLogo
import com.tickethub.ui.theme.TicketHubTheme

@Composable
fun LoginScreen(
    onLoggedIn: () -> Unit,
    onRegister: () -> Unit,
    onForgotPassword: (String) -> Unit = {},
) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel { LoginViewModel(app.container.authRepository) }
    val state = viewModel.state
    LaunchedEffect(state.loggedIn) { if (state.loggedIn) onLoggedIn() }
    LoginContent(
        state = state,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onTogglePasswordVisible = viewModel::onTogglePasswordVisible,
        onSubmit = viewModel::onSubmit,
        onRegister = onRegister,
        onForgotPassword = { onForgotPassword(state.email.trim()) },
    )
}

@Composable
fun LoginContent(
    state: LoginUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePasswordVisible: () -> Unit,
    onSubmit: () -> Unit,
    onRegister: () -> Unit,
    onForgotPassword: () -> Unit = {},
) {
    Scaffold { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = maxHeight)
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TicketHubLogo(modifier = Modifier.padding(bottom = 12.dp))
                Text(stringResource(R.string.login_title), style = MaterialTheme.typography.headlineMedium)
                FormField(state.email, onEmailChange, R.string.field_email, state.emailError, !state.loading, KeyboardType.Email)
                PasswordField(
                    state.password, onPasswordChange, state.passwordVisible, onTogglePasswordVisible,
                    state.passwordError, !state.loading,
                )
                state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth()) }
                Button(onClick = onSubmit, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
                    if (state.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text(stringResource(R.string.login_submit))
                }
                TextButton(onClick = onForgotPassword, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.login_forgot_password))
                }
                TextButton(onClick = onRegister, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.login_go_register))
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginPreview() {
    TicketHubTheme {
        LoginContent(LoginUiState(email = "ana.lopez@example.com"), {}, {}, {}, {}, {})
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginErrorPreview() {
    TicketHubTheme {
        LoginContent(
            LoginUiState(email = "ana", emailError = R.string.error_email_invalid, error = UiText.Res(R.string.error_invalid_credentials)),
            {}, {}, {}, {}, {},
        )
    }
}
