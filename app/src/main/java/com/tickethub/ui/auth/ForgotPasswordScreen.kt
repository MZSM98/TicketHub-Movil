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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.ui.theme.TicketHubLogo
import com.tickethub.ui.theme.TicketHubTheme

@Composable
fun ForgotPasswordScreen(
    initialEmail: String,
    onBackToLogin: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel { ForgotPasswordViewModel(initialEmail, app.container.authRepository) }
    ForgotPasswordContent(
        state = viewModel.state,
        onEmailChange = viewModel::onEmailChange,
        onCodeChange = viewModel::onCodeChange,
        onNewPasswordChange = viewModel::onNewPasswordChange,
        onConfirmPasswordChange = viewModel::onConfirmPasswordChange,
        onTogglePasswordsVisible = viewModel::onTogglePasswordsVisible,
        onRequestReset = viewModel::onRequestReset,
        onResetPassword = viewModel::onResetPassword,
        onGoToCodeStep = viewModel::onGoToCodeStep,
        onBackToEmailStep = viewModel::onBackToEmailStep,
        onBackToLogin = onBackToLogin,
    )
}

@Composable
private fun ForgotPasswordContent(
    state: ForgotPasswordUiState,
    onEmailChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onNewPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onTogglePasswordsVisible: () -> Unit,
    onRequestReset: () -> Unit,
    onResetPassword: () -> Unit,
    onGoToCodeStep: () -> Unit,
    onBackToEmailStep: () -> Unit,
    onBackToLogin: () -> Unit,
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
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TicketHubLogo(modifier = Modifier.padding(bottom = 8.dp))
                when (state.step) {
                    ForgotStep.REQUEST_EMAIL -> RequestEmailStep(
                        state = state,
                        onEmailChange = onEmailChange,
                        onRequestReset = onRequestReset,
                        onGoToCodeStep = onGoToCodeStep,
                        onBackToLogin = onBackToLogin,
                    )
                    ForgotStep.RESET_WITH_CODE -> ResetWithCodeStep(
                        state = state,
                        onEmailChange = onEmailChange,
                        onCodeChange = onCodeChange,
                        onNewPasswordChange = onNewPasswordChange,
                        onConfirmPasswordChange = onConfirmPasswordChange,
                        onTogglePasswordsVisible = onTogglePasswordsVisible,
                        onResetPassword = onResetPassword,
                        onBackToEmailStep = onBackToEmailStep,
                        onBackToLogin = onBackToLogin,
                    )
                    ForgotStep.COMPLETED -> CompletedStep(onBackToLogin = onBackToLogin)
                }
            }
        }
    }
}

@Composable
private fun RequestEmailStep(
    state: ForgotPasswordUiState,
    onEmailChange: (String) -> Unit,
    onRequestReset: () -> Unit,
    onGoToCodeStep: () -> Unit,
    onBackToLogin: () -> Unit,
) {
    Text(stringResource(R.string.forgot_title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
    Text(
        stringResource(R.string.forgot_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    FormField(state.email, onEmailChange, R.string.field_email, state.emailError, !state.loading, KeyboardType.Email)
    state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth()) }
    Button(onClick = onRequestReset, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
        if (state.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Text(stringResource(R.string.forgot_send))
    }
    OutlinedButton(onClick = onGoToCodeStep, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.forgot_already_have_code))
    }
    TextButton(onClick = onBackToLogin, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.register_go_login))
    }
}

@Composable
private fun ResetWithCodeStep(
    state: ForgotPasswordUiState,
    onEmailChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onNewPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onTogglePasswordsVisible: () -> Unit,
    onResetPassword: () -> Unit,
    onBackToEmailStep: () -> Unit,
    onBackToLogin: () -> Unit,
) {
    Text(stringResource(R.string.reset_title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            state.infoMessage ?: stringResource(R.string.reset_code_hint),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(12.dp),
        )
    }
    FormField(state.email, onEmailChange, R.string.field_email, state.emailError, !state.loading, KeyboardType.Email)
    FormField(
        value = state.code,
        onValueChange = onCodeChange,
        label = R.string.field_reset_code,
        error = state.codeError,
        enabled = !state.loading,
        keyboardType = KeyboardType.Number,
        hint = R.string.reset_code_input_hint,
    )
    PasswordField(
        value = state.newPassword,
        onValueChange = onNewPasswordChange,
        visible = state.passwordsVisible,
        onToggleVisible = onTogglePasswordsVisible,
        error = state.newPasswordError,
        enabled = !state.loading,
        hint = R.string.password_rules,
        label = R.string.profile_new_password,
    )
    PasswordField(
        value = state.confirmPassword,
        onValueChange = onConfirmPasswordChange,
        visible = state.passwordsVisible,
        onToggleVisible = onTogglePasswordsVisible,
        error = state.confirmPasswordError,
        enabled = !state.loading,
        label = R.string.profile_confirm_password,
    )
    state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth()) }
    Button(onClick = onResetPassword, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
        if (state.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Text(stringResource(R.string.reset_submit))
    }
    OutlinedButton(onClick = onBackToEmailStep, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.reset_resend))
    }
    TextButton(onClick = onBackToLogin, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.register_go_login))
    }
}

@Composable
private fun CompletedStep(onBackToLogin: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.reset_success_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                stringResource(R.string.reset_success_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
    Button(onClick = onBackToLogin, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(stringResource(R.string.reset_go_login))
    }
}

@Preview(showBackground = true)
@Composable
private fun ForgotPasswordRequestPreview() {
    TicketHubTheme {
        ForgotPasswordContent(
            ForgotPasswordUiState(email = "ana.lopez@example.com"),
            {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ForgotPasswordCodePreview() {
    TicketHubTheme {
        ForgotPasswordContent(
            ForgotPasswordUiState(
                step = ForgotStep.RESET_WITH_CODE,
                email = "ana.lopez@example.com",
                infoMessage = "Si el correo está registrado, recibirás instrucciones para restablecer tu contraseña",
            ),
            {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
        )
    }
}
