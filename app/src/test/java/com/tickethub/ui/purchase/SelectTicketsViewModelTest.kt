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
import com.tickethub.ui.events.LoadState
import java.io.IOException
import java.math.BigDecimal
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
    private val vipRows = listOf(
        SeatRow(
            "A",
            listOf(
                Seat(9001, 1, SeatStatus.SOLD),
                Seat(9002, 2, SeatStatus.AVAILABLE),
                Seat(9003, 3, SeatStatus.RESERVED),
                Seat(9004, 4, SeatStatus.AVAILABLE),
            ),
        ),
    )
    private val events = FakeEventRepository().apply {
        availability = { EventAvailability(12, false, listOf(vip, general, soldOut)) }
        seatMap = { SeatMap(31, 12, "VIP", BigDecimal("2500.00"), Currency.MXN, vipRows) }
    }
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
        val zones = (viewModel().state.zones as LoadState.Content).value
        assertEquals(listOf(vip, general), zones)
    }

    @Test
    fun `quantity stays within 10 and within availability`() {
        val vm = viewModel()
        vm.onZoneSelected(32)
        vm.onQuantityChange(50)
        assertEquals(10, vm.state.quantity)
    }

    @Test
    fun `numbered zone loads seat map and lets buyer choose exact seats`() {
        val vm = viewModel()
        vm.onZoneSelected(31)
        assertTrue(vm.state.seatMap is LoadState.Content)
        assertFalse(vm.state.canReserve)

        // Sold or reserved seats cannot be toggled
        vm.onSeatToggled(Seat(9001, 1, SeatStatus.SOLD))
        vm.onSeatToggled(Seat(9003, 3, SeatStatus.RESERVED))
        assertTrue(vm.state.selectedSeatIds.isEmpty())

        // Buyer picks A-4 then A-2 (ordered by row/seatNumber on submit)
        vm.onSeatToggled(Seat(9004, 4, SeatStatus.AVAILABLE))
        vm.onSeatToggled(Seat(9002, 2, SeatStatus.AVAILABLE))
        assertEquals(listOf("A-2", "A-4"), vm.selectedSeatLabels())
        assertTrue(vm.state.canReserve)

        vm.onReserve()
        assertEquals(listOf(NumberedSeat(9002), NumberedSeat(9004)), reservations.created.single())
        assertEquals(5001L, vm.state.reservedId)
    }

    @Test
    fun `numbered zone with empty seat map shows empty state and disables reserve`() {
        events.seatMap = { SeatMap(31, 12, "VIP", BigDecimal("2500.00"), Currency.MXN, emptyList()) }
        val vm = viewModel()
        vm.onZoneSelected(31)
        assertTrue(vm.state.seatMap is LoadState.Empty)
        assertFalse(vm.state.canReserve)
    }

    @Test
    fun `cannot select more than 10 seats`() {
        val manySeats = (1..12).map { Seat(9000L + it, it, SeatStatus.AVAILABLE) }
        events.seatMap = { SeatMap(31, 12, "VIP", BigDecimal("2500.00"), Currency.MXN, listOf(SeatRow("A", manySeats))) }
        val vm = viewModel()
        vm.onZoneSelected(31)
        manySeats.take(10).forEach { vm.onSeatToggled(it) }
        assertEquals(10, vm.state.selectedSeatIds.size)
        vm.onSeatToggled(manySeats[10])
        assertEquals(10, vm.state.selectedSeatIds.size)
        assertEquals(UiText.Res(R.string.error_too_many_tickets), vm.state.error)
    }

    @Test
    fun `seat unavailable reloads availability and seat map and drops taken seats`() {
        val vm = viewModel()
        vm.onZoneSelected(31)
        vm.onSeatToggled(Seat(9002, 2, SeatStatus.AVAILABLE))
        vm.onSeatToggled(Seat(9004, 4, SeatStatus.AVAILABLE))

        events.seatMap = {
            SeatMap(
                31, 12, "VIP", BigDecimal("2500.00"), Currency.MXN,
                listOf(SeatRow("A", listOf(Seat(9002, 2, SeatStatus.SOLD), Seat(9004, 4, SeatStatus.AVAILABLE)))),
            )
        }
        reservations.create = { throw ApiException(409, "SEAT_UNAVAILABLE", "Asiento ya no disponible") }
        vm.onReserve()

        assertEquals(UiText.Res(R.string.error_seat_unavailable), vm.state.error)
        assertEquals(setOf(9004L), vm.state.selectedSeatIds)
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
            if (first) {
                first = false
                throw ApiException(409, "ACTIVE_RESERVATION_EXISTS", "x", mapOf("reservationId" to 4990L))
            }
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
}
