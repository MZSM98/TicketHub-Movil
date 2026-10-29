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

/** Events happen in Mexico, so times always show in Mexico City time, whatever the phone's zone. */
val MEXICO_CITY: ZoneId = ZoneId.of("America/Mexico_City")

/** API dates are UTC. */
fun formatEventDate(instant: Instant): String = DATE_FORMAT.format(instant.atZone(MEXICO_CITY))

fun formatPrice(price: BigDecimal, currency: Currency): String =
    NumberFormat.getCurrencyInstance(MEXICO).apply {
        this.currency = java.util.Currency.getInstance(currency.name)
    }.format(price) + " " + currency.name
