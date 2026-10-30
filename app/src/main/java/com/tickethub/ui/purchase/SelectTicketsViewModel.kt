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
import kotlin.math.abs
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

/** [retried]: these seats already come from the one automatic retry after SEAT_UNAVAILABLE. */
data class SeatsApart(val quantity: Int, val items: List<ReservationRequestItem>, val retried: Boolean = false)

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
                    ZoneType.NUMBERED -> pickNumbered(zone, quantity, retried = false)
                }
            }
        }
    }

    /**
     * "Continuar": reserve the seats that are not together. If one was taken meanwhile
     * (SEAT_UNAVAILABLE), read the seat map and pick again once: seats together are reserved
     * directly, seats apart ask again; a second SEAT_UNAVAILABLE shows the error.
     */
    fun onAcceptSeatsApart() {
        val apart = state.seatsApart ?: return
        val zone = state.zone
        state = state.copy(seatsApart = null, submitting = true, error = null)
        val retry: (suspend () -> List<ReservationRequestItem>?)? =
            if (zone != null && !apart.retried) ({ pickNumbered(zone, apart.quantity, retried = true) }) else null
        viewModelScope.launch(context) { reserve(retry) { apart.items } }
    }

    /** Seats from `GET /zones/{id}/seats`; null after asking the buyer about seats apart. */
    private suspend fun pickNumbered(zone: ZoneAvailability, quantity: Int, retried: Boolean): List<ReservationRequestItem>? {
        val pick = pickSeats(events.getSeatMap(zone.id).rows, quantity)
        // The seat map is newer than the availability counts: not enough free seats left.
        if (pick.seats.size < quantity) throw ApiException(null, "SEAT_UNAVAILABLE", "Asiento ya no disponible")
        val items = pick.seats.map { ReservationRequestItem.NumberedSeat(it.id) }
        if (pick.together) return items
        state = state.copy(submitting = false, seatsApart = SeatsApart(quantity, items, retried))
        return null
    }

    /** "Elegir otra cantidad": back to the selection, nothing reserved. */
    fun onDismissSeatsApart() {
        state = state.copy(seatsApart = null)
    }

    /**
     * [items] returns null when it already stopped (the buyer has to decide first). On
     * SEAT_UNAVAILABLE, [retry] (if any) gives the items for one more try.
     */
    private suspend fun reserve(
        retry: (suspend () -> List<ReservationRequestItem>?)? = null,
        items: suspend () -> List<ReservationRequestItem>?,
    ) {
        val error = try {
            val request = items() ?: return
            val reservation = reservations.createReservation(eventId, request)
            state = state.copy(submitting = false, reservedId = reservation.id)
            return
        } catch (e: ApiException) {
            e
        } catch (e: IOException) {
            state = state.copy(submitting = false, error = e.toPurchaseText())
            return
        }
        if (error.code == "SEAT_UNAVAILABLE" && retry != null) return reserve(retry = null, items = retry)
        if (error.code == "SEAT_UNAVAILABLE" || error.code == "ZONE_CAPACITY_EXCEEDED") loadZones()
        state = state.copy(submitting = false, error = error.toPurchaseText(), activeReservationId = error.activeReservationId())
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
 * [quantity] AVAILABLE seats, as close together as possible. seatNumber runs 1..seatCount with no
 * gaps or aisles, rows come in creation order and seats by number (confirmed by dev api).
 *
 * Every candidate is one row or a run of consecutive rows (at most [quantity], each giving seats),
 * filled by [fill]. The best candidate has, in this order: fewer blocks of contiguous seats, fewer
 * rows, blocks better lined up across rows (sum of the distances between the centers of adjacent rows), smaller spread inside each row, then the
 * first row and lowest number. One block in one row is `together`.
 * Fewer free seats than [quantity] in the zone: all of them (the caller says SEAT_UNAVAILABLE).
 *
 * Cost: R rows, S seats per row, N = quantity (at most 10): R * N candidates, each O(N * N * S),
 * about a million steps for 50 rows of 30 seats and N = 10.
 */
internal fun pickSeats(rows: List<SeatRow>, quantity: Int): SeatPick {
    val runs = rows.mapIndexed { index, row -> freeRuns(index, row) }
    val free = runs.flatten().flatMap { it.seats }
    if (free.size < quantity) return SeatPick(free, together = false)
    var best: Candidate? = null
    for (first in rows.indices) {
        for (last in first until minOf(rows.size, first + quantity)) {
            val candidate = fill(runs.subList(first, last + 1).flatten(), quantity, rowCount = last - first + 1) ?: continue
            if (best == null || candidate < best) best = candidate
        }
    }
    // Enough free seats, but only across rows with no free seat in between: the first free ones.
    val chosen = best ?: return SeatPick(free.take(quantity), together = false)
    val seats = chosen.blocks.sortedWith(compareBy({ it.row }, { it.seats.first().seatNumber })).flatMap { it.seats }
    return SeatPick(seats, together = chosen.blocks.size == 1)
}

/** Contiguous free seats of one row. */
private class Block(val row: Int, val seats: List<Seat>) {
    /** First + last number: twice the center, kept as an integer. */
    val center2 get() = seats.first().seatNumber + seats.last().seatNumber
}

private class Candidate(val blocks: List<Block>, val rows: Int) : Comparable<Candidate> {
    /** Sum of |center(row i) - center(row i + 1)|, one center per row (its first and last chosen seat). */
    private val misalignment = blocks.groupBy { it.row }.toSortedMap().values
        .map { row -> row.minOf { it.seats.first().seatNumber } + row.maxOf { it.seats.last().seatNumber } }
        .zipWithNext { a, b -> abs(a - b) }.sum()
    private val spread = blocks.groupBy { it.row }.values.sumOf { row ->
        row.maxOf { it.seats.last().seatNumber } - row.minOf { it.seats.first().seatNumber }
    }
    private val firstRow = blocks.minOf { it.row }
    private val firstNumber = blocks.filter { it.row == firstRow }.minOf { it.seats.first().seatNumber }

    override fun compareTo(other: Candidate) = compareValuesBy(
        this, other, { it.blocks.size }, { it.rows }, { it.misalignment }, { it.spread }, { it.firstRow }, { it.firstNumber },
    )
}

private fun freeRuns(index: Int, row: SeatRow): List<Block> {
    val runs = mutableListOf<MutableList<Seat>>()
    for (seat in row.seats.filter { it.status == SeatStatus.AVAILABLE }.sortedBy { it.seatNumber }) {
        val run = runs.lastOrNull()
        if (run != null && seat.seatNumber == run.last().seatNumber + 1) run += seat else runs += mutableListOf(seat)
    }
    return runs.map { Block(index, it) }
}

/**
 * Greedy over the free [runs] of some rows (row order): while no run covers what is missing, take the
 * largest; then the run that covers it. Ties, and where to cut a run that is too long, go to the run
 * closest to the center of the blocks taken so far, then to the first one. Taking the largest runs
 * first gives the fewest blocks. Null if the seats do not reach or a row is left unused (a smaller
 * candidate covers that case).
 */
private fun fill(runs: List<Block>, quantity: Int, rowCount: Int): Candidate? {
    val pool = runs.toMutableList()
    val chosen = mutableListOf<Block>()
    var missing = quantity
    while (missing > 0) {
        if (pool.isEmpty()) return null
        val center = if (chosen.isEmpty()) null else chosen.sumOf { it.center2 }.toDouble() / chosen.size
        fun offset(b: Block) = center?.let { abs(b.center2 - it) } ?: 0.0
        val covering = pool.filter { it.seats.size >= missing }
        val run = if (covering.isNotEmpty()) covering.minBy { offset(it) }
        else pool.maxWith(compareBy<Block> { it.seats.size }.thenByDescending { offset(it) })
        pool.remove(run)
        val take = minOf(missing, run.seats.size)
        val start = (0..run.seats.size - take).minBy { s ->
            center?.let { abs(run.seats[s].seatNumber + run.seats[s + take - 1].seatNumber - it) } ?: s.toDouble()
        }
        chosen += Block(run.row, run.seats.subList(start, start + take))
        missing -= take
    }
    if (chosen.map { it.row }.distinct().size != rowCount) return null
    return Candidate(chosen, rowCount)
}
