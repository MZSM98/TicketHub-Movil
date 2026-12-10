package com.tickethub.data.remote.dto

import com.tickethub.domain.model.EventStatus
import com.tickethub.domain.model.TicketStatus
import com.tickethub.domain.model.ZoneType
import kotlinx.serialization.Serializable

// ticket.yaml. Ticket ids are UUID strings.

@Serializable
data class TicketDto(
    val id: String,
    val purchaseId: Long,
    val status: TicketStatus,
    val usedAt: String? = null,
    val qrImageUrl: String,
    val signedToken: String,
    val accessGate: String? = null,
    val event: TicketEventDto,
    val zone: TicketZoneDto,
    val seat: TicketSeatDto? = null,
    val issuedAt: String,
)

@Serializable
data class TicketEventDto(
    val id: Long,
    val title: String,
    val startsAt: String,
    val venueName: String,
    val city: String,
    val status: EventStatus,
)

@Serializable
data class TicketZoneDto(val id: Long, val name: String, val type: ZoneType, val accessGate: String? = null)

@Serializable
data class TicketSeatDto(val id: Long, val rowLabel: String, val seatNumber: Int)

@Serializable
data class ValidateTicketRequestDto(val eventId: Long, val qrToken: String)

@Serializable
data class ValidationResultDto(
    /** Always `ACCESS_GRANTED`; rejections come as an error body. */
    val result: String,
    val message: String,
    val ticket: ValidatedTicketDto,
)

@Serializable
data class ValidatedTicketDto(
    val id: String,
    val eventId: Long,
    val zoneName: String,
    val rowLabel: String? = null,
    val seatNumber: Int? = null,
    val usedAt: String,
    val validatedBy: Long,
)
