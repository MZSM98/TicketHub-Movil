package com.tickethub.ui.events

import com.tickethub.domain.model.Currency
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatTest {
    @Test
    fun `UTC start is shown in local time`() {
        // 02:00 UTC on Dec 5 is 20:00 on Dec 4 in Mexico City (UTC-6).
        val text = formatEventDate(Instant.parse("2026-12-05T02:00:00Z"), ZoneId.of("America/Mexico_City"))
        assertTrue(text, text.contains("4") && text.contains("2026") && text.endsWith("20:00"))
    }

    @Test
    fun `price keeps the decimals and names the currency`() {
        val text = formatPrice(BigDecimal("2500.00"), Currency.MXN)
        assertTrue(text, text.contains("2,500.00") && text.endsWith("MXN"))
    }
}
