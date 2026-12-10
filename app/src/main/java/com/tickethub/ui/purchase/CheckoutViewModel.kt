package com.tickethub.ui.purchase

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.CheckoutSession
import com.tickethub.domain.model.Reservation
import com.tickethub.domain.model.ReservationStatus
import com.tickethub.domain.model.TicketIssuance
import com.tickethub.domain.model.VerifyCheckoutResult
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the confirmation screen shows; amounts and date come from the server. */
data class Confirmation(
    val purchaseId: Long,
    val eventId: Long,
    val eventTitle: String?,
    val zones: String,
    val quantity: Int,
    val total: BigDecimal,
    val currency: String,
    val createdAt: Instant,
    /** `ticketIssuance: PENDING` (CU-09 EX1): paid, the tickets are still being issued. */
    val ticketsPending: Boolean = false,
    val ticketIds: List<String> = emptyList(),
)

data class CheckoutUiState(
    val reservation: LoadState<Reservation> = LoadState.Loading,
    val eventTitle: String? = null,
    val secondsRemaining: Int = 0,
    val expired: Boolean = false,
    val paying: Boolean = false,
    val verifying: Boolean = false,
    val cancelling: Boolean = false,
    val checkoutSession: CheckoutSession? = null,
    val pendingCheckoutUrl: String? = null,
    val checkoutLaunched: Boolean = false,
    val checkoutPending: Boolean = false,
    val error: UiText? = null,
    /** From `details.attemptsRemaining` of 402 answers; null until the first decline. */
    val attemptsRemaining: Int? = null,
    /** The reservation can no longer be paid (attempts exhausted, already paid, cancelled). */
    val finished: UiText? = null,
    val cancelled: Boolean = false,
    val confirmation: Confirmation? = null,
) {
    val canPay: Boolean
        get() = reservation is LoadState.Content && !expired && finished == null && !paying && !verifying &&
            !cancelling && confirmation == null && attemptsRemaining != 0
}

/**
 * Reservation summary, countdown, cancel and Stripe Checkout flow. The countdown starts from the
 * server's `secondsRemaining` and advances with [elapsedMillis], a monotonic clock that keeps
 * counting while the device sleeps (never the wall clock, which the user can change). [onForeground]
 * reloads the reservation and verifies any active Stripe Checkout session after returning from Custom Tabs.
 */
