package com.tickethub.ui.purchase

import com.tickethub.domain.model.Seat
import com.tickethub.domain.model.SeatRow
import com.tickethub.domain.model.SeatStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    private fun pick(rows: List<SeatRow>, n: Int) = pickSeats(rows, n).seats

    @Test
    fun `one free block is picked`() {
        assertEquals(listOf(1L, 2L, 3L), ids(pick(listOf(row(0, "1 2 3 4")), 3)))
    }

    @Test
    fun `skips gaps inside a row`() {
        assertEquals(listOf(3L, 4L), ids(pick(listOf(row(0, "1 x 3 4")), 2)))
    }

    @Test
    fun `skips a row with gaps for the next row with a block`() {
        assertEquals(listOf(101L, 102L, 103L), ids(pick(listOf(row(0, "1 x 3 x 5"), row(1, "1 2 3")), 3)))
    }

    @Test
    fun `a contiguous block is together`() {
        val pick = pickSeats(listOf(row(0, "1 x 3"), row(1, "1 2 3")), 2)
        assertEquals(listOf(101L, 102L), ids(pick.seats))
        assertTrue(pick.together)
    }

    @Test
    fun `row with gaps gives its most compact window`() {
        // Free 1, 4, 6, 7: windows of 3 span 5 (1-6) and 3 (4-7).
        val pick = pickSeats(listOf(row(0, "1 x x 4 x 6 7")), 3)
        assertEquals(listOf(4L, 6L, 7L), ids(pick.seats))
        assertFalse(pick.together)
    }

    @Test
    fun `tie between rows goes to the first row`() {
        assertEquals(listOf(1L, 3L), ids(pick(listOf(row(0, "1 x 3"), row(1, "1 x 3")), 2)))
    }

    @Test
    fun `no row has enough so consecutive rows are filled in order`() {
        val pick = pickSeats(listOf(row(0, "1 x 3"), row(1, "x 2 x")), 3)
        assertEquals(listOf(1L, 3L, 102L), ids(pick.seats))
        assertFalse(pick.together)
    }

    @Test
    fun `shortest run of rows wins and the last row gives its closest seats`() {
        // Rows A+B+C reach 4 only with three rows; C+D reach it with two.
        val rows = listOf(row(0, "1 x"), row(1, "x 2"), row(2, "1 x 3"), row(3, "1 x x 4 5"))
        // C: 201, 203; D needs 2 more, closest pair is 4-5.
        assertEquals(listOf(201L, 203L, 304L, 305L), ids(pick(rows, 4)))
    }

    @Test
    fun `not enough free seats in the zone returns fewer`() {
        val pick = pickSeats(listOf(row(0, "1 x"), row(1, "x 2")), 3)
        assertEquals(listOf(1L, 102L), ids(pick.seats))
    }

    @Test
    fun `not enough free seats returns fewer`() {
        assertEquals(listOf(1L), ids(pick(listOf(row(0, "1 x")), 2)))
    }

    @Test
    fun `one seat takes the first free one`() {
        assertEquals(listOf(2L), ids(pick(listOf(row(0, "x 2 3")), 1)))
    }

    @Test
    fun `seats out of order in the response are ordered by number`() {
        val seats = listOf(Seat(3, 3, SeatStatus.AVAILABLE), Seat(1, 1, SeatStatus.AVAILABLE), Seat(2, 2, SeatStatus.AVAILABLE))
        assertEquals(listOf(1L, 2L), ids(pick(listOf(SeatRow("A", seats)), 2)))
    }

    @Test
    fun `numbers that skip a value are not together`() {
        val seats = listOf(Seat(1, 1, SeatStatus.AVAILABLE), Seat(3, 3, SeatStatus.AVAILABLE), Seat(4, 4, SeatStatus.AVAILABLE))
        assertEquals(listOf(3L, 4L), ids(pick(listOf(SeatRow("A", seats)), 2)))
    }

    @Test
    fun `a pair together plus one beats a row with the seats far apart`() {
        // A: 1 and 30 free; B: 1-2 free; N=3.
        val a = SeatRow("A", (1..30).map { Seat(it.toLong(), it, if (it == 1 || it == 30) SeatStatus.AVAILABLE else SeatStatus.SOLD) })
        val pick = pickSeats(listOf(a, row(1, "1 2")), 3)
        assertEquals(listOf(1L, 101L, 102L), ids(pick.seats))
        assertFalse(pick.together)
    }

    @Test
    fun `two pairs in adjacent rows beat one scattered row`() {
        val free = setOf(1, 10, 20, 30)
        val a = SeatRow("A", (1..30).map { Seat(it.toLong(), it, if (it in free) SeatStatus.AVAILABLE else SeatStatus.SOLD) })
        val pick = pickSeats(listOf(a, row(1, "x x x x 5 6"), row(2, "x x x x 5 6")), 4)
        assertEquals(listOf(105L, 106L, 205L, 206L), ids(pick.seats))
        assertFalse(pick.together)
    }

    @Test
    fun `blocks in adjacent rows line up by number`() {
        fun wide(index: Int, free: Set<Int>) = SeatRow(
            ('A' + index).toString(),
            (1..30).map { Seat(index * 100L + it, it, if (it in free) SeatStatus.AVAILABLE else SeatStatus.SOLD) },
        )
        val pick = pickSeats(listOf(wide(0, setOf(28, 29, 30)), wide(1, setOf(1, 2, 29, 30))), 5)
        assertEquals(listOf(28L, 29L, 30L, 129L, 130L), ids(pick.seats))
    }

    @Test
    fun `a block that is too long is cut to line up with the other row`() {
        fun wide(index: Int, free: IntRange) = SeatRow(
            ('A' + index).toString(),
            (1..20).map { Seat(index * 100L + it, it, if (it in free) SeatStatus.AVAILABLE else SeatStatus.SOLD) },
        )
        // A gives 9-11; of B's 1-3 only one seat is needed: B3, the one closest to them.
        val pick = pickSeats(listOf(wide(0, 9..11), wide(1, 1..3)), 4)
        assertEquals(listOf(9L, 10L, 11L, 103L), ids(pick.seats))
    }

    @Test
    fun `alignment adds the distance between each pair of adjacent rows`() {
        fun one(index: Int, number: Int?) = SeatRow(
            ('A' + index).toString(),
            (1..20).map { Seat(index * 100L + it, it, if (it == number) SeatStatus.AVAILABLE else SeatStatus.SOLD) },
        )
        // Rows A-C: 10, 16, 10 (highest minus lowest 6, adjacent sum 12). Row D full.
        // Rows E-G: 10, 13, 18 (8 and 8). The adjacent sum prefers E-G.
        val rows = listOf(one(0, 10), one(1, 16), one(2, 10), one(3, null), one(4, 10), one(5, 13), one(6, 18))
        assertEquals(listOf(410L, 513L, 618L), ids(pickSeats(rows, 3).seats))
    }
}
