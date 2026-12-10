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
import java.time.LocalDate
import java.time.Period
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val PHONE_MAX_LENGTH = 20
private const val MIN_AGE_YEARS = 18

data class RegisterUiState(
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val birthDate: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val acceptedTerms: Boolean = false,
    @param:StringRes val nameError: Int? = null,
    @param:StringRes val emailError: Int? = null,
    @param:StringRes val phoneError: Int? = null,
    @param:StringRes val birthDateError: Int? = null,
    @param:StringRes val passwordError: Int? = null,
    @param:StringRes val termsError: Int? = null,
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
    private val today: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {
    var state by mutableStateOf(RegisterUiState())
        private set

    fun onNameChange(value: String) {
        state = state.copy(name = value, nameError = null, error = null)
    }

    fun onEmailChange(value: String) {
        state = state.copy(email = value, emailError = null, error = null)
    }

    fun onPhoneChange(value: String) {
        state = state.copy(phone = value, phoneError = null, error = null)
    }

    fun onBirthDateChange(value: String) {
        state = state.copy(birthDate = value, birthDateError = null, error = null)
    }

    fun onPasswordChange(value: String) {
        state = state.copy(password = value, passwordError = null, error = null)
    }

    fun onTogglePasswordVisible() {
        state = state.copy(passwordVisible = !state.passwordVisible)
    }

    fun onAcceptedTermsChange(accepted: Boolean) {
        state = state.copy(acceptedTerms = accepted, termsError = null, error = null)
    }

    fun onSubmit() {
        if (state.loading || state.accountCreated) return
        val name = state.name.trim()
        val email = state.email.trim()
        val phone = state.phone.trim().ifEmpty { null }
        val birthDateRaw = state.birthDate.trim()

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
        val phoneError = when {
            phone != null && phone.length > PHONE_MAX_LENGTH -> R.string.error_phone_too_long
            else -> null
        }
        val parsedBirthDate = runCatching { LocalDate.parse(birthDateRaw) }.getOrNull()
        val now = today()
        val birthDateError = when {
            birthDateRaw.isEmpty() -> R.string.error_required
            parsedBirthDate == null || parsedBirthDate.isAfter(now) -> R.string.error_birth_date_invalid
            Period.between(parsedBirthDate, now).years < MIN_AGE_YEARS -> R.string.error_underage
            else -> null
        }
        val passwordError = when (validatePassword(state.password)) {
            PasswordIssue.TOO_SHORT -> R.string.error_password_too_short
            PasswordIssue.TOO_LONG -> R.string.error_password_too_long
            null -> null
        }
        val termsError = if (!state.acceptedTerms) R.string.error_terms_required else null

        if (nameError != null || emailError != null || phoneError != null ||
            birthDateError != null || passwordError != null || termsError != null
        ) {
            state = state.copy(
                nameError = nameError,
                emailError = emailError,
                phoneError = phoneError,
                birthDateError = birthDateError,
                passwordError = passwordError,
                termsError = termsError,
            )
            return
        }

        state = state.copy(loading = true, error = null)
        viewModelScope.launch(context) {
            state = try {
                auth.register(
                    name = name,
                    email = email,
                    password = state.password,
                    phone = phone,
                    birthDate = parsedBirthDate.toString(),
                    acceptedTerms = true,
                )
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
