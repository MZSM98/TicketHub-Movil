package com.tickethub.data.remote.dto

import com.tickethub.domain.model.Currency
import com.tickethub.domain.model.PurchaseStatus
import com.tickethub.domain.model.TicketIssuance
import kotlinx.serialization.Serializable

// purchase.yaml

@Serializable
data class ProcessPurchaseRequestDto(val reservationId: Long, val paymentMethodToken: String)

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
