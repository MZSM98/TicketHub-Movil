package com.tickethub.ui.auth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.ui.theme.TicketHubLogo
import com.tickethub.ui.theme.TicketHubTheme
import java.time.Instant
import java.time.ZoneOffset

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
        onPhoneChange = viewModel::onPhoneChange,
        onBirthDateChange = viewModel::onBirthDateChange,
        onPasswordChange = viewModel::onPasswordChange,
        onTogglePasswordVisible = viewModel::onTogglePasswordVisible,
        onAcceptedTermsChange = viewModel::onAcceptedTermsChange,
        onSubmit = viewModel::onSubmit,
        onBackToLogin = onBackToLogin,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegisterContent(
    state: RegisterUiState,
    onNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onBirthDateChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePasswordVisible: () -> Unit,
    onAcceptedTermsChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onBackToLogin: () -> Unit,
) {
    val editable = !state.loading && !state.accountCreated
    var showDatePicker by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }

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
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TicketHubLogo(modifier = Modifier.padding(bottom = 8.dp))
                Text(stringResource(R.string.register_title), style = MaterialTheme.typography.headlineMedium)
                Text(
                    stringResource(R.string.register_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                FormField(state.name, onNameChange, R.string.field_name, state.nameError, editable)
                FormField(state.email, onEmailChange, R.string.field_email, state.emailError, editable, KeyboardType.Email)
                FormField(state.phone, onPhoneChange, R.string.field_phone, state.phoneError, editable, KeyboardType.Phone)
                BirthDateField(
                    value = state.birthDate,
                    onValueChange = onBirthDateChange,
                    error = state.birthDateError,
                    enabled = editable,
                    onPickDate = { showDatePicker = true },
                )
                PasswordField(
                    state.password, onPasswordChange, state.passwordVisible, onTogglePasswordVisible,
                    state.passwordError, editable, hint = R.string.password_rules,
                )

                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = state.acceptedTerms,
                            onCheckedChange = if (editable) onAcceptedTermsChange else null,
                        )
                        Text(
                            text = stringResource(R.string.terms_prefix),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = " ${stringResource(R.string.terms_link)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            textDecoration = TextDecoration.Underline,
                            modifier = Modifier.clickable { showTermsDialog = true },
                        )
                    }
                    state.termsError?.let {
                        Text(
                            stringResource(it),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }

                state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth()) }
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

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val localDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onBirthDateChange(localDate.toString())
                    }
                    showDatePicker = false
                }) {
                    Text(stringResource(R.string.birth_date_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.birth_date_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTermsDialog) {
        AlertDialog(
            onDismissRequest = { showTermsDialog = false },
            title = { Text(stringResource(R.string.terms_dialog_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.terms_dialog_body), style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (editable) onAcceptedTermsChange(true)
                    showTermsDialog = false
                }) {
                    Text(stringResource(R.string.terms_dialog_accept))
                }
            },
            dismissButton = {
                TextButton(onClick = { showTermsDialog = false }) {
                    Text(stringResource(R.string.terms_dialog_close))
                }
            },
        )
    }
}

@Composable
private fun BirthDateField(
    value: String,
    onValueChange: (String) -> Unit,
    error: Int?,
    enabled: Boolean,
    onPickDate: () -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(R.string.field_birth_date)) },
        isError = error != null,
        supportingText = error?.let { { Text(stringResource(it)) } },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
        trailingIcon = {
            IconButton(onClick = onPickDate, enabled = enabled) {
                Icon(Icons.Default.CalendarMonth, contentDescription = stringResource(R.string.birth_date_pick))
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Preview(showBackground = true)
@Composable
private fun RegisterPreview() {
    TicketHubTheme {
        RegisterContent(
            RegisterUiState(name = "Ana López", birthDate = "2000-05-15", acceptedTerms = true),
            {}, {}, {}, {}, {}, {}, {}, {}, {},
        )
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
            {}, {}, {}, {}, {}, {}, {}, {}, {},
        )
    }
}
