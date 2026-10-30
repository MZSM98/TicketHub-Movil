package com.tickethub.ui.purchase

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Reservation
import com.tickethub.domain.model.ReservationStatus
import com.tickethub.domain.model.TicketIssuance
import com.tickethub.domain.repository.EventRepository
import com.tickethub.domain.repository.PurchaseRepository
import com.tickethub.domain.repository.ReservationRepository
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.toLoadError
import java.io.IOException
import java.math.BigDecimal
import java.time.Instant
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Stripe test values from purchase.yaml (ProcessPurchaseRequest.paymentMethodToken). */
enum class TestCard(val token: String) {
    APPROVED("pm_card_visa"),
    DECLINED("pm_card_chargeDeclined"),
}

/** What the confirmation screen shows; amounts and date come from the server. */
data class Confirmation(
    val purchaseId: Long,
    val eventTitle: String?,
    val zones: String,
    val quantity: Int,
    val total: BigDecimal,
    val currency: String,
    val createdAt: Instant,
    /** `ticketIssuance: PENDING` (CU-09 EX1): paid, the tickets are still being issued. */
    val ticketsPending: Boolean = false,
)

data class CheckoutUiState(
    val reservation: LoadState<Reservation> = LoadState.Loading,
    val eventTitle: String? = null,
    val secondsRemaining: Int = 0,
    val expired: Boolean = false,
    val card: TestCard = TestCard.APPROVED,
    val paying: Boolean = false,
    val cancelling: Boolean = false,
    val error: UiText? = null,
    /** From `details.attemptsRemaining` of 402 answers; null until the first decline. */
    val attemptsRemaining: Int? = null,
    /** The reservation can no longer be paid (attempts exhausted, already paid, cancelled). */
    val finished: UiText? = null,
    val cancelled: Boolean = false,
    val confirmation: Confirmation? = null,
) {
    val canPay: Boolean
        get() = reservation is LoadState.Content && !expired && finished == null && !paying && !cancelling &&
            confirmation == null && attemptsRemaining != 0
}

/**
 * Reservation summary, countdown, cancel and payment. The countdown starts from the server's
 * `secondsRemaining` and advances with [elapsedMillis], a monotonic clock that keeps counting while
 * the device sleeps (never the wall clock, which the user can change). [onForeground] reloads the
 * reservation so the countdown resyncs with the server after the app was in the background.
 */
