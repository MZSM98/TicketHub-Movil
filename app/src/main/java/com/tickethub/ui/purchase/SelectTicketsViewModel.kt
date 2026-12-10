package com.tickethub.ui.purchase

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.ReservationRequestItem
import com.tickethub.domain.model.Seat
import com.tickethub.domain.model.SeatMap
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** `MAX_TICKETS_PER_RESERVATION` default in inventory.yaml. */
const val MAX_TICKETS = 10

data class SelectTicketsUiState(
    val zones: LoadState<List<ZoneAvailability>> = LoadState.Loading,
    val zoneId: Long? = null,
    val quantity: Int = 1,
    val seatMap: LoadState<SeatMap>? = null,
    val selectedSeatIds: Set<Long> = emptySet(),
    val submitting: Boolean = false,
    val error: UiText? = null,
    /** Set on 409 ACTIVE_RESERVATION_EXISTS: the buyer may resume it or cancel it and reserve again. */
    val activeReservationId: Long? = null,
    /** Set when a reservation is ready to pay (new or resumed); the screen moves to checkout. */
    val reservedId: Long? = null,
) {
    val zone: ZoneAvailability? get() = (zones as? LoadState.Content)?.value?.firstOrNull { it.id == zoneId }
    val maxQuantity: Int get() = minOf(MAX_TICKETS, zone?.available ?: 0)
    val canReserve: Boolean
        get() {
            val z = zone ?: return false
            if (submitting) return false
            return when (z.type) {
                ZoneType.GENERAL -> quantity in 1..maxQuantity
                ZoneType.NUMBERED -> seatMap is LoadState.Content && selectedSeatIds.size in 1..MAX_TICKETS
            }
        }
}

/**
 * Zone & ticket selection. GENERAL zones pick a quantity; NUMBERED zones load the interactive seat
 * map (`GET /zones/{id}/seats`) so the buyer selects their exact seats.
 */
