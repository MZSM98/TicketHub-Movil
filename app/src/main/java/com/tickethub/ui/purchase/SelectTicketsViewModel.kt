package com.tickethub.ui.purchase

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.ReservationRequestItem
import com.tickethub.domain.model.Seat
import com.tickethub.domain.model.SeatRow
import com.tickethub.domain.model.SeatStatus
import com.tickethub.domain.model.ZoneAvailability
import com.tickethub.domain.model.ZoneType
import com.tickethub.domain.repository.EventRepository
import com.tickethub.domain.repository.ReservationRepository
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.toLoadError
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** `MAX_TICKETS_PER_RESERVATION` default in inventory.yaml. */
const val MAX_TICKETS = 10

data class SelectTicketsUiState(
    val zones: LoadState<List<ZoneAvailability>> = LoadState.Loading,
    val zoneId: Long? = null,
    val quantity: Int = 1,
    val submitting: Boolean = false,
    val error: UiText? = null,
    /** Set on 409 ACTIVE_RESERVATION_EXISTS: the buyer may resume it or cancel it and reserve again. */
    val activeReservationId: Long? = null,
    /** Set when a reservation is ready to pay (new or resumed); the screen moves to checkout. */
    val reservedId: Long? = null,
    /** NUMBERED seats that are not together, waiting for the buyer to accept them or change the quantity. */
    val seatsApart: SeatsApart? = null,
) {
    val zone: ZoneAvailability? get() = (zones as? LoadState.Content)?.value?.firstOrNull { it.id == zoneId }
    val maxQuantity: Int get() = minOf(MAX_TICKETS, zone?.available ?: 0)
    val canReserve: Boolean get() = zone != null && quantity in 1..maxQuantity && !submitting && seatsApart == null
}

data class SeatsApart(val quantity: Int, val items: List<ReservationRequestItem>)

/**
 * One zone and a quantity per reservation. NUMBERED zones take seats from the seat map
 * (`GET /zones/{id}/seats`, see [pickSeats]) and ask first when they are not together; GENERAL zones
 * send `{ zoneId, quantity }`.
 */
