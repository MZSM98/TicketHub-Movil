package com.tickethub.data.remote.dto

import com.tickethub.domain.model.Currency
import com.tickethub.domain.model.ReservationStatus
import com.tickethub.domain.model.SeatStatus
import com.tickethub.domain.model.ZoneType
import kotlinx.serialization.Serializable

// inventory.yaml. Money fields are strings like "1500.00".

@Serializable
data class ZoneAvailabilityDto(
    val id: Long,
    val name: String,
    val type: ZoneType,
    val price: String,
    val currency: Currency,
    val capacity: Int,
    val available: Int,
    val soldOut: Boolean,
)

@Serializable
data class EventAvailabilityDto(val eventId: Long, val soldOut: Boolean, val zones: List<ZoneAvailabilityDto>)

@Serializable
data class SeatDto(val id: Long, val seatNumber: Int, val status: SeatStatus)

@Serializable
data class SeatRowDto(val rowLabel: String, val seats: List<SeatDto>)

@Serializable
data class SeatMapDto(
    val zoneId: Long,
    val eventId: Long,
    val name: String,
    val price: String,
    val currency: Currency,
    val rows: List<SeatRowDto>,
)

/**
 * One of `SeatItemInput { seatId }` or `GeneralItemInput { zoneId, quantity }`. Both schemas have
 * `additionalProperties: false`, so null fields must be left out of the JSON (`explicitNulls = false`).
 */
@Serializable
data class ReservationItemInputDto(
    val seatId: Long? = null,
    val zoneId: Long? = null,
    val quantity: Int? = null,
)

@Serializable
data class CreateReservationRequestDto(val eventId: Long, val items: List<ReservationItemInputDto>)

@Serializable
data class ReservationItemDto(
    val zoneId: Long,
    val zoneName: String,
    val seatId: Long? = null,
    val rowLabel: String? = null,
    val seatNumber: Int? = null,
    val quantity: Int,
    val unitPrice: String,
)

@Serializable
data class ReservationDto(
    val id: Long,
    val userId: Long,
    val eventId: Long,
    val status: ReservationStatus,
    /** inventory.yaml (TicketHub-API main): the purchase while CONFIRMED, null otherwise. */
    val purchaseId: Long? = null,
    val createdAt: String,
    val expiresAt: String,
    val secondsRemaining: Int,
    val total: String,
    val currency: Currency,
    val items: List<ReservationItemDto>,
)
