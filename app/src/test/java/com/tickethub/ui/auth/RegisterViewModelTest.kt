package com.tickethub.ui.auth

import com.tickethub.R
import com.tickethub.domain.model.ApiException
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegisterViewModelTest {
    private val auth = FakeAuthRepository()
    private val vm = RegisterViewModel(auth, Dispatchers.Unconfined) { LocalDate.of(2026, 12, 10) }

    private fun fill(
        name: String = " Ana López ",
        email: String = "ana.lopez@example.com",
        phone: String = "5512345678",
        birthDate: String = "2000-05-15",
        password: String = "S3gura!2026",
        acceptedTerms: Boolean = true,
    ) {
        vm.onNameChange(name)
        vm.onEmailChange(email)
        vm.onPhoneChange(phone)
        vm.onBirthDateChange(birthDate)
        vm.onPasswordChange(password)
        vm.onAcceptedTermsChange(acceptedTerms)
    }

    @Test
    fun `required fields are checked before sending`() {
        fill(name = "   ", email = "", birthDate = "", password = "", acceptedTerms = false)
        vm.onSubmit()

        assertEquals(R.string.error_required, vm.state.nameError)
        assertEquals(R.string.error_required, vm.state.emailError)
        assertEquals(R.string.error_required, vm.state.birthDateError)
        assertEquals(R.string.error_password_too_short, vm.state.passwordError)
        assertEquals(R.string.error_terms_required, vm.state.termsError)
        assertTrue(auth.calls.isEmpty())
    }

    @Test
    fun `underage birth date and invalid format are rejected`() {
        fill(birthDate = "15-05-2000")
        vm.onSubmit()
        assertEquals(R.string.error_birth_date_invalid, vm.state.birthDateError)

        fill(birthDate = "2010-01-01")
        vm.onSubmit()
        assertEquals(R.string.error_underage, vm.state.birthDateError)
        assertTrue(auth.calls.isEmpty())
    }

    @Test
    fun `phone over 20 characters is rejected`() {
        fill(phone = "1".repeat(21))
        vm.onSubmit()
        assertEquals(R.string.error_phone_too_long, vm.state.phoneError)
        assertTrue(auth.calls.isEmpty())
    }

    @Test
    fun `name over 120 characters is rejected`() {
        fill(name = "a".repeat(121))
        vm.onSubmit()

        assertEquals(R.string.error_name_too_long, vm.state.nameError)
        assertTrue(auth.calls.isEmpty())
    }

    @Test
    fun `password limit is 72 bytes, so 37 enies are too long`() {
        fill(password = "ñ".repeat(37))
        vm.onSubmit()
        assertEquals(R.string.error_password_too_long, vm.state.passwordError)

        fill(password = "ñ".repeat(36))
        vm.onSubmit()
        assertNull(vm.state.passwordError)
        assertTrue(vm.state.loggedIn)
    }

    @Test
    fun `valid form registers with trimmed values, birthDate, phone and terms then logs in`() {
        fill()
        vm.onSubmit()

        assertEquals(
            listOf(
                "register Ana López ana.lopez@example.com S3gura!2026 5512345678 2000-05-15 true",
                "login ana.lopez@example.com S3gura!2026",
            ),
            auth.calls,
        )
        assertTrue(vm.state.loggedIn)
    }

    @Test
    fun `email already registered is shown and nothing else is sent`() {
        auth.registerAnswer = { throw ApiException(409, "EMAIL_ALREADY_REGISTERED", "El correo ya está registrado") }
        fill()
        vm.onSubmit()

        assertEquals(UiText.Res(R.string.error_email_taken), vm.state.error)
        assertFalse(vm.state.accountCreated)
        assertEquals(1, auth.calls.size)
    }

    @Test
    fun `failed login after the account was created says so and blocks a second sign-up`() {
        auth.loginAnswer = { throw IOException("down") }
        fill()
        vm.onSubmit()
        vm.onSubmit()

        assertTrue(vm.state.accountCreated)
        assertFalse(vm.state.loggedIn)
        assertEquals(UiText.Res(R.string.account_created_login_failed), vm.state.error)
        assertEquals(2, auth.calls.size)
    }

    @Test
    fun `server validation message is shown as is`() {
        auth.registerAnswer = { throw ApiException(400, "VALIDATION_ERROR", "Por favor llene todos los campos requeridos") }
        fill()
        vm.onSubmit()

        assertEquals(UiText.Raw("Por favor llene todos los campos requeridos"), vm.state.error)
    }
}
