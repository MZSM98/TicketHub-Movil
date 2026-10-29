package com.tickethub.domain

import com.tickethub.data.TestServer
import com.tickethub.data.expectApiException
import com.tickethub.data.remote.Tokens
import com.tickethub.data.repository.RemoteAuthRepository
import com.tickethub.domain.model.PasswordIssue
import com.tickethub.domain.model.validatePassword
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PasswordTest {
    @Test
    fun `72 ascii bytes is the maximum`() {
        assertNull(validatePassword("a".repeat(72)))
        assertEquals(PasswordIssue.TOO_LONG, validatePassword("a".repeat(73)))
    }

    @Test
    fun `accents and enie count as two bytes`() {
        assertNull(validatePassword("ñ".repeat(36))) // 72 bytes
        assertEquals(PasswordIssue.TOO_LONG, validatePassword("ñ".repeat(37))) // 37 chars, 74 bytes
        assertNull(validatePassword("a".repeat(70) + "é")) // 72 bytes
        assertEquals(PasswordIssue.TOO_LONG, validatePassword("a".repeat(71) + "á")) // 72 chars, 73 bytes
    }

    @Test
    fun `fewer than 8 characters is too short`() {
        assertEquals(PasswordIssue.TOO_SHORT, validatePassword("Contr1!"))
        assertNull(validatePassword("Contraseña1"))
    }

    @Test
    fun `register rejects a too long password before calling the API`() = runBlocking {
        TestServer().use { t ->
            val auth = RemoteAuthRepository(t.client.create(), t.tokens, t.client.refresher)

            val e = expectApiException { auth.register("Ana", "ana@example.com", "ñ".repeat(37)) }

            assertEquals("VALIDATION_ERROR", e.code)
            assertEquals(listOf(mapOf("field" to "password", "issue" to "too_long")), e.details!!["fields"])
            assertEquals(0, t.server.requestCount)
        }
    }

    @Test
    fun `change password checks the new password and sends this device's refresh token`() = runBlocking {
        TestServer().use { t ->
            val auth = RemoteAuthRepository(t.client.create(), t.tokens, t.client.refresher)
            t.tokens.set(Tokens("access-1", "refresh-1"))

            val e = expectApiException { auth.changePassword("Tmp-8f3K2q", "ñ".repeat(37)) }
            assertEquals(listOf(mapOf("field" to "newPassword", "issue" to "too_long")), e.details!!["fields"])

            t.server.enqueue(mockwebserver3.MockResponse(204))
            auth.changePassword("Tmp-8f3K2q", "MiNueva!2026")
            val sent = t.server.takeRequest()
            assertEquals("PUT", sent.method)
            assertEquals("/api/v1/users/me/password", sent.url.encodedPath)
            assertEquals("Bearer access-1", sent.headers["Authorization"])
            assertEquals(
                """{"currentPassword":"Tmp-8f3K2q","newPassword":"MiNueva!2026","refreshToken":"refresh-1"}""",
                sent.body!!.utf8(),
            )
        }
    }
}
