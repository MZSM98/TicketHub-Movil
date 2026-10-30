package com.tickethub.ui.purchase

import com.tickethub.domain.model.Currency
import com.tickethub.domain.model.Reservation
import com.tickethub.domain.model.ReservationItem
import com.tickethub.domain.model.ReservationStatus
import java.math.BigDecimal
import java.time.Instant

internal val previewReservation = Reservation(
    id = 5001,
    eventId = 12,
    status = ReservationStatus.ACTIVE,
    purchaseId = null,
    expiresAt = Instant.parse("2026-10-26T15:50:00Z"),
    secondsRemaining = 600,
    total = BigDecimal("5000.00"),
    currency = Currency.MXN,
    items = listOf(
        ReservationItem(31, "VIP", 9002, "A", 2, 1, BigDecimal("2500.00")),
        ReservationItem(31, "VIP", 9004, "A", 4, 1, BigDecimal("2500.00")),
    ),
)
