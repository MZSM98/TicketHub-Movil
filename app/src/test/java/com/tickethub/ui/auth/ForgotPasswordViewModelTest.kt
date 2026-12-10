package com.tickethub.ui.auth

import com.tickethub.R
import com.tickethub.data.TestServer
import com.tickethub.data.expectApiException
import com.tickethub.data.json
import com.tickethub.data.repository.RemoteAuthRepository
import com.tickethub.domain.model.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForgotPasswordViewModelTest {
    private val auth = FakeAuthRepository()

    @Test
    fun `request email validates email and moves to token step`() {
        val vm = ForgotPasswordViewModel(" ana@example.com ", auth, Dispatchers.Unconfined)
        assertEquals("ana@example.com", vm.state.email)

        vm.onEmailChange("bad")
        vm.onRequestReset()
        assertEquals(R.string.error_email_invalid, vm.state.emailError)
        assertTrue(auth.calls.isEmpty())

        vm.onEmailChange("ana@example.com")
        vm.onRequestReset()
        assertEquals(ForgotStep.RESET_WITH_TOKEN, vm.state.step)
        assertEquals(listOf("forgot ana@example.com"), auth.calls)
    }

    @Test
    fun `reset password validates token and matching passwords before sending`() {
        val vm = ForgotPasswordViewModel("ana@example.com", auth, Dispatchers.Unconfined)
        vm.onGoToTokenStep()
        vm.onTokenChange("short")
        vm.onNewPasswordChange("NewPass123!")
        vm.onConfirmPasswordChange("Different1!")
        vm.onResetPassword()

        assertEquals(R.string.error_token_invalid, vm.state.tokenError)
        assertEquals(R.string.profile_password_mismatch, vm.state.confirmPasswordError)
        assertTrue(auth.calls.isEmpty())

        vm.onTokenChange("eyJhbGciOiJIUzI1NiJ9.token")
        vm.onConfirmPasswordChange("NewPass123!")
        vm.onResetPassword()

        assertEquals(ForgotStep.COMPLETED, vm.state.step)
        assertEquals(listOf("reset ana@example.com eyJhbGciOiJIUzI1NiJ9.token NewPass123!"), auth.calls)
    }

    @Test
    fun `invalid reset token shows server error on token step`() {
        auth.resetAnswer = { _, _, _ -> throw ApiException(401, "INVALID_RESET_TOKEN", "Token de recuperación inválido o expirado") }
        val vm = ForgotPasswordViewModel("ana@example.com", auth, Dispatchers.Unconfined)
        vm.onGoToTokenStep()
        vm.onTokenChange("eyJhbGciOiJIUzI1NiJ9.expired")
        vm.onNewPasswordChange("NewPass123!")
        vm.onConfirmPasswordChange("NewPass123!")
        vm.onResetPassword()

        assertEquals(ForgotStep.RESET_WITH_TOKEN, vm.state.step)
        assertEquals(UiText.Raw("Token de recuperación inválido o expirado"), vm.state.error)
    }

    @Test
    fun `remote auth repository sends forgot and reset password requests`() = runBlocking {
        TestServer().use { t ->
            val repo = RemoteAuthRepository(t.client.create(), t.tokens, t.client.refresher)
            t.server.enqueue(json(200, """{"message":"Instrucciones enviadas"}"""))
            val message = repo.forgotPassword("ana@example.com")
            assertEquals("Instrucciones enviadas", message)
            val req1 = t.server.takeRequest()
            assertEquals("/api/v1/auth/forgot-password", req1.url.encodedPath)

            t.server.enqueue(MockResponse(204))
            repo.resetPassword("ana@example.com", "eyJhbGciOiJIUzI1NiJ9.reset", "NewPass123!")
            val req2 = t.server.takeRequest()
            assertEquals("/api/v1/auth/reset-password", req2.url.encodedPath)

            t.server.enqueue(json(401, """{"code":"INVALID_RESET_TOKEN","message":"Token inválido"}"""))
            val ex = expectApiException {
                repo.resetPassword("ana@example.com", "eyJhbGciOiJIUzI1NiJ9.reset", "NewPass123!")
            }
            assertEquals("INVALID_RESET_TOKEN", ex.code)
        }
    }
}
