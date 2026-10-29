package com.tickethub.ui.auth

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Role
import com.tickethub.domain.model.isValidEmail
import com.tickethub.domain.repository.AuthRepository
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    @param:StringRes val emailError: Int? = null,
    @param:StringRes val passwordError: Int? = null,
    val loading: Boolean = false,
    val error: UiText? = null,
    val loggedIn: Boolean = false,
)

/** Roles this app serves: buyers and event staff. */
internal val APP_ROLES = setOf(Role.BUYER, Role.STAFF)

/** [context] runs the API calls; tests pass Dispatchers.Unconfined. */
class LoginViewModel(
    private val auth: AuthRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf(LoginUiState())
        private set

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
        if (state.loading) return
        val email = state.email.trim()
        val emailError = when {
            email.isEmpty() -> R.string.error_required
            !isValidEmail(email) -> R.string.error_email_invalid
            else -> null
        }
        val passwordError = if (state.password.isEmpty()) R.string.error_required else null
        if (emailError != null || passwordError != null) {
            state = state.copy(emailError = emailError, passwordError = passwordError)
            return
        }
        state = state.copy(loading = true, error = null)
        viewModelScope.launch(context) {
            state = try {
                val user = auth.login(email, state.password)
                if (user.role in APP_ROLES) {
                    state.copy(loading = false, loggedIn = true)
                } else {
                    auth.logout() // organizers and admins use the desktop app
                    state.copy(loading = false, error = UiText.Res(R.string.error_role_not_supported))
                }
            } catch (e: ApiException) {
                state.copy(loading = false, error = e.toUiText())
            } catch (e: IOException) {
                state.copy(loading = false, error = e.toUiText())
            }
        }
    }
}
