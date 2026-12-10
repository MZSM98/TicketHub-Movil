package com.tickethub.ui.auth

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.PasswordIssue
import com.tickethub.domain.model.isValidEmail
import com.tickethub.domain.model.validatePassword
import com.tickethub.domain.repository.AuthRepository
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val RESET_TOKEN_MIN_LENGTH = 10
private const val RESET_TOKEN_MAX_LENGTH = 1024

enum class ForgotStep { REQUEST_EMAIL, RESET_WITH_TOKEN, COMPLETED }

data class ForgotPasswordUiState(
    val step: ForgotStep = ForgotStep.REQUEST_EMAIL,
    val email: String = "",
    val token: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val passwordsVisible: Boolean = false,
    @param:StringRes val emailError: Int? = null,
    @param:StringRes val tokenError: Int? = null,
    @param:StringRes val newPasswordError: Int? = null,
    @param:StringRes val confirmPasswordError: Int? = null,
    val infoMessage: String? = null,
    val loading: Boolean = false,
    val error: UiText? = null,
)

class ForgotPasswordViewModel(
    initialEmail: String = "",
    private val auth: AuthRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf(ForgotPasswordUiState(email = initialEmail.trim()))
        private set

    fun onEmailChange(value: String) {
        state = state.copy(email = value, emailError = null, error = null)
    }

    fun onTokenChange(value: String) {
        state = state.copy(token = value, tokenError = null, error = null)
    }

    fun onNewPasswordChange(value: String) {
        state = state.copy(newPassword = value, newPasswordError = null, error = null)
    }

    fun onConfirmPasswordChange(value: String) {
        state = state.copy(confirmPassword = value, confirmPasswordError = null, error = null)
    }

    fun onTogglePasswordsVisible() {
        state = state.copy(passwordsVisible = !state.passwordsVisible)
    }

    fun onGoToTokenStep() {
        state = state.copy(step = ForgotStep.RESET_WITH_TOKEN, error = null)
    }

    fun onBackToEmailStep() {
        state = state.copy(step = ForgotStep.REQUEST_EMAIL, error = null)
    }

    fun onRequestReset() {
        if (state.loading) return
        val email = state.email.trim()
        val emailError = when {
            email.isEmpty() -> R.string.error_required
            !isValidEmail(email) -> R.string.error_email_invalid
            else -> null
        }
        if (emailError != null) {
            state = state.copy(emailError = emailError)
            return
        }
        state = state.copy(loading = true, error = null)
        viewModelScope.launch(context) {
            state = try {
                val message = auth.forgotPassword(email)
                state.copy(
                    loading = false,
                    email = email,
                    step = ForgotStep.RESET_WITH_TOKEN,
                    infoMessage = message,
                )
            } catch (e: ApiException) {
                state.copy(loading = false, error = e.toUiText())
            } catch (e: IOException) {
                state.copy(loading = false, error = e.toUiText())
            }
        }
    }

    fun onResetPassword() {
        if (state.loading) return
        val email = state.email.trim()
        val token = state.token.trim()
        val emailError = when {
            email.isEmpty() -> R.string.error_required
            !isValidEmail(email) -> R.string.error_email_invalid
            else -> null
        }
        val tokenError = when {
            token.isEmpty() -> R.string.error_required
            token.length < RESET_TOKEN_MIN_LENGTH || token.length > RESET_TOKEN_MAX_LENGTH -> R.string.error_token_invalid
            else -> null
        }
        val newPasswordError = when {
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
        if (emailError != null || tokenError != null || newPasswordError != null || confirmError != null) {
            state = state.copy(
                emailError = emailError,
                tokenError = tokenError,
                newPasswordError = newPasswordError,
                confirmPasswordError = confirmError,
            )
            return
        }

        state = state.copy(loading = true, error = null)
        viewModelScope.launch(context) {
            state = try {
                auth.resetPassword(email, token, state.newPassword)
                state.copy(loading = false, step = ForgotStep.COMPLETED, newPassword = "", confirmPassword = "", token = "")
            } catch (e: ApiException) {
                state.copy(loading = false, error = e.toUiText())
            } catch (e: IOException) {
                state.copy(loading = false, error = e.toUiText())
            }
        }
    }
}
