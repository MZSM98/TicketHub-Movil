package com.tickethub.data.remote.dto

import com.tickethub.domain.model.Currency
import com.tickethub.domain.model.PurchaseStatus
import com.tickethub.domain.model.TicketIssuance
import kotlinx.serialization.Serializable

// purchase.yaml

@Serializable
data class CreateCheckoutSessionRequestDto(
    val reservationId: Long,
    val successUrl: String? = null,
    val cancelUrl: String? = null,
)

@Serializable
data class CheckoutSessionDto(
    val purchaseId: Long,
    val reservationId: Long,
    val checkoutSessionId: String,
    val checkoutUrl: String,
    val expiresAt: String,
    val total: String,
    val currency: Currency,
)

@Serializable
data class VerifyCheckoutSessionResponseDto(
    val purchaseId: Long? = null,
    val status: PurchaseStatus? = null,
    val purchase: PurchaseDto? = null,
    val ticketIssuance: TicketIssuance? = null,
    val ticketIds: List<String>? = null,
)

@Serializable
data class PurchaseDto(
    val id: Long,
    val reservationId: Long,
    val userId: Long,
    val eventId: Long,
    val total: String,
    val currency: Currency,
    val paymentProvider: String,
    val paymentReference: String? = null,
    val status: PurchaseStatus,
    val failedAttempts: Int,
    val createdAt: String,
)

@Serializable
data class PurchaseResultDto(
    val purchase: PurchaseDto,
    val ticketIssuance: TicketIssuance,
    val ticketIds: List<String>,
)

@Serializable
data class EventSalesDto(
    val eventId: Long,
    val currency: Currency = Currency.MXN,
    val purchases: Int = 0,
    val ticketsSold: Int = 0,
    val capacity: Int = 0,
    val occupancyRate: Double = 0.0,
    val grossRevenue: String = "0.00",
    val byZone: List<ZoneSalesDto> = emptyList(),
    val byDay: List<DaySalesDto> = emptyList(),
)

@Serializable
data class ZoneSalesDto(
    val zoneId: Long = 0,
    val name: String? = null,
    val zoneName: String? = null,
    val price: String? = null,
    val capacity: Int = 0,
    val sold: Int? = null,
    val ticketsSold: Int? = null,
    val reserved: Int? = null,
    val occupancyRate: Double? = null,
    val revenue: String? = null,
    val grossRevenue: String? = null,
)

@Serializable
data class DaySalesDto(
    val date: String,
    val purchases: Int = 0,
    val ticketsSold: Int? = null,
    val revenue: String? = null,
    val grossRevenue: String? = null,
)
