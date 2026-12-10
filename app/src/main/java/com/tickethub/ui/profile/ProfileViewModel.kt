package com.tickethub.ui.profile

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.PasswordIssue
import com.tickethub.domain.model.validatePassword
import com.tickethub.domain.repository.AuthRepository
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.auth.toUiText
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class ProfileUiState(
    val passwordFormOpen: Boolean = false,
    val currentPassword: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val passwordsVisible: Boolean = false,
    @param:StringRes val currentPasswordError: Int? = null,
    @param:StringRes val newPasswordError: Int? = null,
    @param:StringRes val confirmPasswordError: Int? = null,
    val savingPassword: Boolean = false,
    val passwordError: UiText? = null,
    val passwordUpdated: Boolean = false,
    val loggingOut: Boolean = false,
)

class ProfileViewModel(
    private val auth: AuthRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf(ProfileUiState())
        private set

    fun onTogglePasswordForm() {
        val open = !state.passwordFormOpen
        state = ProfileUiState(passwordFormOpen = open)
    }

    fun onCurrentPasswordChange(value: String) {
        state = state.copy(currentPassword = value, currentPasswordError = null, passwordError = null, passwordUpdated = false)
    }

    fun onNewPasswordChange(value: String) {
        state = state.copy(newPassword = value, newPasswordError = null, passwordError = null, passwordUpdated = false)
    }

    fun onConfirmPasswordChange(value: String) {
        state = state.copy(confirmPassword = value, confirmPasswordError = null, passwordError = null, passwordUpdated = false)
    }

    fun onTogglePasswordsVisible() {
        state = state.copy(passwordsVisible = !state.passwordsVisible)
    }

    fun onSavePassword() {
        if (state.savingPassword) return
        val currentError = if (state.currentPassword.isEmpty()) R.string.error_required else null
        val newError = when {
            state.newPassword.isEmpty() -> R.string.error_required
            else -> when (validatePassword(state.newPassword)) {
                PasswordIssue.TOO_SHORT -> R.string.error_password_too_short
                PasswordIssue.TOO_LONG -> R.string.error_password_too_long
                null -> null
            }
        }
        val confirmError = when {
            state.confirmPassword.isEmpty() -> R.string.error_required
            state.confirmPassword != state.newPassword -> R.string.profile_password_mismatch
            else -> null
        }
        if (currentError != null || newError != null || confirmError != null) {
            state = state.copy(
                currentPasswordError = currentError,
                newPasswordError = newError,
                confirmPasswordError = confirmError,
            )
            return
        }

        state = state.copy(savingPassword = true, passwordError = null, passwordUpdated = false)
        viewModelScope.launch(context) {
            state = try {
                auth.changePassword(state.currentPassword, state.newPassword)
                ProfileUiState(passwordFormOpen = false, passwordUpdated = true)
            } catch (e: ApiException) {
                state.copy(savingPassword = false, passwordError = e.toUiText())
            } catch (e: IOException) {
                state.copy(savingPassword = false, passwordError = e.toUiText())
            }
        }
    }

    fun onLogout() {
        if (state.loggingOut) return
        state = state.copy(loggingOut = true)
        viewModelScope.launch(context) {
            auth.logout()
        }
    }
}