class SelectTicketsViewModel(
    private val eventId: Long,
    private val events: EventRepository,
    private val reservations: ReservationRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf(SelectTicketsUiState())
        private set

    init {
        loadZones()
    }

    fun onRetryZones() = loadZones()

    fun onZoneSelected(zoneId: Long) {
        state = state.copy(zoneId = zoneId, quantity = 1, error = null)
    }

    fun onQuantityChange(quantity: Int) {
        state = state.copy(quantity = quantity.coerceIn(1, maxOf(1, state.maxQuantity)), error = null)
    }

    fun onReserve() {
        val zone = state.zone ?: return
        if (!state.canReserve) return
        val quantity = state.quantity
        state = state.copy(submitting = true, error = null, activeReservationId = null)
        viewModelScope.launch(context) {
            reserve {
                when (zone.type) {
                    ZoneType.GENERAL -> listOf(ReservationRequestItem.GeneralPlaces(zone.id, quantity))
                    ZoneType.NUMBERED -> {
                        val pick = pickSeats(events.getSeatMap(zone.id).rows, quantity)
                        // The seat map is newer than the availability counts: not enough free seats left.
                        if (pick.seats.size < quantity) throw ApiException(null, "SEAT_UNAVAILABLE", "Asiento ya no disponible")
                        val items = pick.seats.map { ReservationRequestItem.NumberedSeat(it.id) }
                        if (!pick.together) {
                            state = state.copy(submitting = false, seatsApart = SeatsApart(quantity, items))
                            return@reserve null
                        }
                        items
                    }
                }
            }
        }
    }

    /** "Continuar": reserve the seats that are not together. */
    fun onAcceptSeatsApart() {
        val apart = state.seatsApart ?: return
        state = state.copy(seatsApart = null, submitting = true, error = null)
        viewModelScope.launch(context) { reserve { apart.items } }
    }

    /** "Elegir otra cantidad": back to the selection, nothing reserved. */
    fun onDismissSeatsApart() {
        state = state.copy(seatsApart = null)
    }

    /** [items] returns null when it already stopped (the buyer has to decide first). */
    private suspend fun reserve(items: suspend () -> List<ReservationRequestItem>?) {
        state = try {
            val request = items() ?: return
            val reservation = reservations.createReservation(eventId, request)
            state.copy(submitting = false, reservedId = reservation.id)
        } catch (e: ApiException) {
            if (e.code == "SEAT_UNAVAILABLE" || e.code == "ZONE_CAPACITY_EXCEEDED") loadZones()
            state.copy(submitting = false, error = e.toPurchaseText(), activeReservationId = e.activeReservationId())
        } catch (e: IOException) {
            state.copy(submitting = false, error = e.toPurchaseText())
        }
    }

    /** Continue with the reservation the server already holds for this buyer. */
    fun onResumeActive() {
        val id = state.activeReservationId ?: return
        state = state.copy(activeReservationId = null, error = null, reservedId = id)
    }

    /** Cancel the reservation the server holds, then reserve the current selection. */
    fun onCancelActiveAndReserve() {
        val id = state.activeReservationId ?: return
        state = state.copy(submitting = true, activeReservationId = null, error = null)
        viewModelScope.launch(context) {
            try {
                reservations.cancelReservation(id)
            } catch (e: ApiException) {
                // RESERVATION_EXPIRED: it is already gone, so reserving can go on.
                if (e.code != "RESERVATION_EXPIRED") {
                    state = state.copy(submitting = false, error = e.toPurchaseText())
                    return@launch
                }
            } catch (e: IOException) {
                state = state.copy(submitting = false, error = e.toPurchaseText())
                return@launch
            }
            state = state.copy(submitting = false)
            onReserve()
        }
    }

    /** The screen calls this once it has moved to checkout. */
    fun onReservedHandled() {
        state = state.copy(reservedId = null)
    }

    private fun loadZones() {
        state = state.copy(zones = LoadState.Loading)
        viewModelScope.launch(context) {
            val zones = try {
                val zones = events.getAvailability(eventId).zones.filter { !it.soldOut && it.available > 0 }
                if (zones.isEmpty()) LoadState.Empty else LoadState.Content(zones)
            } catch (e: ApiException) {
                e.toLoadError()
            } catch (e: IOException) {
                e.toLoadError()
            }
            val keep = (zones as? LoadState.Content)?.value?.any { it.id == state.zoneId } == true
            state = state.copy(zones = zones, zoneId = if (keep) state.zoneId else null)
            // Fewer places may be left now; keep the quantity valid (and any error on screen).
            state = state.copy(quantity = if (keep) state.quantity.coerceIn(1, maxOf(1, state.maxQuantity)) else 1)
        }
    }
}

private fun ApiException.activeReservationId(): Long? =
    if (code == "ACTIVE_RESERVATION_EXISTS") detailLong("reservationId") else null

data class SeatPick(val seats: List<Seat>, val together: Boolean)

/**
 * [quantity] AVAILABLE seats, as close together as possible (seatNumber runs 1..seatCount with no
 * gaps or aisles; rows come in creation order):
 * 1. One row: among rows with at least [quantity] free seats, the window of [quantity] free seats with
 *    the smallest distance between first and last number (first row, then lowest number, on ties).
 *    A distance of quantity - 1 means they are together.
 * 2. No row has enough: the shortest run of consecutive rows whose free seats add up to [quantity]
 *    (the first one on ties), filled in row order; the last row gives its closest free seats.
 * 3. Fewer free seats than [quantity] in the whole zone: fewer seats (the caller says SEAT_UNAVAILABLE).
 */
internal fun pickSeats(rows: List<SeatRow>, quantity: Int): SeatPick {
    val free = rows.map { row -> row.seats.filter { it.status == SeatStatus.AVAILABLE }.sortedBy { it.seatNumber } }
    free.mapNotNull { closest(it, quantity) }.minByOrNull { span(it) }?.let { return SeatPick(it, together = span(it) == quantity - 1) }

    var best: IntRange? = null
    for (first in free.indices) {
        var count = 0
        for (last in first until free.size) {
            count += free[last].size
            if (count >= quantity) {
                if (best == null || last - first < best.last - best.first) best = first..last
                break
            }
        }
    }
    val run = best ?: return SeatPick(free.flatten(), together = false)
    val before = (run.first until run.last).flatMap { free[it] }
    return SeatPick(before + closest(free[run.last], quantity - before.size)!!, together = false)
}

/** The window of [count] seats from the sorted free [seats] with the smallest span; the lowest on ties. */
private fun closest(seats: List<Seat>, count: Int): List<Seat>? =
    seats.windowed(count).minByOrNull { span(it) }

private fun span(seats: List<Seat>) = seats.last().seatNumber - seats.first().seatNumber
