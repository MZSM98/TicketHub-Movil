package com.tickethub.ui.purchase

import com.tickethub.domain.model.CheckoutSession
import com.tickethub.domain.model.Currency
import com.tickethub.domain.model.EventSales
import com.tickethub.domain.model.Page
import com.tickethub.domain.model.Purchase
import com.tickethub.domain.model.PurchaseResult
import com.tickethub.domain.model.PurchaseStatus
import com.tickethub.domain.model.Reservation
import com.tickethub.domain.model.ReservationItem
import com.tickethub.domain.model.ReservationRequestItem
import com.tickethub.domain.model.ReservationStatus
import com.tickethub.domain.model.TicketIssuance
import com.tickethub.domain.model.VerifyCheckoutResult
import com.tickethub.domain.repository.PurchaseRepository
import com.tickethub.domain.repository.ReservationRepository
import java.math.BigDecimal
import java.time.Instant

class FakeReservationRepository : ReservationRepository {
    val created = mutableListOf<List<ReservationRequestItem>>()
    val cancelled = mutableListOf<Long>()
    var create: suspend (List<ReservationRequestItem>) -> Reservation = { reservation() }
    var get: suspend (Long) -> Reservation = { reservation(id = it) }
    var cancel: suspend (Long) -> Reservation = { reservation(id = it, status = ReservationStatus.CANCELLED) }

    override suspend fun createReservation(eventId: Long, items: List<ReservationRequestItem>) = create(items.also { created += it })
    override suspend fun getActiveReservation() = error("not used")
    override suspend fun getReservation(reservationId: Long) = get(reservationId)
    override suspend fun cancelReservation(reservationId: Long) = cancel(reservationId.also { cancelled += it })
}

class FakePurchaseRepository : PurchaseRepository {
    val createdSessions = mutableListOf<Long>()
    val verifiedSessions = mutableListOf<String>()
    var createSession: suspend (Long) -> CheckoutSession = { checkoutSession(reservationId = it) }
    var verifySession: suspend (String) -> VerifyCheckoutResult = { VerifyCheckoutResult.Completed(paid()) }

    override suspend fun createCheckoutSession(reservationId: Long) =
        createSession(reservationId.also { createdSessions += it })

    override suspend fun verifyCheckoutSession(sessionId: String) =
        verifySession(sessionId.also { verifiedSessions += it })

    override suspend fun myPurchases(page: Int, pageSize: Int): Page<Purchase> = error("not used")
    val fetched = mutableListOf<Long>()
    var get: suspend (Long) -> Purchase = { paid().purchase.copy(id = it) }
    override suspend fun getPurchase(purchaseId: Long) = get(purchaseId.also { fetched += it })
    override suspend fun getEventSales(eventId: Long): EventSales = error("not used")
}

fun reservation(
    id: Long = 5001,
    status: ReservationStatus = ReservationStatus.ACTIVE,
    secondsRemaining: Int = 600,
    purchaseId: Long? = null,
) = Reservation(
    id = id,
    eventId = 12,
    status = status,
    purchaseId = purchaseId,
    expiresAt = Instant.parse("2026-10-26T15:50:00Z"),
    secondsRemaining = secondsRemaining,
    total = BigDecimal("1800.00"),
    currency = Currency.MXN,
    items = listOf(ReservationItem(32, "General", null, null, null, 2, BigDecimal("900.00"))),
)

fun checkoutSession(
    purchaseId: Long = 8001,
    reservationId: Long = 5001,
    sessionId: String = "cs_test_a1b2c3",
) = CheckoutSession(
    purchaseId = purchaseId,
    reservationId = reservationId,
    checkoutSessionId = sessionId,
    checkoutUrl = "https://checkout.stripe.com/c/pay/$sessionId",
    expiresAt = Instant.parse("2026-10-26T15:50:00Z"),
    total = BigDecimal("1800.00"),
    currency = Currency.MXN,
)

fun paid() = PurchaseResult(
    Purchase(8001, 5001, 12, BigDecimal("1800.00"), Currency.MXN, PurchaseStatus.PAID, 0, Instant.parse("2026-10-26T15:45:10Z")),
    TicketIssuance.ISSUED,
    listOf("3f1c9a6e-6b2d-4c8e-9a51-2f0d7c1e4b10"),
)
