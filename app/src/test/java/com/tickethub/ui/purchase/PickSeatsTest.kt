package com.tickethub.ui.purchase

import com.tickethub.domain.model.Seat
import com.tickethub.domain.model.SeatRow
import com.tickethub.domain.model.SeatStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class PickSeatsTest {
    /** "1 2 x 4": a number is a free seat, x a taken one; seat id = row index * 100 + number. */
    private fun row(index: Int, layout: String) = SeatRow(
        ('A' + index).toString(),
        layout.split(" ").mapIndexed { i, s ->
            val number = i + 1
            Seat(index * 100L + number, number, if (s == "x") SeatStatus.RESERVED else SeatStatus.AVAILABLE)
        },
    )
    private fun ids(seats: List<Seat>) = seats.map { it.id }

    @Test
    fun `one free block is picked`() {
        assertEquals(listOf(1L, 2L, 3L), ids(pickSeats(listOf(row(0, "1 2 3 4")), 3)))
    }

    @Test
    fun `skips gaps inside a row`() {
        assertEquals(listOf(3L, 4L), ids(pickSeats(listOf(row(0, "1 x 3 4")), 2)))
    }

    @Test
    fun `skips a row with gaps for the next row with a block`() {
        assertEquals(listOf(101L, 102L, 103L), ids(pickSeats(listOf(row(0, "1 x 3 x 5"), row(1, "1 2 3")), 3)))
    }

    @Test
    fun `no block together keeps the first free seats as before`() {
        assertEquals(listOf(1L, 3L, 101L), ids(pickSeats(listOf(row(0, "1 x 3"), row(1, "1 x")), 3)))
    }

    @Test
    fun `not enough free seats returns fewer`() {
        assertEquals(listOf(1L), ids(pickSeats(listOf(row(0, "1 x")), 2)))
    }

    @Test
    fun `one seat takes the first free one`() {
        assertEquals(listOf(2L), ids(pickSeats(listOf(row(0, "x 2 3")), 1)))
    }

    @Test
    fun `seats out of order in the response are ordered by number`() {
        val seats = listOf(Seat(3, 3, SeatStatus.AVAILABLE), Seat(1, 1, SeatStatus.AVAILABLE), Seat(2, 2, SeatStatus.AVAILABLE))
        assertEquals(listOf(1L, 2L), ids(pickSeats(listOf(SeatRow("A", seats)), 2)))
    }

    @Test
    fun `numbers that skip a value are not together`() {
        val seats = listOf(Seat(1, 1, SeatStatus.AVAILABLE), Seat(3, 3, SeatStatus.AVAILABLE), Seat(4, 4, SeatStatus.AVAILABLE))
        assertEquals(listOf(3L, 4L), ids(pickSeats(listOf(SeatRow("A", seats)), 2)))
    }
}
