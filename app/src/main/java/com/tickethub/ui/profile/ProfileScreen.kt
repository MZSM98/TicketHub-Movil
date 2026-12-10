package com.tickethub.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.domain.model.Role
import com.tickethub.domain.model.User
import com.tickethub.domain.model.UserStatus
import com.tickethub.ui.auth.PasswordField
import com.tickethub.ui.auth.asString
import com.tickethub.ui.events.formatEventDate
import com.tickethub.ui.theme.TicketHubTheme

@Composable
fun ProfileTab(
    user: User,
    modifier: Modifier = Modifier,
) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel { ProfileViewModel(app.container.authRepository) }
    ProfileContent(
        user = user,
        state = viewModel.state,
        onTogglePasswordForm = viewModel::onTogglePasswordForm,
        onCurrentPasswordChange = viewModel::onCurrentPasswordChange,
        onNewPasswordChange = viewModel::onNewPasswordChange,
        onConfirmPasswordChange = viewModel::onConfirmPasswordChange,
        onTogglePasswordsVisible = viewModel::onTogglePasswordsVisible,
        onSavePassword = viewModel::onSavePassword,
        onLogout = viewModel::onLogout,
        modifier = modifier,
    )
}

@Composable
private fun ProfileContent(
    user: User,
    state: ProfileUiState,
    onTogglePasswordForm: () -> Unit,
    onCurrentPasswordChange: (String) -> Unit,
    onNewPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onTogglePasswordsVisible: () -> Unit,
    onSavePassword: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.profile_title), style = MaterialTheme.typography.headlineMedium)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(user.name, style = MaterialTheme.typography.titleLarge)
                Text(user.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AssistChip(onClick = {}, label = { Text(roleLabel(user.role)) })
                if (user.role == Role.ORGANIZER && !user.organizationName.isNullOrBlank()) {
                    Text(
                        stringResource(R.string.profile_organization, user.organizationName),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                user.phone?.takeIf { it.isNotBlank() }?.let { phone ->
                    Text(stringResource(R.string.profile_phone, phone), style = MaterialTheme.typography.bodyMedium)
                }
                user.birthDate?.takeIf { it.isNotBlank() }?.let { dob ->
                    Text(stringResource(R.string.profile_birth_date, dob), style = MaterialTheme.typography.bodyMedium)
                }
                user.acceptedTermsAt?.let { acceptedAt ->
                    Text(
                        stringResource(R.string.profile_terms_accepted, formatEventDate(acceptedAt)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (state.passwordUpdated) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(R.string.profile_password_updated),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        OutlinedButton(onClick = onTogglePasswordForm, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.profile_change_password))
        }

        if (state.passwordFormOpen) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PasswordField(
                        value = state.currentPassword,
                        onValueChange = onCurrentPasswordChange,
                        visible = state.passwordsVisible,
                        onToggleVisible = onTogglePasswordsVisible,
                        error = state.currentPasswordError,
                        enabled = !state.savingPassword,
                        label = R.string.profile_current_password,
                    )
                    PasswordField(
                        value = state.newPassword,
                        onValueChange = onNewPasswordChange,
                        visible = state.passwordsVisible,
                        onToggleVisible = onTogglePasswordsVisible,
                        error = state.newPasswordError,
                        enabled = !state.savingPassword,
                        hint = R.string.password_rules,
                        label = R.string.profile_new_password,
                    )
                    PasswordField(
                        value = state.confirmPassword,
                        onValueChange = onConfirmPasswordChange,
                        visible = state.passwordsVisible,
                        onToggleVisible = onTogglePasswordsVisible,
                        error = state.confirmPasswordError,
                        enabled = !state.savingPassword,
                        label = R.string.profile_confirm_password,
                    )
                    state.passwordError?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
                    Button(
                        onClick = onSavePassword,
                        enabled = !state.savingPassword,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(
                                if (state.savingPassword) R.string.profile_saving_password else R.string.profile_save_password,
                            ),
                        )
                    }
                }
            }
        }

        Button(
            onClick = onLogout,
            enabled = !state.loggingOut,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            Text(stringResource(R.string.profile_logout))
        }
    }
}

@Composable
private fun roleLabel(role: Role): String = when (role) {
    Role.BUYER -> stringResource(R.string.profile_role_buyer)
    Role.STAFF -> stringResource(R.string.profile_role_staff)
    Role.ORGANIZER -> stringResource(R.string.profile_role_organizer)
    Role.ADMIN -> stringResource(R.string.profile_role_admin)
}

@Preview(showBackground = true)
@Composable
private fun ProfilePreview() {
    TicketHubTheme {
        ProfileContent(
            user = User(1, "Ana López", "ana@example.com", Role.ORGANIZER, UserStatus.ACTIVE, null, false, "Eventos MX"),
            state = ProfileUiState(passwordFormOpen = true),
            {}, {}, {}, {}, {}, {}, {},
        )
    }
}
