package com.tickethub.domain.model

import java.math.BigDecimal
import java.time.Instant

data class Page<T>(
    val items: List<T>,
    val page: Int,
    val pageSize: Int,
    val totalItems: Int,
    val totalPages: Int,
)

data class User(
    val id: Long,
    val name: String,
    val email: String,
    val role: Role,
    val status: UserStatus,
    /** Only for STAFF: id of the organizer that employs them. */
    val employerId: Long?,
    val mustChangePassword: Boolean,
    val organizationName: String? = null,
    val phone: String? = null,
    val birthDate: String? = null,
    val acceptedTermsAt: Instant? = null,
)

data class Venue(
    val id: Long,
    val name: String,
    val address: String,
    val city: String,
    val state: String? = null,
    val accessNotes: String? = null,
)

data class Event(
    val id: Long,
    val title: String,
    val description: String,
    val category: EventCategory,
    val startsAt: Instant,
    val status: EventStatus,
    val posterUrl: String?,
    val venue: Venue,
    val doorsOpenAt: Instant? = null,
    val endsAt: Instant? = null,
    val ageRestriction: AgeRestriction? = null,
    val lineup: String? = null,
    val accessPolicy: String? = null,
)

/** Filters of `GET /events`. Null means "not filtered". */
data class EventFilter(
    val q: String? = null,
    val category: EventCategory? = null,
    val city: String? = null,
    val venueId: Long? = null,
    val from: Instant? = null,
    val to: Instant? = null,
    val page: Int = 1,
    val pageSize: Int = 20,
)

data class ZoneAvailability(
    val id: Long,
    val name: String,
    val type: ZoneType,
    val price: BigDecimal,
    val currency: Currency,
    val capacity: Int,
    val available: Int,
    val soldOut: Boolean,
)

data class EventAvailability(val eventId: Long, val soldOut: Boolean, val zones: List<ZoneAvailability>)

data class Seat(val id: Long, val seatNumber: Int, val status: SeatStatus)

data class SeatRow(val rowLabel: String, val seats: List<Seat>)

data class SeatMap(
    val zoneId: Long,
    val eventId: Long,
    val name: String,
    val price: BigDecimal,
    val currency: Currency,
    val rows: List<SeatRow>,
)

/** One item of `POST /reservations`: a numbered seat, or N places in a general zone. */
sealed interface ReservationRequestItem {
    data class NumberedSeat(val seatId: Long) : ReservationRequestItem
    data class GeneralPlaces(val zoneId: Long, val quantity: Int) : ReservationRequestItem
}

data class ReservationItem(
    val zoneId: Long,
    val zoneName: String,
    val seatId: Long?,
    val rowLabel: String?,
    val seatNumber: Int?,
    val quantity: Int,
    val unitPrice: BigDecimal,
)

data class Reservation(
    val id: Long,
    val eventId: Long,
    val status: ReservationStatus,
    /** The purchase that paid it: set while CONFIRMED, null otherwise. */
    val purchaseId: Long?,
    val expiresAt: Instant,
    /** Server-computed, so the countdown does not depend on the device clock. */
    val secondsRemaining: Int,
    val total: BigDecimal,
    val currency: Currency,
    val items: List<ReservationItem>,
)

data class Purchase(
    val id: Long,
    val reservationId: Long,
    val eventId: Long,
    val total: BigDecimal,
    val currency: Currency,
    val status: PurchaseStatus,
    val failedAttempts: Int,
    val createdAt: Instant,
)

data class PurchaseResult(
    val purchase: Purchase,
    val ticketIssuance: TicketIssuance,
    /** UUIDs. Empty when [ticketIssuance] is PENDING. */
    val ticketIds: List<String>,
)

data class CheckoutSession(
    val purchaseId: Long,
    val reservationId: Long,
    val checkoutSessionId: String,
    val checkoutUrl: String,
    val expiresAt: Instant,
    val total: BigDecimal,
    val currency: Currency,
)

sealed interface VerifyCheckoutResult {
    data class Pending(val purchaseId: Long?, val status: PurchaseStatus = PurchaseStatus.CHECKOUT_PENDING) : VerifyCheckoutResult
    data class Completed(val result: PurchaseResult) : VerifyCheckoutResult
}

data class Ticket(
    /** UUID. */
    val id: String,
    val purchaseId: Long,
    val status: TicketStatus,
    val usedAt: Instant?,
    /** Same value encoded in the QR, so the app can draw the QR itself. */
    val signedToken: String,
    val accessGate: String? = null,
    val eventId: Long,
    val eventTitle: String,
    val eventStartsAt: Instant,
    val venueName: String,
    val city: String,
    val zoneName: String,
    val zoneType: ZoneType,
    val rowLabel: String?,
    val seatNumber: Int?,
    val issuedAt: Instant,
)

/** Successful `POST /tickets/validate` (green screen). Any rejection comes as [ApiException]. */
data class TicketValidation(
    val message: String,
    val ticketId: String,
    val zoneName: String,
    val rowLabel: String?,
    val seatNumber: Int?,
    val usedAt: Instant,
)

data class ZoneSales(
    val zoneId: Long,
    val zoneName: String,
    val capacity: Int,
    val ticketsSold: Int,
    val occupancyRate: Double,
    val grossRevenue: BigDecimal,
)

data class DaySales(
    val date: String,
    val purchases: Int,
    val ticketsSold: Int? = null,
    val grossRevenue: BigDecimal,
)

data class EventSales(
    val eventId: Long,
    val currency: Currency,
    val purchases: Int,
    val ticketsSold: Int,
    val capacity: Int,
    val occupancyRate: Double,
    val grossRevenue: BigDecimal,
    val byZone: List<ZoneSales>,
    val byDay: List<DaySales>,
)
