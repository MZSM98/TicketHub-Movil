package com.tickethub.ui.auth

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.NAME_MAX_LENGTH
import com.tickethub.domain.model.PasswordIssue
import com.tickethub.domain.model.isValidEmail
import com.tickethub.domain.model.validatePassword
import com.tickethub.domain.repository.AuthRepository
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class RegisterUiState(
    val name: String = "",
    val email: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    @param:StringRes val nameError: Int? = null,
    @param:StringRes val emailError: Int? = null,
    @param:StringRes val passwordError: Int? = null,
    val loading: Boolean = false,
    val error: UiText? = null,
    /** The account exists; true even if the automatic login after it failed. */
    val accountCreated: Boolean = false,
    val loggedIn: Boolean = false,
)

/** Buyer sign-up (identity.yaml registerBuyer), then the same credentials log in. */
class RegisterViewModel(
    private val auth: AuthRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf(RegisterUiState())
        private set

    fun onNameChange(value: String) {
        state = state.copy(name = value, nameError = null, error = null)
    }

    fun onEmailChange(value: String) {
        state = state.copy(email = value, emailError = null, error = null)
    }

    fun onPasswordChange(value: String) {
        state = state.copy(password = value, passwordError = null, error = null)
    }

    fun onTogglePasswordVisible() {
        state = state.copy(passwordVisible = !state.passwordVisible)
    }

    fun onSubmit() {
        if (state.loading || state.accountCreated) return
        val name = state.name.trim()
        val email = state.email.trim()
        val nameError = when {
            name.isEmpty() -> R.string.error_required
            name.length > NAME_MAX_LENGTH -> R.string.error_name_too_long
            else -> null
        }
        val emailError = when {
            email.isEmpty() -> R.string.error_required
            !isValidEmail(email) -> R.string.error_email_invalid
            else -> null
        }
        val passwordError = when (validatePassword(state.password)) {
            PasswordIssue.TOO_SHORT -> R.string.error_password_too_short
            PasswordIssue.TOO_LONG -> R.string.error_password_too_long
            null -> null
        }
        if (nameError != null || emailError != null || passwordError != null) {
            state = state.copy(nameError = nameError, emailError = emailError, passwordError = passwordError)
            return
        }
        state = state.copy(loading = true, error = null)
        viewModelScope.launch(context) {
            state = try {
                auth.register(name, email, state.password)
                state = state.copy(accountCreated = true)
                auth.login(email, state.password, APP_ROLES)
                state.copy(loading = false, loggedIn = true)
            } catch (e: ApiException) {
                state.copy(loading = false, error = if (state.accountCreated) createdButNotLoggedIn else e.toUiText())
            } catch (e: IOException) {
                state.copy(loading = false, error = if (state.accountCreated) createdButNotLoggedIn else e.toUiText())
            }
        }
    }

    private val createdButNotLoggedIn = UiText.Res(R.string.account_created_login_failed)
}
