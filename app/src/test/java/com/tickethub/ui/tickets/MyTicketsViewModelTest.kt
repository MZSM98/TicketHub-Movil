package com.tickethub.ui.tickets

import com.tickethub.data.TestServer
import com.tickethub.data.repository.RemoteTicketRepository
import com.tickethub.domain.model.Page
import com.tickethub.domain.model.Ticket
import com.tickethub.domain.model.TicketStatus
import com.tickethub.domain.model.TicketValidation
import com.tickethub.domain.repository.TicketRepository
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.purchase.Confirmation
import com.tickethub.ui.purchase.ConfirmationViewModel
import com.tickethub.ui.purchase.FakePurchaseRepository
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import okhttp3.Headers.Companion.headersOf
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeTicketRepository : TicketRepository {
    val statusQueries = mutableListOf<TicketStatus?>()
    var listPage: suspend (TicketStatus?, Long?, Int) -> Page<Ticket> = { _, _, page ->
        Page(listOf(previewTicket), page, 20, 1, 1)
    }
    var singleTicket: suspend (String) -> Ticket = { previewTicket.copy(id = it) }
    var qrBytes: suspend (String) -> ByteArray = { byteArrayOf(1, 2, 3, 4) }

    override suspend fun myTickets(status: TicketStatus?, eventId: Long?, page: Int, pageSize: Int): Page<Ticket> {
        statusQueries += status
        return listPage(status, eventId, page)
    }

    override suspend fun getTicket(ticketId: String) = singleTicket(ticketId)

    override suspend fun getTicketQr(ticketId: String) = qrBytes(ticketId)

    override suspend fun validateTicket(eventId: Long, qrToken: String): TicketValidation = error("not used")
}

class MyTicketsAndConfirmationTest {
    @Test
    fun `my tickets filters by status and loads next page`() {
        val repo = FakeTicketRepository()
        repo.listPage = { status, _, page ->
            val t = previewTicket.copy(id = "t-$page", status = status ?: TicketStatus.VALID)
            Page(listOf(t), page = page, pageSize = 20, totalItems = 2, totalPages = 2)
        }
        val vm = MyTicketsViewModel(repo, Dispatchers.Unconfined)
        val first = (vm.state.list as LoadState.Content).value
        assertEquals(listOf("t-1"), first.tickets.map { it.id })
        assertTrue(first.hasMore)

        vm.onLoadMore()
        val second = (vm.state.list as LoadState.Content).value
        assertEquals(listOf("t-1", "t-2"), second.tickets.map { it.id })

        vm.onStatusSelected(TicketStatus.USED)
        assertEquals(listOf(null, null, TicketStatus.USED), repo.statusQueries)
        val filtered = (vm.state.list as LoadState.Content).value
        assertEquals(TicketStatus.USED, filtered.tickets.single().status)
    }

    @Test
    fun `confirmation refresh updates pending issuance when tickets become available`() {
        val purchases = FakePurchaseRepository()
        val tickets = FakeTicketRepository()
        tickets.listPage = { _, _, _ -> Page(emptyList(), 1, 20, 0, 0) }
        val initial = Confirmation(
            purchaseId = 8001,
            eventId = 12,
            eventTitle = "Noche de Rock Nacional",
            zones = "VIP",
            quantity = 1,
            total = BigDecimal("2500.00"),
            currency = "MXN",
            createdAt = Instant.parse("2026-10-26T15:45:10Z"),
            ticketsPending = true,
            ticketIds = emptyList(),
        )
        val vm = ConfirmationViewModel(initial, purchases, tickets, Dispatchers.Unconfined)
        assertTrue(vm.state.confirmation.ticketsPending)

        tickets.listPage = { _, _, _ -> Page(listOf(previewTicket), 1, 20, 1, 1) }
        vm.onRefreshStatus()
        assertFalse(vm.state.confirmation.ticketsPending)
        assertEquals(listOf(previewTicket.id), vm.state.confirmation.ticketIds)
        assertTrue(vm.state.canDownloadTickets)
    }

    @Test
    fun `remote ticket repository sends bearer token when downloading qr bytes`() = runBlocking {
        TestServer().use { t ->
            t.tokens.set(com.tickethub.data.remote.Tokens("access-qr", "refresh-qr"))
            val expectedBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
            t.server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .headers(headersOf("Content-Type", "image/png"))
                    .body(Buffer().write(expectedBytes))
                    .build(),
            )

            val actual = RemoteTicketRepository(t.client.create()).getTicketQr("ticket-1")
            val request = t.server.takeRequest()
            assertEquals("Bearer access-qr", request.headers["Authorization"])
            assertTrue(request.target.endsWith("/tickets/ticket-1/qr"))
            assertArrayEquals(expectedBytes, actual)
        }
    }
}
