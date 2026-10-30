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
import kotlinx.coroutines.withContext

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
    /** The automatic retry after SEAT_UNAVAILABLE reserved other seats (together) without asking. */
    val seatsChanged: Boolean = false,
    /** NUMBERED seats that are not together, waiting for the buyer to accept them or change the quantity. */
    val seatsApart: SeatsApart? = null,
) {
    val zone: ZoneAvailability? get() = (zones as? LoadState.Content)?.value?.firstOrNull { it.id == zoneId }
    val maxQuantity: Int get() = minOf(MAX_TICKETS, zone?.available ?: 0)
    val canReserve: Boolean get() = zone != null && quantity in 1..maxQuantity && !submitting && seatsApart == null
}

/**
 * [zoneId] and [quantity]: the selection these seats were picked for (the retry uses them).
 * [retried]: these seats already come from the one automatic retry after SEAT_UNAVAILABLE.
 */
data class SeatsApart(val zoneId: Long, val quantity: Int, val items: List<ReservationRequestItem>, val retried: Boolean = false)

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
    /** Where [pickSeats] runs: a large seat map takes long enough to block the main thread. */
    private val compute: CoroutineContext = Dispatchers.Default,
) : ViewModel() {
    var state by mutableStateOf(SelectTicketsUiState())
        private set

    init {
        loadZones()
    }

    fun onRetryZones() = loadZones()

    /** Zone and quantity are locked while a reservation is in progress (seats already being picked). */
    fun onZoneSelected(zoneId: Long) {
        if (state.submitting) return
        state = state.copy(zoneId = zoneId, quantity = 1, error = null)
    }

    fun onQuantityChange(quantity: Int) {
        if (state.submitting) return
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
        val zone = (state.zones as? LoadState.Content)?.value?.firstOrNull { it.id == apart.zoneId }
        state = state.copy(seatsApart = null, submitting = true, error = null)
        val retry: (suspend () -> List<ReservationRequestItem>?)? =
            if (zone != null && !apart.retried) ({ pickNumbered(zone, apart.quantity, retried = true) }) else null
        viewModelScope.launch(context) { reserve(retry) { apart.items } }
    }

    /** Seats from `GET /zones/{id}/seats`; null after asking the buyer about seats apart. */
    private suspend fun pickNumbered(zone: ZoneAvailability, quantity: Int, retried: Boolean): List<ReservationRequestItem>? {
        val rows = events.getSeatMap(zone.id).rows
        val pick = withContext(compute) { pickSeats(rows, quantity) }
        // The seat map is newer than the availability counts: not enough free seats left.
        if (pick.seats.size < quantity) throw ApiException(null, "SEAT_UNAVAILABLE", "Asiento ya no disponible")
        val items = pick.seats.map { ReservationRequestItem.NumberedSeat(it.id) }
        if (pick.together) return items
        state = state.copy(submitting = false, seatsApart = SeatsApart(zone.id, quantity, items, retried))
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
        changed: Boolean = false,
        items: suspend () -> List<ReservationRequestItem>?,
    ) {
        val error = try {
            val request = items() ?: return
            val reservation = reservations.createReservation(eventId, request)
            state = state.copy(submitting = false, reservedId = reservation.id, seatsChanged = changed)
            return
        } catch (e: ApiException) {
            e
        } catch (e: IOException) {
            state = state.copy(submitting = false, error = e.toPurchaseText())
            return
        }
        if (error.code == "SEAT_UNAVAILABLE" && retry != null) return reserve(retry = null, changed = true, items = retry)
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
        state = state.copy(reservedId = null, seatsChanged = false)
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
 * A candidate is one row or a run of consecutive rows (at most [quantity]), each giving at least one
 * seat. The best one has, in this order: fewer blocks of contiguous seats, fewer rows, rows better
 * lined up (sum of |center(row i) - center(row i + 1)|, a row's center being the middle of its first
 * and last chosen seat), smaller spread (last - first chosen seat, summed over rows), then the first
 * row in API order, then more seats in the front row (API order), row by row, and finally the lowest
 * center of each row from the front. One block in one row is `together`.
 *
 * Exact per run of rows: [rowOptions] gives each row's cheapest way (blocks, spread) to give k seats
 * around each center, and a dynamic program over the rows adds them, with the alignment as an L1
 * distance transform between centers. Cost: R rows, S seats, N = quantity: R * S^3 for the options and
 * R * N * N * N * S for the runs, a few milliseconds for 50 rows of 30 seats and N = 10.
 *
 * Fallback: if no run of consecutive rows can give [quantity] seats (rows with no free seat in
 * between), the first [quantity] free seats, apart. Fewer free seats than [quantity] in the zone: all
 * of them (the caller says SEAT_UNAVAILABLE).
 */
internal fun pickSeats(rows: List<SeatRow>, quantity: Int): SeatPick {
    val free = rows.map { row -> row.seats.filter { it.status == SeatStatus.AVAILABLE }.sortedBy { it.seatNumber } }
    val all = free.flatten()
    if (all.size < quantity) return SeatPick(all, together = false)
    val score = Score(quantity, maxSeat = all.maxOf { it.seatNumber })
    val options = free.map { rowOptions(it, quantity, score) }

    var bestEnd = -1
    var bestRows = 0
    var bestKey: List<Long>? = null
    for (end in rows.indices) {
        runLayers(options, end, quantity, score).forEachIndexed { index, layer ->
            val c = layer.best(quantity)
            val value = layer.main[quantity][c]
            if (value >= INF) return@forEachIndexed
            val key = listOf(
                score.blocks(value), index + 1L, score.alignment(value), score.spread(value), end - index.toLong(), layer.tie[quantity][c],
            )
            if (bestKey == null || compareKeys(key, bestKey!!) < 0) {
                bestKey = key
                bestEnd = end
                bestRows = index + 1
            }
        }
    }
    if (bestKey == null) return SeatPick(all.take(quantity), together = false)
    // From the front row back to the end row; on ties, the lowest center of each row in turn.
    val layers = runLayers(options, bestEnd, quantity, score)
    val seats = mutableListOf<Seat>()
    var used = quantity
    var j = bestRows - 1
    var center = layers[j].best(used)
    while (true) {
        val row = options[bestEnd - j]
        if (j == 0) {
            seats += row.seats(used, center)
            break
        }
        val value = layers[j].main[used][center]
        val tie = layers[j].tie[used][center]
        val (k, next) = (1 until used).firstNotNullOf { k ->
            val own = row.cost[k][center]
            if (own >= INF) return@firstNotNullOf null
            val prev = layers[j - 1]
            prev.main[used - k].indices.firstOrNull { p ->
                prev.main[used - k][p] < INF &&
                    prev.main[used - k][p] + score.alignWeight * abs(center - p) + own == value &&
                    prev.tie[used - k][p] + score.frontCost(k, j) == tie
            }?.let { k to it }
        }
        seats += row.seats(k, center)
        used -= k
        center = next
        j--
    }
    return SeatPick(seats, together = bestKey!![0] == 1L)
}

private const val INF = Long.MAX_VALUE / 4

private fun compareKeys(a: List<Long>, b: List<Long>): Int =
    a.indices.firstOrNull { a[it] != b[it] }?.let { a[it].compareTo(b[it]) } ?: 0

/**
 * A run's score is a pair compared in order: `main` packs (blocks, alignment, spread), each part
 * below the next weight; `tie` (front) breaks ties: more seats in the front row (first in API order),
 * then the next one. For layer d (rows from the end row of the run), a row giving k seats adds
 * (quantity - k) * (quantity + 1)^d to `tie`. Both stay far below Long.MAX_VALUE for any row length
 * the contract allows (main is about quantity^3 * maxSeat^2, tie below (quantity + 1)^quantity).
 */
private class Score(private val quantity: Int, maxSeat: Int) {
    val centers = 2 * maxSeat + 1
    private val base = quantity + 1L
    val alignWeight = quantity.toLong() * maxSeat + 1
    val blockWeight = alignWeight * (quantity.toLong() * centers + 1)

    fun blocks(v: Long) = v / blockWeight
    fun alignment(v: Long) = v % blockWeight / alignWeight
    fun spread(v: Long) = v % alignWeight
    fun frontCost(k: Int, layer: Int): Long = (quantity - k) * (1..layer).fold(1L) { w, _ -> w * base }
}

/** main[used][center] and tie[used][center]: see [Score]; main >= INF means impossible. */
private class Layer(quantity: Int, centers: Int) {
    val main = Array(quantity + 1) { LongArray(centers) { INF } }
    val tie = Array(quantity + 1) { LongArray(centers) }

    fun offer(used: Int, c: Int, m: Long, t: Long) {
        if (m < main[used][c] || (m == main[used][c] && t < tie[used][c])) {
            main[used][c] = m
            tie[used][c] = t
        }
    }

    /** Lowest center with the best (main, tie). */
    fun best(used: Int): Int {
        var b = 0
        for (c in 1 until main[used].size) {
            if (main[used][c] < main[used][b] || (main[used][c] == main[used][b] && tie[used][c] < tie[used][b])) b = c
        }
        return b
    }
}

/**
 * Cheapest way for one row to give k seats with center2 = first + last chosen number: [cost] is
 * blocks * blockWeight + (last - first), INF if impossible; [seats] rebuilds the seats.
 */
private class RowOptions(val free: List<Seat>, quantity: Int, centers: Int) {
    val cost = Array(quantity + 1) { LongArray(centers) { INF } }
    val ends = Array(quantity + 1) { IntArray(centers) }
    val blocks = Array(quantity + 1) { IntArray(centers) }

    fun seats(k: Int, center: Int): List<Seat> {
        val first = ends[k][center]
        val last = center - first
        val pieces = runsOf(free.filter { it.seatNumber in first..last })
        val blocks = blocks[k][center]
        // Both end pieces, then the largest middle ones; each gives one seat, the rest fills in number order.
        val chosen = if (pieces.size == 1) pieces else
            (listOf(pieces.first(), pieces.last()) + pieces.subList(1, pieces.size - 1).sortedByDescending { it.size }.take(blocks - 2))
                .sortedBy { it.first().seatNumber }
        val take = IntArray(chosen.size) { 1 }
        var left = k - chosen.size
        for (i in chosen.indices) {
            val more = minOf(left, chosen[i].size - 1)
            take[i] += more
            left -= more
        }
        // The first piece starts at `first` and the last one ends at `last`.
        return chosen.flatMapIndexed { i, piece -> if (i == chosen.lastIndex && i > 0) piece.takeLast(take[i]) else piece.take(take[i]) }
    }
}

private fun runsOf(seats: List<Seat>): List<List<Seat>> {
    val runs = mutableListOf<MutableList<Seat>>()
    for (seat in seats) {
        val run = runs.lastOrNull()
        if (run != null && seat.seatNumber == run.last().seatNumber + 1) run += seat else runs += mutableListOf(seat)
    }
    return runs
}

private fun rowOptions(free: List<Seat>, quantity: Int, score: Score): RowOptions {
    val options = RowOptions(free, quantity, score.centers)
    val runs = runsOf(free)
    for ((r0, run0) in runs.withIndex()) {
        for ((offset, firstSeat) in run0.withIndex()) {
            val first = firstSeat.seatNumber
            val head = run0.size - offset
            // Last seat in the same run: one block of exactly last - first + 1 seats.
            for (k in 1..minOf(quantity, head)) offer(options, k, 1, first, first + k - 1, score)
            val middles = mutableListOf<Int>()
            for (r in r0 + 1 until runs.size) {
                val sortedMiddles = middles.sortedDescending()
                for ((tailOffset, lastSeat) in runs[r].withIndex()) {
                    val tail = tailOffset + 1
                    var capacity = head + tail
                    var blocks = 2
                    for (k in 2..quantity) {
                        while (capacity < k && blocks - 2 < sortedMiddles.size) capacity += sortedMiddles[blocks++ - 2]
                        if (capacity < k) break
                        offer(options, k, blocks, first, lastSeat.seatNumber, score)
                    }
                }
                middles += runs[r].size
            }
        }
    }
    return options
}

private fun offer(options: RowOptions, k: Int, blocks: Int, first: Int, last: Int, score: Score) {
    val value = blocks * score.blockWeight + (last - first)
    val center = first + last
    if (value < options.cost[k][center]) {
        options.cost[k][center] = value
        options.ends[k][center] = first
        options.blocks[k][center] = blocks
    }
}

/**
 * layers[j] at (used, center): best score of rows end-j..end giving `used` seats, row end-j (the front
 * one so far) centered at center.
 */
private fun runLayers(options: List<RowOptions>, end: Int, quantity: Int, score: Score): List<Layer> {
    val layers = mutableListOf<Layer>()
    var layer = Layer(quantity, score.centers)
    for (k in 1..quantity) for (c in 0 until score.centers) {
        val cost = options[end].cost[k][c]
        if (cost < INF) layer.offer(k, c, cost, score.frontCost(k, 0))
    }
    layers += layer
    for (j in 1 until minOf(end + 1, quantity)) {
        val row = options[end - j]
        val next = Layer(quantity, score.centers)
        for (used in 1 until quantity) {
            val near = distanceTransform(layer, used, score.alignWeight)
            for (k in 1..quantity - used) {
                val cost = row.cost[k]
                val front = score.frontCost(k, j)
                for (c in 0 until score.centers) {
                    if (near.main[used][c] < INF && cost[c] < INF) next.offer(used + k, c, near.main[used][c] + cost[c], near.tie[used][c] + front)
                }
            }
        }
        layer = next
        layers += layer
    }
    return layers
}

/** At `used`: out(c) = min over p of (main(p) + weight * |c - p|, tie(p)), compared in order. */
private fun distanceTransform(layer: Layer, used: Int, weight: Long): Layer {
    val out = Layer(used, layer.main[used].size)
    val m = layer.main[used]
    val t = layer.tie[used]
    for (c in m.indices) out.offer(used, c, m[c], t[c])
    val om = out.main[used]
    val ot = out.tie[used]
    for (c in 1 until om.size) if (om[c - 1] < INF) out.offer(used, c, om[c - 1] + weight, ot[c - 1])
    for (c in om.size - 2 downTo 0) if (om[c + 1] < INF) out.offer(used, c, om[c + 1] + weight, ot[c + 1])
    return out
}
