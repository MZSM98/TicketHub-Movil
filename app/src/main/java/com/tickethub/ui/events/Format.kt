package com.tickethub.ui.events

import com.tickethub.domain.model.Currency
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MEXICO = Locale.forLanguageTag("es-MX")
private val DATE_FORMAT = DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm", MEXICO)

/** API dates are UTC; the user sees them in the phone's time zone. */
fun formatEventDate(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    DATE_FORMAT.format(instant.atZone(zone))

fun formatPrice(price: BigDecimal, currency: Currency): String =
    NumberFormat.getCurrencyInstance(MEXICO).apply {
        this.currency = java.util.Currency.getInstance(currency.name)
    }.format(price) + " " + currency.name