class CheckoutViewModel(
    private val reservationId: Long,
    private val reservations: ReservationRepository,
    private val purchases: PurchaseRepository,
    private val events: EventRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
    private val elapsedMillis: () -> Long = { SystemClock.elapsedRealtime() },
    private val pollDelayMillis: Long = 2_500L,
    private val maxAutoPollAttempts: Int = 4,
) : ViewModel() {
    var state by mutableStateOf(CheckoutUiState())
        private set

    private var serverSeconds = 0
    private var loadedAt = 0L
    private var pollJob: Job? = null

    init {
        load()
    }

    fun onRetry() = load()

    /**
     * The app came back to the foreground: resyncs the reservation countdown and, if the user was
     * sent to Stripe Checkout via Custom Tabs, verifies the session status automatically.
     */
    fun onForeground() {
        val current = (state.reservation as? LoadState.Content)?.value ?: return
        if (!canResync()) return
        val sessionIdToVerify = state.checkoutSession?.checkoutSessionId?.takeIf { state.checkoutLaunched }
        viewModelScope.launch(context) {
            val reservation = try {
                reservations.getReservation(current.id)
            } catch (_: ApiException) {
                null
            } catch (_: IOException) {
                null
            }
            if (reservation != null) {
                if (!canResync()) return@launch
                show(reservation)
                openPaid(reservation)
            }
            if (sessionIdToVerify != null && canVerify()) {
                verifySession(sessionIdToVerify, startPolling = true)
            }
        }
    }

    private fun canResync() =
        !(state.expired || state.paying || state.verifying || state.cancelling || state.finished != null || state.confirmation != null)

    private fun canVerify() =
        state.reservation is LoadState.Content && !state.expired && !state.verifying &&
            !state.cancelling && state.finished == null && state.confirmation == null

    /** Called every second by the screen. */
    fun onTick() {
        if (state.reservation !is LoadState.Content || state.expired || state.confirmation != null) return
        val left = maxOf(0, serverSeconds - ((elapsedMillis() - loadedAt) / 1000).toInt())
        if (left == 0) {
            pollJob?.cancel()
            state = state.copy(secondsRemaining = 0, expired = true, verifying = false)
        } else {
            state = state.copy(secondsRemaining = left)
        }
    }

    fun onPay() {
        val reservation = (state.reservation as? LoadState.Content)?.value ?: return
        onTick()
        if (!state.canPay) return
        val existing = state.checkoutSession
        if (existing != null) {
            state = state.copy(pendingCheckoutUrl = existing.checkoutUrl, error = null)
            return
        }
        state = state.copy(paying = true, error = null)
        viewModelScope.launch(context) {
            state = try {
                val session = purchases.createCheckoutSession(reservation.id)
                state.copy(
                    paying = false,
                    checkoutSession = session,
                    pendingCheckoutUrl = session.checkoutUrl,
                )
            } catch (e: ApiException) {
                if (e.code == "RESERVATION_ALREADY_PAID") alreadyPaid(reservation, e) else paymentFailed(e)
            } catch (e: IOException) {
                state.copy(paying = false, error = e.toPurchaseText())
            }
        }
    }

    fun onCheckoutUrlLaunched() {
        state = state.copy(pendingCheckoutUrl = null, checkoutLaunched = true)
    }

    fun onCheckoutLaunchFailed() {
        state = state.copy(pendingCheckoutUrl = null, error = UiText.Res(R.string.error_browser_unavailable))
    }

    fun onVerifyPayment() {
        val session = state.checkoutSession ?: return
        if (!canVerify()) return
        viewModelScope.launch(context) {
            verifySession(session.checkoutSessionId, startPolling = true)
        }
    }

    private suspend fun verifySession(sessionId: String, startPolling: Boolean) {
        val reservation = (state.reservation as? LoadState.Content)?.value ?: return
        if (!canVerify()) return
        if (startPolling) pollJob?.cancel()
        state = state.copy(verifying = true, error = null)
        val result = try {
            purchases.verifyCheckoutSession(sessionId)
        } catch (e: ApiException) {
            state = if (e.code == "RESERVATION_ALREADY_PAID") alreadyPaid(reservation, e) else verifyFailed(e)
            return
        } catch (e: IOException) {
            state = state.copy(verifying = false, error = e.toPurchaseText())
            return
        }

        when (result) {
            is VerifyCheckoutResult.Completed -> {
                pollJob?.cancel()
                val purchaseResult = result.result
                state = state.copy(
                    verifying = false,
                    checkoutPending = false,
                    confirmation = confirmation(
                        reservation = reservation,
                        purchaseId = purchaseResult.purchase.id,
                        total = purchaseResult.purchase.total,
                        createdAt = purchaseResult.purchase.createdAt,
                        ticketsPending = purchaseResult.ticketIssuance == TicketIssuance.PENDING,
                        ticketIds = purchaseResult.ticketIds,
                    ),
                )
            }
            is VerifyCheckoutResult.Pending -> {
                state = state.copy(verifying = false, checkoutPending = true)
                if (startPolling && maxAutoPollAttempts > 0) {
                    startPendingPoll(sessionId)
                }
            }
        }
    }

    private fun startPendingPoll(sessionId: String) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch(context) {
            repeat(maxAutoPollAttempts) {
                delay(pollDelayMillis)
                if (!canVerify() || !state.checkoutPending) return@launch
                verifySession(sessionId, startPolling = false)
                if (state.confirmation != null || state.finished != null || state.expired || !state.checkoutPending) {
                    return@launch
                }
            }
        }
    }

    /**
     * 409 RESERVATION_ALREADY_PAID carries `details.purchaseId`: show that purchase
     * (`GET /purchases/{purchaseId}`). Without the id, or if that call fails, only the notice.
     */
    private suspend fun alreadyPaid(reservation: Reservation, e: ApiException): CheckoutUiState {
        pollJob?.cancel()
        val notice = state.copy(paying = false, verifying = false, checkoutPending = false, finished = e.toPurchaseText())
        val purchaseId = e.detailLong("purchaseId") ?: return notice
        val paid = paidConfirmation(reservation, purchaseId) ?: return notice
        return state.copy(paying = false, verifying = false, checkoutPending = false, confirmation = paid)
    }

    private suspend fun openPaid(reservation: Reservation) {
        if (reservation.status != ReservationStatus.CONFIRMED) return
        val purchaseId = reservation.purchaseId ?: return
        val paid = paidConfirmation(reservation, purchaseId) ?: return
        pollJob?.cancel()
        state = state.copy(finished = null, verifying = false, checkoutPending = false, confirmation = paid)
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
        return confirmation(reservation, purchase.id, purchase.total, purchase.createdAt)
    }

    fun onCancel() {
        val reservation = (state.reservation as? LoadState.Content)?.value ?: return
        if (state.paying || state.verifying || state.cancelling) return
        pollJob?.cancel()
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
            else -> s.copy(error = e.toPurchaseText())
        }
    }

    private fun verifyFailed(e: ApiException): CheckoutUiState {
        val s = state.copy(verifying = false)
        return when (e.code) {
            "CHECKOUT_PENDING", "PAYMENT_PENDING" -> s.copy(checkoutPending = true)
            "PAYMENT_DECLINED" -> s.copy(
                checkoutPending = false,
                checkoutSession = null,
                checkoutLaunched = false,
                error = UiText.Res(R.string.error_payment_declined),
                attemptsRemaining = e.detailInt("attemptsRemaining"),
            )
            "PAYMENT_ATTEMPTS_EXHAUSTED" -> s.copy(checkoutPending = false, finished = e.toPurchaseText(), attemptsRemaining = 0)
            "RESERVATION_EXPIRED" -> s.copy(checkoutPending = false, expired = true)
            "RESERVATION_NOT_ACTIVE", "RESERVATION_NOT_FOUND" -> s.copy(checkoutPending = false, finished = e.toPurchaseText())
            else -> s.copy(error = e.toPurchaseText())
        }
    }

    private fun confirmation(
        reservation: Reservation,
        purchaseId: Long,
        total: BigDecimal,
        createdAt: Instant,
        ticketsPending: Boolean = false,
        ticketIds: List<String> = emptyList(),
    ) = Confirmation(
        purchaseId = purchaseId,
        eventId = reservation.eventId,
        eventTitle = state.eventTitle,
        zones = reservation.items.map { it.zoneName }.distinct().joinToString(", "),
        quantity = reservation.items.sumOf { it.quantity },
        total = total,
        currency = reservation.currency.name,
        createdAt = createdAt,
        ticketsPending = ticketsPending,
        ticketIds = ticketIds,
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
        pollJob?.cancel()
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
