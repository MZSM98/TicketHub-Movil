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
) {
    val zone: ZoneAvailability? get() = (zones as? LoadState.Content)?.value?.firstOrNull { it.id == zoneId }
    val maxQuantity: Int get() = minOf(MAX_TICKETS, zone?.available ?: 0)
    val canReserve: Boolean get() = zone != null && quantity in 1..maxQuantity && !submitting
}

/**
 * One zone and a quantity per reservation. NUMBERED zones take the first free seats of the seat map
 * (`GET /zones/{id}/seats`); GENERAL zones send `{ zoneId, quantity }`.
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
            state = try {
                val reservation = reservations.createReservation(eventId, items(zone, quantity))
                state.copy(submitting = false, reservedId = reservation.id)
            } catch (e: ApiException) {
                if (e.code == "SEAT_UNAVAILABLE" || e.code == "ZONE_CAPACITY_EXCEEDED") loadZones()
                state.copy(submitting = false, error = e.toPurchaseText(), activeReservationId = e.activeReservationId())
            } catch (e: IOException) {
                state.copy(submitting = false, error = e.toPurchaseText())
            }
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

    private suspend fun items(zone: ZoneAvailability, quantity: Int): List<ReservationRequestItem> =
        when (zone.type) {
            ZoneType.GENERAL -> listOf(ReservationRequestItem.GeneralPlaces(zone.id, quantity))
            ZoneType.NUMBERED -> pickSeats(events.getSeatMap(zone.id).rows, quantity)
                .map { ReservationRequestItem.NumberedSeat(it.id) }
                .also { seats ->
                    // The seat map is newer than the availability counts: not enough free seats left.
                    if (seats.size < quantity) throw ApiException(null, "SEAT_UNAVAILABLE", "Asiento ya no disponible")
                }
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

/**
 * [quantity] AVAILABLE seats with contiguous `seatNumber`s in one row: the first such block, rows in
 * the order the API sends them and seats by number. Fewer than [quantity] seats if not enough are free.
 */
internal fun pickSeats(rows: List<SeatRow>, quantity: Int): List<Seat> {
    for (row in rows) {
        var block = emptyList<Seat>()
        for (seat in row.seats.sortedBy { it.seatNumber }) {
            block = when {
                seat.status != SeatStatus.AVAILABLE -> emptyList()
                block.isNotEmpty() && seat.seatNumber == block.last().seatNumber + 1 -> block + seat
                else -> listOf(seat)
            }
            if (block.size == quantity) return block
        }
    }
    // TODO: no block together; the rule for this case is pending the user's approval. For now, as before.
    return rows.flatMap { it.seats }.filter { it.status == SeatStatus.AVAILABLE }.take(quantity)
}
