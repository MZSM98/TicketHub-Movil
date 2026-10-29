package com.tickethub.data

import com.tickethub.data.remote.redactSecrets
import org.junit.Assert.assertEquals
import org.junit.Test

class LogRedactionTest {
    @Test
    fun `password and token fields are masked`() {
        val line = """{"email":"ana@example.com","password":"S3gura!2026"}"""
        assertEquals("""{"email":"ana@example.com","password":"██"}""", redactSecrets(line))
    }

    @Test
    fun `change password and token pair bodies are masked`() {
        val line = """{"currentPassword":"a\"b","newPassword": "MiNueva!2026","refreshToken":"q8Zt","accessToken":"eyJ","tokenType":"Bearer","expiresIn":3600}"""
        assertEquals(
            """{"currentPassword":"██","newPassword": "██","refreshToken":"██","accessToken":"██","tokenType":"Bearer","expiresIn":3600}""",
            redactSecrets(line),
        )
    }

    @Test
    fun `other lines are unchanged`() {
        val line = """{"code":"INVALID_CREDENTIALS","message":"Credenciales inválidas"}"""
        assertEquals(line, redactSecrets(line))
    }
}
