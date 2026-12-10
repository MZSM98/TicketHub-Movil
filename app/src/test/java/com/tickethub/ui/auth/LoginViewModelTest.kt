package com.tickethub.ui.auth

import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Role
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginViewModelTest {
    private val auth = FakeAuthRepository()
    private val vm = LoginViewModel(auth, Dispatchers.Unconfined)

    private fun fill(email: String = " ana.lopez@example.com ", password: String = "S3gura!2026") {
        vm.onEmailChange(email)
        vm.onPasswordChange(password)
    }

    @Test
    fun `empty form is not sent`() {
        vm.onSubmit()

        assertEquals(R.string.error_required, vm.state.emailError)
        assertEquals(R.string.error_required, vm.state.passwordError)
        assertTrue(auth.calls.isEmpty())
    }

    @Test
    fun `invalid email is not sent and typing clears the error`() {
        fill(email = "ana@example")
        vm.onSubmit()
        assertEquals(R.string.error_email_invalid, vm.state.emailError)
        assertTrue(auth.calls.isEmpty())

        vm.onEmailChange("ana@example.com")
        assertNull(vm.state.emailError)
    }

    @Test
    fun `valid form logs in with the trimmed email`() {
        fill()
        vm.onSubmit()

        assertEquals(listOf("login ana.lopez@example.com S3gura!2026"), auth.calls)
        assertTrue(vm.state.loggedIn)
        assertFalse(vm.state.loading)
    }

    @Test
    fun `loading while the call runs, and a second tap is ignored`() {
        val gate = auth.holdLogin()
        fill()
        vm.onSubmit()
        vm.onSubmit()

        assertTrue(vm.state.loading)
        assertEquals(1, auth.calls.size)

        gate.complete(user())
        assertFalse(vm.state.loading)
        assertTrue(vm.state.loggedIn)
    }

    @Test
    fun `api error codes become messages`() {
        for ((code, text) in listOf(
            "INVALID_CREDENTIALS" to UiText.Res(R.string.error_invalid_credentials),
            "ACCOUNT_SUSPENDED" to UiText.Res(R.string.error_account_suspended),
            "SERVICE_UNAVAILABLE" to UiText.Raw("Servicio temporalmente inactivo"),
        )) {
            auth.loginAnswer = { throw ApiException(401, code, "Servicio temporalmente inactivo") }
            fill()
            vm.onSubmit()
            assertEquals(text, vm.state.error)
            assertFalse(vm.state.loggedIn)
        }
    }

    @Test
    fun `network failure shows the connection message`() {
        auth.loginAnswer = { throw IOException("down") }
        fill()
        vm.onSubmit()

        assertEquals(UiText.Res(R.string.error_network), vm.state.error)
    }

    @Test
    fun `staff can log in`() {
        auth.loginAnswer = { user(Role.STAFF) }
        fill()
        vm.onSubmit()

        assertTrue(vm.state.loggedIn)
    }

    @Test
    fun `organizer can log in`() {
        auth.loginAnswer = { user(Role.ORGANIZER) }
        fill()
        vm.onSubmit()

        assertTrue(vm.state.loggedIn)
    }

    @Test
    fun `admin gets no session and a message`() {
        auth.loginAnswer = { user(Role.ADMIN) }
        fill()
        vm.onSubmit()

        assertFalse(vm.state.loggedIn)
        assertEquals(UiText.Res(R.string.error_role_not_supported), vm.state.error)
        assertFalse(auth.hasSession())
    }

    @Test
    fun `password visibility toggles`() {
        vm.onTogglePasswordVisible()
        assertTrue(vm.state.passwordVisible)
        vm.onTogglePasswordVisible()
        assertFalse(vm.state.passwordVisible)
    }
}
