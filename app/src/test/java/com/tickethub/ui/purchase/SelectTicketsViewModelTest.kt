package com.tickethub.ui.purchase

import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Currency
import com.tickethub.domain.model.EventAvailability
import com.tickethub.domain.model.ReservationRequestItem.GeneralPlaces
import com.tickethub.domain.model.ReservationRequestItem.NumberedSeat
import com.tickethub.domain.model.Seat
import com.tickethub.domain.model.SeatMap
import com.tickethub.domain.model.SeatRow
import com.tickethub.domain.model.SeatStatus
import com.tickethub.domain.model.ZoneAvailability
import com.tickethub.domain.model.ZoneType
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.events.FakeEventRepository
import java.io.IOException
import java.math.BigDecimal
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectTicketsViewModelTest {
    private val vip = ZoneAvailability(31, "VIP", ZoneType.NUMBERED, BigDecimal("2500.00"), Currency.MXN, 100, 3, false)
    private val general = ZoneAvailability(32, "General", ZoneType.GENERAL, BigDecimal("900.00"), Currency.MXN, 2000, 500, false)
    private val soldOut = general.copy(id = 33, available = 0, soldOut = true)
    private val events = FakeEventRepository().apply { availability = { EventAvailability(12, false, listOf(vip, general, soldOut)) } }
    private val reservations = FakeReservationRepository()
    private fun viewModel() = SelectTicketsViewModel(12, events, reservations, Dispatchers.Unconfined, Dispatchers.Unconfined)

    @Test
    fun `general zone reserves zoneId and quantity`() {
        val vm = viewModel()
        vm.onZoneSelected(32)
        vm.onQuantityChange(3)
        vm.onReserve()
        assertEquals(listOf(GeneralPlaces(32, 3)), reservations.created.single())
        assertEquals(5001L, vm.state.reservedId)
    }

    @Test
    fun `sold out zones are not offered`() {
        val zones = (viewModel().state.zones as com.tickethub.ui.events.LoadState.Content).value
        assertEquals(listOf(vip, general), zones)
    }

    @Test
    fun `quantity stays within 10 and within availability`() {
        val vm = viewModel()
        vm.onZoneSelected(32)
        vm.onQuantityChange(50)
        assertEquals(10, vm.state.quantity)
        vm.onZoneSelected(31)
        vm.onQuantityChange(50)
        assertEquals(3, vm.state.quantity)
    }

    @Test
    fun `numbered zone reserves the first free seats`() {
        events.seatMap = {
            SeatMap(31, 12, "VIP", BigDecimal("2500.00"), Currency.MXN, listOf(
                SeatRow("A", listOf(Seat(9001, 1, SeatStatus.SOLD), Seat(9002, 2, SeatStatus.AVAILABLE), Seat(9003, 3, SeatStatus.AVAILABLE))),
            ))
        }
        val vm = viewModel()
        vm.onZoneSelected(31)
        vm.onQuantityChange(2)
        vm.onReserve()
        assertEquals(listOf(NumberedSeat(9002), NumberedSeat(9003)), reservations.created.single())
    }

    private fun seatsApart() {
        // Free 2 and 4 in one row: no 2 together.
        events.seatMap = {
            SeatMap(31, 12, "VIP", BigDecimal("2500.00"), Currency.MXN, listOf(
                SeatRow("A", listOf(Seat(9001, 1, SeatStatus.SOLD), Seat(9002, 2, SeatStatus.AVAILABLE), Seat(9003, 3, SeatStatus.SOLD), Seat(9004, 4, SeatStatus.AVAILABLE))),
            ))
        }
    }

    private fun askedApart(): SelectTicketsViewModel {
        seatsApart()
        return viewModel().apply { onZoneSelected(31); onQuantityChange(2); onReserve() }
    }

    @Test
    fun `seats not together ask first and do not reserve`() {
        val vm = askedApart()
        assertEquals(SeatsApart(31, 2, listOf(NumberedSeat(9002), NumberedSeat(9004))), vm.state.seatsApart)
        assertTrue(reservations.created.isEmpty())
        assertFalse(vm.state.submitting)
        assertFalse(vm.state.canReserve)
    }

    @Test
    fun `Continuar reserves the seats apart`() {
        val vm = askedApart()
        vm.onAcceptSeatsApart()
        assertEquals(listOf(NumberedSeat(9002), NumberedSeat(9004)), reservations.created.single())
        assertNull(vm.state.seatsApart)
        assertEquals(5001L, vm.state.reservedId)
        assertFalse(vm.state.seatsChanged)
    }

    @Test
    fun `Elegir otra cantidad closes without reserving`() {
        val vm = askedApart()
        vm.onDismissSeatsApart()
        assertNull(vm.state.seatsApart)
        assertTrue(reservations.created.isEmpty())
        assertTrue(vm.state.canReserve)
        vm.onQuantityChange(1)
        assertEquals(1, vm.state.quantity)
    }

    private val taken = ApiException(409, "SEAT_UNAVAILABLE", "Asiento ya no disponible")

    private fun map(vararg free: Int) = SeatMap(31, 12, "VIP", BigDecimal("2500.00"), Currency.MXN, listOf(
        SeatRow("A", (1..5).map { Seat(9000L + it, it, if (it in free) SeatStatus.AVAILABLE else SeatStatus.SOLD) }),
    ))

    @Test
    fun `a seat taken after Continuar picks again and reserves seats now together`() {
        val vm = askedApart()
        events.seatMap = { map(4, 5) }
        var calls = 0
        reservations.create = { if (calls++ == 0) throw taken else reservation() }
        vm.onAcceptSeatsApart()
        assertEquals(listOf(NumberedSeat(9004), NumberedSeat(9005)), reservations.created.last())
        assertEquals(2, reservations.created.size)
        assertEquals(5001L, vm.state.reservedId)
        assertTrue(vm.state.seatsChanged)
        vm.onReservedHandled()
        assertFalse(vm.state.seatsChanged)
    }

    @Test
    fun `a seat taken after Continuar asks again when the new seats are apart`() {
        val vm = askedApart()
        events.seatMap = { map(1, 5) }
        reservations.create = { throw taken }
        vm.onAcceptSeatsApart()
        assertEquals(1, reservations.created.size)
        assertEquals(SeatsApart(31, 2, listOf(NumberedSeat(9001), NumberedSeat(9005)), retried = true), vm.state.seatsApart)
        assertNull(vm.state.error)
        // Accepting again does not retry by itself any more.
        vm.onAcceptSeatsApart()
        assertEquals(2, reservations.created.size)
        assertEquals(UiText.Res(R.string.error_seat_unavailable), vm.state.error)
    }

    @Test
    fun `a second SEAT_UNAVAILABLE shows the error without more retries`() {
        val vm = askedApart()
        events.seatMap = { map(4, 5) }
        reservations.create = { throw taken }
        vm.onAcceptSeatsApart()
        assertEquals(2, reservations.created.size)
        assertEquals(UiText.Res(R.string.error_seat_unavailable), vm.state.error)
        assertNull(vm.state.seatsApart)
        assertFalse(vm.state.submitting)
    }

    @Test
    fun `active reservation can be resumed`() {
        reservations.create = { throw ApiException(409, "ACTIVE_RESERVATION_EXISTS", "x", mapOf("reservationId" to 4990L)) }
        val vm = viewModel()
        vm.onZoneSelected(32)
        vm.onReserve()
        assertEquals(4990L, vm.state.activeReservationId)
        vm.onResumeActive()
        assertEquals(4990L, vm.state.reservedId)
        assertNull(vm.state.activeReservationId)
    }

    @Test
    fun `active reservation can be cancelled and the new one created`() {
        var first = true
        reservations.create = {
            if (first) { first = false; throw ApiException(409, "ACTIVE_RESERVATION_EXISTS", "x", mapOf("reservationId" to 4990L)) }
            reservation(id = 5002)
        }
        val vm = viewModel()
        vm.onZoneSelected(32)
        vm.onReserve()
        vm.onCancelActiveAndReserve()
        assertEquals(listOf(4990L), reservations.cancelled)
        assertEquals(5002L, vm.state.reservedId)
    }

    @Test
    fun `capacity exceeded shows why and reloads availability`() {
        var loads = 0
        events.availability = { loads++; EventAvailability(12, false, listOf(general)) }
        reservations.create = { throw ApiException(409, "ZONE_CAPACITY_EXCEEDED", "x", mapOf("zoneId" to 32L, "available" to 1L)) }
        val vm = viewModel()
        vm.onZoneSelected(32)
        vm.onReserve()
        assertEquals(UiText.Res(R.string.error_zone_capacity), vm.state.error)
        assertEquals(2, loads)
        assertFalse(vm.state.submitting)
    }

    @Test
    fun `other reservation errors get their text`() {
        val vm = viewModel()
        vm.onZoneSelected(32)
        for ((error, text) in listOf(
            ApiException(400, "TOO_MANY_TICKETS", "x") to R.string.error_too_many_tickets,
            ApiException(410, "EVENT_NOT_AVAILABLE", "x") to R.string.error_event_unavailable,
            ApiException(503, "SERVICE_UNAVAILABLE", "x") to R.string.error_service_unavailable,
        )) {
            reservations.create = { throw error }
            vm.onReserve()
            assertEquals(UiText.Res(text), vm.state.error)
        }
        reservations.create = { throw IOException() }
        vm.onReserve()
        assertEquals(UiText.Res(R.string.error_network), vm.state.error)
    }

    /** Holds dispatched work until [runAll], so a test can act while seats are being picked. */
    private class QueueDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks += block
        }
        fun runAll() {
            while (tasks.isNotEmpty()) tasks.removeFirst().run()
        }
    }

    @Test
    fun `zone and quantity are locked while seats are being picked`() {
        events.seatMap = {
            SeatMap(31, 12, "VIP", BigDecimal("2500.00"), Currency.MXN, listOf(
                SeatRow("A", listOf(Seat(9001, 1, SeatStatus.AVAILABLE), Seat(9002, 2, SeatStatus.AVAILABLE), Seat(9003, 3, SeatStatus.AVAILABLE))),
            ))
        }
        val compute = QueueDispatcher()
        val vm = SelectTicketsViewModel(12, events, reservations, Dispatchers.Unconfined, compute)
        vm.onZoneSelected(31)
        vm.onQuantityChange(2)
        vm.onReserve()
        assertTrue(vm.state.submitting)
        assertTrue(reservations.created.isEmpty())
        vm.onZoneSelected(32)
        vm.onQuantityChange(3)
        assertEquals(31L, vm.state.zoneId)
        assertEquals(2, vm.state.quantity)
        compute.runAll()
        assertEquals(listOf(NumberedSeat(9001), NumberedSeat(9002)), reservations.created.single())
        assertEquals(31L, vm.state.zoneId)
        assertEquals(2, vm.state.quantity)
    }

    @Test
    fun `the retry after Continuar uses the zone from the notice`() {
        val vm = askedApart()
        val asked = mutableListOf<Long>()
        events.seatMap = { asked += it; map(4, 5) }
        var calls = 0
        reservations.create = { if (calls++ == 0) throw taken else reservation() }
        vm.onZoneSelected(32)
        vm.onAcceptSeatsApart()
        assertEquals(listOf(31L), asked)
        assertEquals(listOf(NumberedSeat(9004), NumberedSeat(9005)), reservations.created.last())
        assertEquals(5001L, vm.state.reservedId)
    }
}
