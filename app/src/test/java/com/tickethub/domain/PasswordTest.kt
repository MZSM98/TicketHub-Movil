package com.tickethub.domain

import com.tickethub.domain.model.PasswordIssue
import com.tickethub.domain.model.validatePassword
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
}