class CheckoutViewModel(
    private val reservationId: Long,
    private val reservations: ReservationRepository,
    private val purchases: PurchaseRepository,
    private val events: EventRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
    private val elapsedMillis: () -> Long = { SystemClock.elapsedRealtime() },
) : ViewModel() {
    var state by mutableStateOf(CheckoutUiState())
        private set

    private var serverSeconds = 0
    private var loadedAt = 0L

    init {
        load()
    }

    fun onRetry() = load()

    /**
     * The app came back to the foreground: `GET /reservations/{id}` again, without hiding the
     * screen. Only the countdown and status are updated; a failed reload keeps the local countdown.
     */
    fun onForeground() {
        val current = (state.reservation as? LoadState.Content)?.value ?: return
        if (!canResync()) return
        viewModelScope.launch(context) {
            val reservation = try {
                reservations.getReservation(current.id)
            } catch (_: ApiException) {
                return@launch
            } catch (_: IOException) {
                return@launch
            }
            // The answer may arrive late: whatever happened meanwhile (paid, finished, expired,
            // cancelling) wins over this older ACTIVE snapshot.
            if (!canResync()) return@launch
            show(reservation)
            openPaid(reservation)
        }
    }

    private fun canResync() =
        !(state.expired || state.paying || state.cancelling || state.finished != null || state.confirmation != null)

    fun onCardSelected(card: TestCard) {
        state = state.copy(card = card)
    }

    /** Called every second by the screen. */
    fun onTick() {
        if (state.reservation !is LoadState.Content || state.expired || state.confirmation != null) return
        val left = maxOf(0, serverSeconds - ((elapsedMillis() - loadedAt) / 1000).toInt())
        state = state.copy(secondsRemaining = left, expired = left == 0)
    }

    fun onPay() {
        val reservation = (state.reservation as? LoadState.Content)?.value ?: return
        onTick()
        if (!state.canPay) return
        val card = state.card
        state = state.copy(paying = true, error = null)
        viewModelScope.launch(context) {
            state = try {
                val result = purchases.purchase(reservation.id, card.token)
                state.copy(
                    paying = false,
                    confirmation = confirmation(reservation, result.purchase.id, result.purchase.total, result.purchase.createdAt)
                        .copy(ticketsPending = result.ticketIssuance == TicketIssuance.PENDING),
                )
            } catch (e: ApiException) {
                if (e.code == "RESERVATION_ALREADY_PAID") alreadyPaid(reservation, e) else paymentFailed(e)
            } catch (e: IOException) {
                state.copy(paying = false, error = e.toPurchaseText())
            }
        }
    }

    /**
     * 409 RESERVATION_ALREADY_PAID carries `details.purchaseId`: show that purchase
     * (`GET /purchases/{purchaseId}`). Without the id, or if that call fails, only the notice.
     */
    private suspend fun alreadyPaid(reservation: Reservation, e: ApiException): CheckoutUiState {
        val notice = state.copy(paying = false, finished = e.toPurchaseText())
        val purchaseId = e.detailLong("purchaseId") ?: return notice
        val paid = paidConfirmation(reservation, purchaseId) ?: return notice
        return state.copy(paying = false, confirmation = paid)
    }

    /**
     * A reservation read as CONFIRMED with its `purchaseId` (inventory.yaml on TicketHub-API main):
     * open that purchase's confirmation, as for RESERVATION_ALREADY_PAID. Without the id, or if
     * the purchase cannot be read, the "already paid" notice from [show] stays.
     */
    private suspend fun openPaid(reservation: Reservation) {
        if (reservation.status != ReservationStatus.CONFIRMED) return
        val purchaseId = reservation.purchaseId ?: return
        val paid = paidConfirmation(reservation, purchaseId) ?: return
        state = state.copy(finished = null, confirmation = paid)
    }

    /** `GET /purchases/{purchaseId}`; null if it fails. */
    private suspend fun paidConfirmation(reservation: Reservation, purchaseId: Long): Confirmation? {
        val purchase = try {
            purchases.getPurchase(purchaseId)
        } catch (_: ApiException) {
            return null
        } catch (_: IOException) {
            return null
        }
        // Purchase has no ticketIssuance in the contract, so no pending notice here.
        return confirmation(reservation, purchase.id, purchase.total, purchase.createdAt)
    }

    fun onCancel() {
        val reservation = (state.reservation as? LoadState.Content)?.value ?: return
        if (state.paying || state.cancelling) return
        state = state.copy(cancelling = true, error = null)
        viewModelScope.launch(context) {
            state = try {
                reservations.cancelReservation(reservation.id)
                state.copy(cancelling = false, cancelled = true)
            } catch (e: ApiException) {
                when (e.code) {
                    "RESERVATION_EXPIRED" -> state.copy(cancelling = false, expired = true)
                    "RESERVATION_ALREADY_CONFIRMED" -> state.copy(cancelling = false, finished = UiText.Res(R.string.error_already_paid))
                    else -> state.copy(cancelling = false, error = e.toPurchaseText())
                }
            } catch (e: IOException) {
                state.copy(cancelling = false, error = e.toPurchaseText())
            }
        }
    }

    private fun paymentFailed(e: ApiException): CheckoutUiState {
        val s = state.copy(paying = false)
        return when (e.code) {
            "PAYMENT_DECLINED" -> s.copy(error = UiText.Res(R.string.error_payment_declined), attemptsRemaining = e.detailInt("attemptsRemaining"))
            "PAYMENT_ATTEMPTS_EXHAUSTED" -> s.copy(finished = e.toPurchaseText(), attemptsRemaining = 0)
            "RESERVATION_EXPIRED" -> s.copy(expired = true)
            "RESERVATION_NOT_ACTIVE", "RESERVATION_NOT_FOUND" -> s.copy(finished = e.toPurchaseText())
            // 503 PAYMENT_GATEWAY_UNAVAILABLE: the user may try again. TicketHub-API PR #7 is merged in
            // main (830d489); purchase.yaml on main guarantees at most one charge per reservation and
            // that a retry after a 503 resolves the earlier attempt first.
            else -> s.copy(error = e.toPurchaseText())
        }
    }

    private fun confirmation(reservation: Reservation, purchaseId: Long, total: BigDecimal, createdAt: Instant) = Confirmation(
        purchaseId = purchaseId,
        eventTitle = state.eventTitle,
        zones = reservation.items.map { it.zoneName }.distinct().joinToString(", "),
        quantity = reservation.items.sumOf { it.quantity },
        total = total,
        currency = reservation.currency.name,
        createdAt = createdAt,
    )

    private fun show(reservation: Reservation) {
        serverSeconds = reservation.secondsRemaining
        loadedAt = elapsedMillis()
        state = state.copy(
            reservation = LoadState.Content(reservation),
            secondsRemaining = serverSeconds,
            expired = reservation.status == ReservationStatus.EXPIRED ||
                (reservation.status == ReservationStatus.ACTIVE && serverSeconds == 0),
            finished = when (reservation.status) {
                ReservationStatus.CONFIRMED -> UiText.Res(R.string.error_already_paid)
                ReservationStatus.CANCELLED -> UiText.Res(R.string.error_reservation_not_active)
                else -> null
            },
        )
    }

    private fun load() {
        state = state.copy(reservation = LoadState.Loading, error = null)
        viewModelScope.launch(context) {
            val reservation = try {
                reservations.getReservation(reservationId)
            } catch (e: ApiException) {
                state = state.copy(reservation = e.toLoadError())
                return@launch
            } catch (e: IOException) {
                state = state.copy(reservation = e.toLoadError())
                return@launch
            }
            show(reservation)
            // The title is only decoration: the summary works without it.
            val title = try {
                events.getEvent(reservation.eventId).title
            } catch (e: ApiException) {
                null
            } catch (e: IOException) {
                null
            }
            state = state.copy(eventTitle = title)
            openPaid(reservation)
        }
    }
}
