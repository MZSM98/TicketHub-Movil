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
        // C+D in 3 blocks (C3, D1, D4-5) beats C1, C3, D4-5 (4 blocks).
        assertEquals(listOf(203L, 301L, 304L, 305L), ids(pick(rows, 4)))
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
    fun `equal scores fill the front row first`() {
        fun wide(index: Int, free: IntRange) = SeatRow(
            ('A' + index).toString(),
            (1..20).map { Seat(index * 100L + it, it, if (it in free) SeatStatus.AVAILABLE else SeatStatus.SOLD) },
        )
        // A9-11 + B3 and A9 + B1-3 score the same (2 blocks, alignment 14, spread 2); the front row
        // gets more seats.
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

    @Test
    fun `every row of the run gives a seat - fewer blocks win`() {
        val rows = listOf(row(0, "x x 3"), row(1, "1 x 3"), row(2, "x x 3"), row(3, "1 2 3"))
        val pick = pickSeats(rows, 5)
        assertEquals(listOf(103L, 203L, 301L, 302L, 303L), ids(pick.seats))
    }

    @Test
    fun `the last row lines up with the others`() {
        val pick = pickSeats(listOf(row(0, "1 2 3"), row(1, "x 2 x"), row(2, "1 2 x")), 5)
        assertEquals(listOf(1L, 2L, 3L, 102L, 202L), ids(pick.seats))
    }

    @Test
    fun `pickSeats scores the same as a brute force search on random small maps`() {
        val random = java.util.Random(20261029)
        var uniqueCases = 0
        repeat(4000) { case ->
            val rows = (0 until 1 + random.nextInt(5)).map { r ->
                SeatRow(('A' + r).toString(), (1..1 + random.nextInt(6)).map { n ->
                    Seat(r * 100L + n, n, if (random.nextInt(100) < 55) SeatStatus.AVAILABLE else SeatStatus.SOLD)
                })
            }
            val n = 1 + random.nextInt(5)
            val free = rows.sumOf { row -> row.seats.count { it.status == SeatStatus.AVAILABLE } }
            if (free < n) return@repeat
            val expected = bruteForce(rows, n)
            val pick = pickSeats(rows, n)
            assertEquals("case $case n=$n ${rows.map { r -> r.seats.joinToString("") { if (it.status == SeatStatus.AVAILABLE) "o" else "x" } }}", n, pick.seats.size)
            if (expected == null) return@repeat // fallback: no run of rows reaches n
            val label = "case $case n=$n ${rows.map { r -> r.seats.joinToString("") { if (it.status == SeatStatus.AVAILABLE) "o" else "x" } }}"
            assertEquals(label, expected.first, score(pick.seats))
            assertEquals(expected.first[0] == 1, pick.together)
            // The same seats too, whenever the full key leaves a single best set.
            expected.second?.let { assertEquals(label, ids(it).sorted(), ids(pick.seats).sorted()); uniqueCases++ }
        }
        println("PROPERTY seats compared in $uniqueCases cases")
    }

    /**
     * Full key with the same definitions as pickSeats (rows from id / 100): blocks, rows, alignment,
     * spread, first row, then minus the seats of each row from the front, then each row's center.
     */
    private fun score(seats: List<Seat>): List<Int> {
        val byRow = seats.groupBy { (it.id / 100).toInt() }.toSortedMap()
        val blocks = byRow.values.sumOf { row -> val nums = row.map { it.seatNumber }.sorted(); 1 + nums.zipWithNext().count { (a, b) -> b != a + 1 } }
        val centers = byRow.values.map { row -> row.minOf { it.seatNumber } + row.maxOf { it.seatNumber } }
        val spread = byRow.values.sumOf { row -> row.maxOf { it.seatNumber } - row.minOf { it.seatNumber } }
        return listOf(blocks, byRow.size, centers.zipWithNext { a, b -> kotlin.math.abs(a - b) }.sum(), spread, byRow.firstKey()) +
            byRow.values.map { -it.size } + centers
    }

    /** Best key, and its seats when no other set has the same key. */
    private fun bruteForce(rows: List<SeatRow>, n: Int): Pair<List<Int>, List<Seat>?>? {
        var best: List<Int>? = null
        var bestSeats: List<Seat>? = null
        var ties = 0
        val cmp = Comparator<List<Int>> { a, b -> a.indices.firstOrNull { a[it] != b[it] }?.let { a[it].compareTo(b[it]) } ?: 0 }
        for (first in rows.indices) for (last in first until minOf(rows.size, first + n)) {
            // Every row of the run gives a seat: only runs that use all their rows count.
            fun dfsAll(r: Int, left: Int, chosen: List<Seat>) {
                if (r > last) { if (left == 0) {
                    val s = score(chosen)
                    val c = best?.let { cmp.compare(s, it) } ?: -1
                    if (c < 0) { best = s; bestSeats = chosen; ties = 1 } else if (c == 0) ties++
                }; return }
                val free = rows[r].seats.filter { it.status == SeatStatus.AVAILABLE }
                for (mask in 1 until (1 shl free.size)) {
                    if (Integer.bitCount(mask) > left) continue
                    dfsAll(r + 1, left - Integer.bitCount(mask), chosen + free.filterIndexed { i, _ -> mask shr i and 1 == 1 })
                }
            }
            dfsAll(first, n, emptyList())
        }
        return best?.let { it to bestSeats.takeIf { ties == 1 } }
    }

    @Test
    fun `timing on 50 rows of 30 seats`() {
        val random = java.util.Random(7)
        fun map(free: (Int, Int) -> Boolean) = (0 until 50).map { r ->
            SeatRow("R$r", (1..30).map { n -> Seat(r * 100L + n, n, if (free(r, n)) SeatStatus.AVAILABLE else SeatStatus.SOLD) })
        }
        val maps = mapOf(
            "alternating" to map { r, n -> (n + r) % 2 == 0 },
            "random" to map { _, _ -> random.nextInt(100) < 40 },
            "sparse" to map { r, n -> (n * 7 + r * 3) % 11 == 0 },
        )
        repeat(20) { maps.values.forEach { pickSeats(it, 10) } } // JIT warm-up
        maps.forEach { (name, rows) ->
            val times = (1..20).map { val t = System.nanoTime(); pickSeats(rows, 10); (System.nanoTime() - t) / 1e6 }
            println("TIMING $name N=10: avg %.2f ms, max %.2f ms".format(times.average(), times.max()))
        }
    }

    @Test
    fun `a tie between two rows puts more seats in row A`() {
        // A1-2 + B1 and A1 + B1-2: 2 blocks, alignment 1, spread 1 each. Row A gets two.
        val pick = pickSeats(listOf(row(0, "1 2"), row(1, "1 2")), 3)
        assertEquals(listOf(1L, 2L, 101L), ids(pick.seats))
    }

    private fun long(index: Int, free: (Int) -> Boolean) = SeatRow(
        ('A' + index).toString(),
        (1..500).map { Seat(index * 1000L + it, it, if (free(it)) SeatStatus.AVAILABLE else SeatStatus.SOLD) },
    )

    @Test
    fun `rows of 500 seats with ten tickets do not overflow`() {
        val full = pickSeats(listOf(long(0) { true }, long(1) { true }), 10)
        assertEquals((1L..10L).toList(), ids(full.seats))
        assertTrue(full.together)
        val far = pickSeats(listOf(long(0) { it in 1..9 || it == 450 }), 10)
        assertEquals((1L..9L).toList() + 450L, ids(far.seats))
        assertFalse(far.together)
    }

    @Test
    fun `rows of 500 seats line up a split across two rows`() {
        // A: 1-9 and 450 free; B: 495-500 free. 1-9 + 450 is one row (2 blocks); the run A-B would
        // also be 2 blocks but two rows, so the one row wins.
        val rows = listOf(long(0) { it in 1..9 || it == 450 }, long(1) { it in 495..500 })
        assertEquals((1L..9L).toList() + 450L, ids(pickSeats(rows, 10).seats))
        // Only 491-500 free in the back row: one block wins over anything in row A.
        val back = listOf(long(0) { it in 1..9 || it == 450 }, long(1) { it in 491..500 })
        assertEquals((1491L..1500L).toList(), ids(pickSeats(back, 10).seats))
    }
}
