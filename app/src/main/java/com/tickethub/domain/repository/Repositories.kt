package com.tickethub.domain.repository

import com.tickethub.domain.model.CheckoutSession
import com.tickethub.domain.model.Event
import com.tickethub.domain.model.EventAvailability
import com.tickethub.domain.model.EventFilter
import com.tickethub.domain.model.EventSales
import com.tickethub.domain.model.EventStatus
import com.tickethub.domain.model.Page
import com.tickethub.domain.model.Purchase
import com.tickethub.domain.model.Reservation
import com.tickethub.domain.model.ReservationRequestItem
import com.tickethub.domain.model.Role
import com.tickethub.domain.model.SeatMap
import com.tickethub.domain.model.Ticket
import com.tickethub.domain.model.TicketStatus
import com.tickethub.domain.model.TicketValidation
import com.tickethub.domain.model.User
import com.tickethub.domain.model.VerifyCheckoutResult
import kotlinx.coroutines.flow.Flow

// Every call throws ApiException when the API answers with an error (or the app rejects the
// input or response itself), and java.io.IOException when the network fails.

/** App-side ApiException code (httpStatus null): the account's role cannot use this app. */
const val ROLE_NOT_SUPPORTED = "ROLE_NOT_SUPPORTED"

interface AuthRepository {
    /** Checks the password limits before sending (VALIDATION_ERROR). */
    suspend fun register(
        name: String,
        email: String,
        password: String,
        phone: String? = null,
        birthDate: String? = null,
        acceptedTerms: Boolean? = null,
    ): User

    /**
     * Starts a session (saved on the device) and returns the logged-in user. A user whose role is
     * not in [allowedRoles] gets no session at all: nothing is saved, the server session is revoked
     * and ApiException [ROLE_NOT_SUPPORTED] is thrown.
     */
    suspend fun login(email: String, password: String, allowedRoles: Set<Role>): User

    /** True if a session from a previous login is still saved. Its access token may have expired. */
    fun hasSession(): Boolean

    /** Current login state; turns false on logout or when the server rejects the session (refresh 401). */
    val isLoggedIn: Flow<Boolean>

    /** Rotates the token pair now. Calls that get a 401 already do this by themselves. */
    suspend fun refresh()

    /** Ends the local session first, then revokes it on the server (errors ignored). */
    suspend fun logout()

    suspend fun me(): User

    /** Other devices are logged out; this one keeps its session. Checks the new password limits before sending. */
    suspend fun changePassword(currentPassword: String, newPassword: String)

    /** Public: sends password reset instructions if the email is registered. */
    suspend fun forgotPassword(email: String): String

    /** Public: resets the password with the emailed 6-digit code and revokes active sessions. */
    suspend fun resetPassword(email: String, code: String, newPassword: String)
}

interface EventRepository {
    suspend fun listEvents(filter: EventFilter = EventFilter()): Page<Event>
    suspend fun getEvent(eventId: Long): Event
    suspend fun getAvailability(eventId: Long): EventAvailability
    suspend fun getSeatMap(zoneId: Long): SeatMap

    /** STAFF only (403 FORBIDDEN otherwise): events the caller can validate tickets for. */
    suspend fun staffEvents(): List<Event>

    /** ORGANIZER only: events owned by the authenticated organizer. */
    suspend fun organizerEvents(status: EventStatus? = null, page: Int = 1, pageSize: Int = 20): Page<Event>
}

interface ReservationRepository {
    suspend fun createReservation(eventId: Long, items: List<ReservationRequestItem>): Reservation
    suspend fun getActiveReservation(): Reservation
    suspend fun getReservation(reservationId: Long): Reservation
    suspend fun cancelReservation(reservationId: Long): Reservation
}

interface PurchaseRepository {
    /** Creates a Stripe Checkout Session for an active reservation. */
    suspend fun createCheckoutSession(reservationId: Long): CheckoutSession

    /** Verifies a Stripe Checkout Session after the user returns from Chrome Custom Tabs. */
    suspend fun verifyCheckoutSession(sessionId: String): VerifyCheckoutResult

    /** PAID purchases, newest first. */
    suspend fun myPurchases(page: Int = 1, pageSize: Int = 20): Page<Purchase>

    /** One of my purchases (owner only; 404 PURCHASE_NOT_FOUND). */
    suspend fun getPurchase(purchaseId: Long): Purchase

    /** ORGANIZER only: sales KPIs, zone breakdown and daily breakdown for one event. */
    suspend fun getEventSales(eventId: Long): EventSales
}

interface TicketRepository {
    suspend fun myTickets(status: TicketStatus? = null, eventId: Long? = null, page: Int = 1, pageSize: Int = 20): Page<Ticket>
    suspend fun getTicket(ticketId: String): Ticket
    suspend fun getTicketQr(ticketId: String): ByteArray

    /** STAFF only. [qrToken] is the raw text read from the QR. */
    suspend fun validateTicket(eventId: Long, qrToken: String): TicketValidation
}
