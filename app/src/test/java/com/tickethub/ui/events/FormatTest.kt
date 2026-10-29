package com.tickethub.ui.events

import com.tickethub.domain.model.Currency
import java.math.BigDecimal
import java.time.Instant
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatTest {
    @Test
    fun `UTC start is shown in Mexico City time on any phone`() {
        // 02:00 UTC on Dec 5 is 20:00 on Dec 4 in Mexico City (UTC-6).
        val phoneZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo")) // the phone's zone must not matter
            assertEquals("vie 4 dic 2026, 20:00", formatEventDate(Instant.parse("2026-12-05T02:00:00Z")))
        } finally {
            TimeZone.setDefault(phoneZone)
        }
    }

    @Test
    fun `price keeps the decimals and names the currency`() {
        val text = formatPrice(BigDecimal("2500.00"), Currency.MXN)
        assertTrue(text, text.contains("2,500.00") && text.endsWith("MXN"))
    }
}