class SelectTicketsViewModel(
    private val eventId: Long,
    private val events: EventRepository,
    private val reservations: ReservationRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
    @Suppress("unused")
    private val compute: CoroutineContext = Dispatchers.Default,
) : ViewModel() {
    var state by mutableStateOf(SelectTicketsUiState())
        private set

    private var seatMapJob: Job? = null

    init {
        loadZones()
    }

    fun onRetryZones() = loadZones()

    fun onRetrySeatMap() {
        val z = state.zone ?: return
        if (z.type == ZoneType.NUMBERED) loadSeatMap(z.id)
    }

    fun onForeground() {
        if (state.submitting) return
        loadZones(silent = state.zones is LoadState.Content)
        val z = state.zone
        if (z != null && z.type == ZoneType.NUMBERED) {
            loadSeatMap(z.id)
        }
    }

    fun onZoneSelected(zoneId: Long) {
        if (state.submitting) return
        val selected = (state.zones as? LoadState.Content)?.value?.firstOrNull { it.id == zoneId }
        seatMapJob?.cancel()
        state = state.copy(
            zoneId = zoneId,
            quantity = 1,
            selectedSeatIds = emptySet(),
            seatMap = if (selected?.type == ZoneType.NUMBERED) LoadState.Loading else null,
            error = null,
        )
        if (selected?.type == ZoneType.NUMBERED) {
            loadSeatMap(zoneId)
        }
    }

    fun onQuantityChange(quantity: Int) {
        if (state.submitting) return
        state = state.copy(quantity = quantity.coerceIn(1, maxOf(1, state.maxQuantity)), error = null)
    }

    fun onSeatToggled(seat: Seat) {
        if (state.submitting || seat.status != SeatStatus.AVAILABLE) return
        val current = state.selectedSeatIds
        if (seat.id in current) {
            state = state.copy(selectedSeatIds = current - seat.id, error = null)
        } else if (current.size >= MAX_TICKETS) {
            state = state.copy(error = UiText.Res(R.string.error_too_many_tickets))
        } else {
            state = state.copy(selectedSeatIds = current + seat.id, error = null)
        }
    }

    fun selectedSeatLabels(): List<String> {
        val map = (state.seatMap as? LoadState.Content)?.value ?: return emptyList()
        val chosen = state.selectedSeatIds
        return map.rows.flatMap { row ->
            row.seats
                .filter { it.id in chosen }
                .sortedBy { it.seatNumber }
                .map { "${row.rowLabel}-${it.seatNumber}" }
        }
    }

    fun onReserve() {
        val zone = state.zone ?: return
        if (!state.canReserve) return
        val items = when (zone.type) {
            ZoneType.GENERAL -> listOf(ReservationRequestItem.GeneralPlaces(zone.id, state.quantity))
            ZoneType.NUMBERED -> orderedSelectedSeatIds().map { ReservationRequestItem.NumberedSeat(it) }
        }
        state = state.copy(submitting = true, error = null, activeReservationId = null)
        viewModelScope.launch(context) {
            reserve(zone, items)
        }
    }

    private fun orderedSelectedSeatIds(): List<Long> {
        val map = (state.seatMap as? LoadState.Content)?.value
        val chosen = state.selectedSeatIds
        if (map == null) return chosen.toList()
        return map.rows.flatMap { row ->
            row.seats.filter { it.id in chosen }.sortedBy { it.seatNumber }.map { it.id }
        }
    }

    private suspend fun reserve(zone: ZoneAvailability, items: List<ReservationRequestItem>) {
        val error = try {
            val reservation = reservations.createReservation(eventId, items)
            state = state.copy(submitting = false, reservedId = reservation.id)
            return
        } catch (e: ApiException) {
            e
        } catch (e: IOException) {
            state = state.copy(submitting = false, error = e.toPurchaseText())
            return
        }
        if (error.code == "SEAT_UNAVAILABLE" || error.code == "ZONE_CAPACITY_EXCEEDED") {
            loadZones(silent = true)
            if (zone.type == ZoneType.NUMBERED) {
                loadSeatMap(zone.id)
            }
        }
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

    private fun loadZones(silent: Boolean = false) {
        if (!silent) state = state.copy(zones = LoadState.Loading)
        viewModelScope.launch(context) {
            val zones = try {
                val list = events.getAvailability(eventId).zones.filter { !it.soldOut && it.available > 0 }
                if (list.isEmpty()) LoadState.Empty else LoadState.Content(list)
            } catch (e: ApiException) {
                if (silent && state.zones is LoadState.Content) return@launch
                e.toLoadError()
            } catch (e: IOException) {
                if (silent && state.zones is LoadState.Content) return@launch
                e.toLoadError()
            }
            val keep = (zones as? LoadState.Content)?.value?.any { it.id == state.zoneId } == true
            state = state.copy(
                zones = zones,
                zoneId = if (keep) state.zoneId else null,
                seatMap = if (keep) state.seatMap else null,
                selectedSeatIds = if (keep) state.selectedSeatIds else emptySet(),
            )
            state = state.copy(quantity = if (keep) state.quantity.coerceIn(1, maxOf(1, state.maxQuantity)) else 1)
        }
    }

    private fun loadSeatMap(zoneId: Long) {
        seatMapJob?.cancel()
        state = state.copy(seatMap = LoadState.Loading)
        seatMapJob = viewModelScope.launch(context) {
            val loaded = try {
                val map = events.getSeatMap(zoneId)
                val hasAnyAvailable = map.rows.any { row -> row.seats.any { it.status == SeatStatus.AVAILABLE } }
                if (map.rows.isEmpty() || !hasAnyAvailable) LoadState.Empty else LoadState.Content(map)
            } catch (e: ApiException) {
                e.toLoadError()
            } catch (e: IOException) {
                e.toLoadError()
            }
            if (state.zoneId != zoneId) return@launch
            val validIds = (loaded as? LoadState.Content)?.value?.rows
                ?.flatMap { it.seats }
                ?.filter { it.status == SeatStatus.AVAILABLE }
                ?.map { it.id }
                ?.toSet()
                ?: emptySet()
            state = state.copy(
                seatMap = loaded,
                selectedSeatIds = state.selectedSeatIds.intersect(validIds),
            )
        }
    }
}

private fun ApiException.activeReservationId(): Long? =
    if (code == "ACTIVE_RESERVATION_EXISTS") detailLong("reservationId") else null

data class SeatPick(val seats: List<Seat>, val together: Boolean)

/**
 * [quantity] AVAILABLE seats, as close together as possible. Retained as a utility helper.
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
            if (bestKey == null || compareKeys(key, bestKey) < 0) {
                bestKey = key
                bestEnd = end
                bestRows = index + 1
            }
        }
    }
    if (bestKey == null) return SeatPick(all.take(quantity), together = false)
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
    return SeatPick(seats, together = bestKey[0] == 1L)
}

private const val INF = Long.MAX_VALUE / 4

private fun compareKeys(a: List<Long>, b: List<Long>): Int =
    a.indices.firstOrNull { a[it] != b[it] }?.let { a[it].compareTo(b[it]) } ?: 0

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

private class Layer(quantity: Int, centers: Int) {
    val main = Array(quantity + 1) { LongArray(centers) { INF } }
    val tie = Array(quantity + 1) { LongArray(centers) }

    fun offer(used: Int, c: Int, m: Long, t: Long) {
        if (m < main[used][c] || (m == main[used][c] && t < tie[used][c])) {
            main[used][c] = m
            tie[used][c] = t
        }
    }

    fun best(used: Int): Int {
        var b = 0
        for (c in 1 until main[used].size) {
            if (main[used][c] < main[used][b] || (main[used][c] == main[used][b] && tie[used][c] < tie[used][b])) b = c
        }
        return b
    }
}

private class RowOptions(val free: List<Seat>, quantity: Int, centers: Int) {
    val cost = Array(quantity + 1) { LongArray(centers) { INF } }
    val ends = Array(quantity + 1) { IntArray(centers) }
    val blocks = Array(quantity + 1) { IntArray(centers) }

    fun seats(k: Int, center: Int): List<Seat> {
        val first = ends[k][center]
        val last = center - first
        val pieces = runsOf(free.filter { it.seatNumber in first..last })
        val blocks = blocks[k][center]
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
