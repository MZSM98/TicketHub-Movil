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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForgotPasswordViewModelTest {
    private val auth = FakeAuthRepository()

    @Test
    fun `request email validates email and moves to code step`() {
        val vm = ForgotPasswordViewModel(" ana@example.com ", auth, Dispatchers.Unconfined)
        assertEquals("ana@example.com", vm.state.email)

        vm.onEmailChange("bad")
        vm.onRequestReset()
        assertEquals(R.string.error_email_invalid, vm.state.emailError)
        assertTrue(auth.calls.isEmpty())

        vm.onEmailChange("ana@example.com")
        vm.onRequestReset()
        assertEquals(ForgotStep.RESET_WITH_CODE, vm.state.step)
        assertEquals(listOf("forgot ana@example.com"), auth.calls)
    }

    @Test
    fun `reset password validates 6-digit code and matching passwords before sending`() {
        val vm = ForgotPasswordViewModel("ana@example.com", auth, Dispatchers.Unconfined)
        vm.onGoToCodeStep()
        vm.onCodeChange("12a3")
        assertEquals("123", vm.state.code)
        vm.onNewPasswordChange("NewPass123!")
        vm.onConfirmPasswordChange("Different1!")
        vm.onResetPassword()

        assertEquals(R.string.error_code_invalid, vm.state.codeError)
        assertEquals(R.string.profile_password_mismatch, vm.state.confirmPasswordError)
        assertTrue(auth.calls.isEmpty())

        vm.onCodeChange("48291099")
        assertEquals("482910", vm.state.code)
        vm.onConfirmPasswordChange("NewPass123!")
        vm.onResetPassword()

        assertEquals(ForgotStep.COMPLETED, vm.state.step)
        assertEquals(listOf("reset ana@example.com 482910 NewPass123!"), auth.calls)
    }

    @Test
    fun `invalid reset code shows code error below code field`() {
        auth.resetAnswer = { _, _, _ -> throw ApiException(401, "INVALID_RESET_CODE", "El código de verificación es inválido o expiró") }
        val vm = ForgotPasswordViewModel("ana@example.com", auth, Dispatchers.Unconfined)
        vm.onGoToCodeStep()
        vm.onCodeChange("111111")
        vm.onNewPasswordChange("NewPass123!")
        vm.onConfirmPasswordChange("NewPass123!")
        vm.onResetPassword()

        assertEquals(ForgotStep.RESET_WITH_CODE, vm.state.step)
        assertEquals(R.string.error_code_invalid, vm.state.codeError)
        assertNull(vm.state.error)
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
            repo.resetPassword("ana@example.com", "482910", "NewPass123!")
            val req2 = t.server.takeRequest()
            assertEquals("/api/v1/auth/reset-password", req2.url.encodedPath)
            assertTrue(req2.body?.utf8()?.contains(""""code":"482910"""") == true)

            t.server.enqueue(json(401, """{"code":"INVALID_RESET_CODE","message":"El código de verificación es inválido o expiró"}"""))
            val ex = expectApiException {
                repo.resetPassword("ana@example.com", "482910", "NewPass123!")
            }
            assertEquals("INVALID_RESET_CODE", ex.code)
        }
    }
}
