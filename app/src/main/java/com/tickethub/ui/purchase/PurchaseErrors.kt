package com.tickethub.ui.purchase

import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.ui.auth.UiText
import java.io.IOException

/** Codes of inventory.yaml and purchase.yaml that get their own text; others show the API message. */
internal fun Exception.toPurchaseText(): UiText = when (this) {
    is IOException -> UiText.Res(R.string.error_network)
    is ApiException -> when (code) {
        "ACTIVE_RESERVATION_EXISTS" -> UiText.Res(R.string.error_active_reservation)
        "SEAT_UNAVAILABLE" -> UiText.Res(R.string.error_seat_unavailable)
        "ZONE_CAPACITY_EXCEEDED" -> UiText.Res(R.string.error_zone_capacity)
        "TOO_MANY_TICKETS" -> UiText.Res(R.string.error_too_many_tickets)
        "EVENT_NOT_FOUND", "EVENT_NOT_AVAILABLE", "EVENT_CANCELLED" -> UiText.Res(R.string.error_event_unavailable)
        "RESERVATION_EXPIRED" -> UiText.Res(R.string.reservation_expired)
        // purchase.yaml: the message says whether the seats were released or the release is pending.
        "PAYMENT_ATTEMPTS_EXHAUSTED" -> if (message.isBlank()) UiText.Res(R.string.error_attempts_exhausted) else UiText.Raw(message)
        "RESERVATION_ALREADY_PAID" -> UiText.Res(R.string.error_already_paid)
        "RESERVATION_NOT_ACTIVE", "RESERVATION_NOT_FOUND" -> UiText.Res(R.string.error_reservation_not_active)
        "PAYMENT_GATEWAY_UNAVAILABLE", "PAYMENT_GATEWAY_ERROR" -> UiText.Res(R.string.error_gateway)
        "SERVICE_UNAVAILABLE" -> UiText.Res(R.string.error_service_unavailable)
        else -> UiText.Raw(message)
    }
    else -> throw this
}

/** A number from `details` (JSON numbers arrive as Long or Double). */
internal fun ApiException.detailInt(key: String): Int? = (details?.get(key) as? Number)?.toInt()

internal fun ApiException.detailLong(key: String): Long? = (details?.get(key) as? Number)?.toLong()
