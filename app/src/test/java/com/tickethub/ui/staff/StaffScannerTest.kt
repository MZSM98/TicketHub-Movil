package com.tickethub.ui.staff

import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Event
import com.tickethub.domain.model.EventAvailability
import com.tickethub.domain.model.EventFilter
import com.tickethub.domain.model.EventStatus
import com.tickethub.domain.model.Page
import com.tickethub.domain.model.SeatMap
import com.tickethub.domain.model.Ticket
import com.tickethub.domain.model.TicketStatus
import com.tickethub.domain.model.TicketValidation
import com.tickethub.domain.repository.EventRepository
import com.tickethub.domain.repository.TicketRepository
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.previewEvent
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeStaffEventRepository(
    var staff: suspend () -> List<Event> = { emptyList() },
) : EventRepository {
    override suspend fun listEvents(filter: EventFilter): Page<Event> = error("not used")
    override suspend fun getEvent(eventId: Long): Event = error("not used")
    override suspend fun getAvailability(eventId: Long): EventAvailability = error("not used")
    override suspend fun getSeatMap(zoneId: Long): SeatMap = error("not used")
    override suspend fun staffEvents(): List<Event> = staff()
    override suspend fun organizerEvents(status: EventStatus?, page: Int, pageSize: Int): Page<Event> = error("not used")
}

private class FakeScannerTicketRepository : TicketRepository {
    val calls = mutableListOf<Pair<Long, String>>()
    var validate: suspend (Long, String) -> TicketValidation = { _, _ ->
        TicketValidation(
            message = "Acceso permitido",
            ticketId = "t-1",
            zoneName = "VIP",
            rowLabel = "A",
            seatNumber = 2,
            usedAt = Instant.parse("2026-12-05T02:10:00Z"),
        )
    }

    override suspend fun myTickets(status: TicketStatus?, eventId: Long?, page: Int, pageSize: Int): Page<Ticket> = error("not used")
    override suspend fun getTicket(ticketId: String): Ticket = error("not used")
    override suspend fun getTicketQr(ticketId: String): ByteArray = error("not used")
    override suspend fun validateTicket(eventId: Long, qrToken: String) =
        validate(eventId, qrToken).also { calls += eventId to qrToken }
}

class StaffScannerTest {
    @Test
    fun `staff events loads assigned events and maps 403 as non-retryable`() {
        val events = FakeStaffEventRepository { listOf(previewEvent) }
        val vm = StaffEventsViewModel(events, Dispatchers.Unconfined)
        assertEquals(listOf(previewEvent), (vm.state as LoadState.Content).value)

        events.staff = { emptyList() }
        vm.onRetry()
        assertTrue(vm.state is LoadState.Empty)

        events.staff = { throw ApiException(403, "FORBIDDEN", "No autorizado") }
        vm.onRetry()
        val error = vm.state as LoadState.Error
        assertEquals(UiText.Res(R.string.staff_events_forbidden), error.text)
        assertFalse(error.canRetry)
    }

    @Test
    fun `valid qr shows granted screen and ignores duplicate frames until scan next`() {
        val tickets = FakeScannerTicketRepository()
        val gate = CompletableDeferred<Unit>()
        tickets.validate = { _, _ ->
            gate.await()
            TicketValidation("Acceso permitido", "t-1", "VIP", "A", 2, Instant.parse("2026-12-05T02:10:00Z"))
        }
        val vm = QrScannerViewModel(12L, "Noche de Rock Nacional", tickets, Dispatchers.Unconfined)

        vm.onQrDetected("token-1")
        assertTrue(vm.state.outcome is ScanOutcome.Validating)
        // Duplicate frame while validating is ignored
        vm.onQrDetected("token-1")
        gate.complete(Unit)

        assertEquals(listOf(12L to "token-1"), tickets.calls)
        val granted = vm.state.outcome as ScanOutcome.Granted
        assertEquals("VIP", granted.validation.zoneName)

        // Frame while showing result is ignored until user taps Escanear siguiente
        vm.onQrDetected("token-2")
        assertEquals(1, tickets.calls.size)

        vm.onScanNext()
        assertTrue(vm.state.outcome is ScanOutcome.Scanning)
    }

    @Test
    fun `already used and invalid signature errors map to denied outcomes`() {
        val tickets = FakeScannerTicketRepository()
        val vm = QrScannerViewModel(12L, "Noche de Rock Nacional", tickets, Dispatchers.Unconfined)

        tickets.validate = { _, _ ->
            throw ApiException(
                409,
                "ALREADY_USED",
                "Este boleto ya fue utilizado",
                mapOf("usedAt" to "2026-12-05T01:45:00Z"),
            )
        }
        vm.onQrDetected("used-token")
        val used = vm.state.outcome as ScanOutcome.Denied
        assertFalse(used.invalidTicket)
        assertEquals(UiText.Raw("Este boleto ya fue utilizado"), used.message)
        assertEquals(Instant.parse("2026-12-05T01:45:00Z"), used.alreadyUsedAt)

        vm.onScanNext()
        tickets.validate = { _, _ -> throw ApiException(422, "INVALID_SIGNATURE", "Firma QR inválida") }
        vm.onManualTokenChange("  bad-token  ")
        vm.onSubmitManualToken()
        val invalid = vm.state.outcome as ScanOutcome.Denied
        assertTrue(invalid.invalidTicket)
        assertEquals(UiText.Raw("Firma QR inválida"), invalid.message)
        assertEquals("", vm.state.manualToken)

        vm.onScanNext()
        tickets.validate = { _, _ -> throw IOException() }
        vm.onQrDetected("net-token")
        val network = vm.state.outcome as ScanOutcome.Denied
        assertEquals(UiText.Res(R.string.error_network), network.message)
    }
}
