package com.tickethub.data

import com.tickethub.data.remote.ApiClient
import com.tickethub.data.remote.dto.CheckoutSessionDto
import com.tickethub.data.remote.dto.CreateReservationRequestDto
import com.tickethub.data.remote.dto.EventDto
import com.tickethub.data.remote.dto.EventSalesDto
import com.tickethub.data.remote.dto.LoginResponseDto
import com.tickethub.data.remote.dto.PageDto
import com.tickethub.data.remote.dto.PurchaseResultDto
import com.tickethub.data.remote.dto.ReservationDto
import com.tickethub.data.remote.dto.TicketDto
import com.tickethub.data.remote.dto.VerifyCheckoutSessionResponseDto
import com.tickethub.domain.model.AgeRestriction
import com.tickethub.domain.model.EventCategory
import com.tickethub.domain.model.PurchaseStatus
import com.tickethub.domain.model.ReservationRequestItem
import com.tickethub.domain.model.Role
import com.tickethub.domain.model.TicketIssuance
import com.tickethub.domain.model.VerifyCheckoutResult
import java.math.BigDecimal
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Parses the examples of the approved OpenAPI contracts (tickethub-api/contracts). */
class ContractJsonTest {
    private val json = ApiClient.json

    @Test
    fun `login response example from identity yaml`() {
        val body = """
            {"accessToken":"eyJ.a.b","tokenType":"Bearer","expiresIn":3600,
             "refreshToken":"q8Zt3vN1xYb7Lm0Pc4Rk9sWd2Fh6Ju5EaGo1TiVn8Mw","refreshExpiresIn":604800,
             "user":{"id":101,"name":"Ana López","email":"ana.lopez@example.com","role":"BUYER",
                     "status":"ACTIVE","organizationName":null,"employerId":null,"mustChangePassword":false,
                     "createdAt":"2026-10-26T15:10:00Z","updatedAt":"2026-10-26T15:10:00Z"}}
        """.trimIndent()

        val login = json.decodeFromString<LoginResponseDto>(body)

        assertEquals(3600L, login.expiresIn)
        assertEquals(Role.BUYER, login.user.role)
        assertNull(login.user.employerId)
        assertNull(login.user.deletedAt)
    }

    @Test
    fun `events page example from catalog yaml maps to domain`() {
        val body = """
            {"items":[{"id":12,"organizerId":7,"title":"Noche de Rock Nacional",
              "description":"Concierto con bandas invitadas.","category":"CONCERT",
              "startsAt":"2026-12-05T02:00:00Z","status":"PUBLISHED",
              "posterUrl":"http://localhost:8080/api/v1/events/12/poster",
              "venue":{"id":3,"name":"Auditorio Telmex","address":"Av. Obreros de Cananea 1500","city":"Zapopan"},
              "createdAt":"2026-10-20T18:00:00Z","updatedAt":"2026-10-21T18:00:00Z"}],
             "page":1,"pageSize":20,"totalItems":1,"totalPages":1}
        """.trimIndent()

        val page = json.decodeFromString<PageDto<EventDto>>(body).toDomain { it.toDomain() }

        val event = page.items.single()
        assertEquals(EventCategory.CONCERT, event.category)
        assertEquals(Instant.parse("2026-12-05T02:00:00Z"), event.startsAt)
        assertEquals("Zapopan", event.venue.city)
        assertEquals(1, page.totalPages)
    }

    @Test
    fun `reservation 201 example from inventory yaml keeps money exact`() {
        // POST /reservations 201 example (inventory.yaml): two VIP seats of 2500.00 each.
        val body = """
            {"id":5001,"userId":101,"eventId":12,"status":"ACTIVE","purchaseId":null,"createdAt":"2026-10-26T15:40:00Z",
             "expiresAt":"2026-10-26T15:50:00Z","secondsRemaining":600,"total":"5000.00","currency":"MXN",
             "items":[{"zoneId":31,"zoneName":"VIP","seatId":9002,"rowLabel":"A","seatNumber":2,"quantity":1,"unitPrice":"2500.00"},
                      {"zoneId":31,"zoneName":"VIP","seatId":9004,"rowLabel":"A","seatNumber":4,"quantity":1,"unitPrice":"2500.00"}]}
        """.trimIndent()

        val reservation = json.decodeFromString<ReservationDto>(body).toDomain()

        assertEquals(BigDecimal("5000.00"), reservation.total)
        assertEquals("5000.00", reservation.total.toPlainString())
        val sum = reservation.items.fold(BigDecimal.ZERO) { acc, item -> acc + item.unitPrice * item.quantity.toBigDecimal() }
        assertEquals(reservation.total, sum)
        assertEquals(Instant.parse("2026-10-26T15:50:00Z"), reservation.expiresAt)
        assertEquals(null, reservation.purchaseId)
        assertEquals(listOf(9002L, 9004L), reservation.items.map { it.seatId })
    }

    @Test
    fun `money mapping keeps two decimals without floating point error`() {
        assertEquals(BigDecimal("0.30"), "0.10".toMoney() + "0.20".toMoney())
        assertEquals(2, "1500.00".toMoney().scale())
    }

    @Test
    fun `reservation request omits null fields`() {
        val request = CreateReservationRequestDto(
            eventId = 12,
            items = listOf(
                ReservationRequestItem.NumberedSeat(9002).toDto(),
                ReservationRequestItem.GeneralPlaces(zoneId = 32, quantity = 3).toDto(),
            ),
        )

        assertEquals(
            """{"eventId":12,"items":[{"seatId":9002},{"zoneId":32,"quantity":3}]}""",
            json.encodeToString(request),
        )
    }

    @Test
    fun `purchase result example from purchase yaml`() {
        val body = """
            {"purchase":{"id":8001,"reservationId":5001,"userId":101,"eventId":12,"total":"5000.00","currency":"MXN",
              "paymentProvider":"stripe","paymentReference":"pi_3Q0aBcDeFgHiJkLm","status":"PAID","failedAttempts":0,
              "createdAt":"2026-10-26T15:45:10Z"},
             "ticketIssuance":"ISSUED",
             "ticketIds":["3f1c9a6e-6b2d-4c8e-9a51-2f0d7c1e4b10","8a7e2d10-1c4f-4b9a-b3e2-77c0d9f1a5e3"]}
        """.trimIndent()

        val result = json.decodeFromString<PurchaseResultDto>(body).toDomain()

        assertEquals(TicketIssuance.ISSUED, result.ticketIssuance)
        assertEquals("3f1c9a6e-6b2d-4c8e-9a51-2f0d7c1e4b10", result.ticketIds.first())
    }

    @Test
    fun `general zone ticket has no seat`() {
        val body = """
            {"id":"8a7e2d10-1c4f-4b9a-b3e2-77c0d9f1a5e3","purchaseId":8001,"status":"VALID","usedAt":null,
             "qrImageUrl":"http://localhost:8080/api/v1/tickets/8a7e2d10-1c4f-4b9a-b3e2-77c0d9f1a5e3/qr",
             "signedToken":"eyJ.x.y",
             "event":{"id":12,"title":"Noche de Rock Nacional","startsAt":"2026-12-05T02:00:00Z",
                      "venueName":"Auditorio Telmex","city":"Zapopan","status":"PUBLISHED"},
             "zone":{"id":32,"name":"General","type":"GENERAL"},"seat":null,"issuedAt":"2026-10-26T15:45:12Z"}
        """.trimIndent()

        val ticket = json.decodeFromString<TicketDto>(body).toDomain()

        assertNull(ticket.seatNumber)
        assertNull(ticket.usedAt)
        assertEquals("General", ticket.zoneName)
    }

    @Test
    fun `confirmed reservation carries its purchaseId and a missing field is null`() {
        val body = """
            {"id":5001,"userId":101,"eventId":12,"status":"CONFIRMED","purchaseId":8001,"createdAt":"2026-10-26T15:40:00Z",
             "expiresAt":"2026-10-26T15:50:00Z","secondsRemaining":0,"total":"2500.00","currency":"MXN",
             "items":[{"zoneId":31,"zoneName":"VIP","seatId":9002,"rowLabel":"A","seatNumber":2,"quantity":1,"unitPrice":"2500.00"}]}
        """.trimIndent()
        assertEquals(8001L, json.decodeFromString<ReservationDto>(body).toDomain().purchaseId)
        val old = body.replace(""""purchaseId":8001,""", "")
        assertEquals(null, json.decodeFromString<ReservationDto>(old).toDomain().purchaseId)
    }

    @Test
    fun `checkout session and verify responses parse pending and completed states`() {
        val sessionBody = """
            {"purchaseId":8001,"reservationId":5001,"checkoutSessionId":"cs_test_123",
             "checkoutUrl":"https://checkout.stripe.com/c/pay/cs_test_123",
             "expiresAt":"2026-10-26T15:50:00Z","total":"5000.00","currency":"MXN"}
        """.trimIndent()
        val session = json.decodeFromString<CheckoutSessionDto>(sessionBody).toDomain()
        assertEquals("cs_test_123", session.checkoutSessionId)
        assertEquals(BigDecimal("5000.00"), session.total)

        val pendingBody = """{"purchaseId":8001,"status":"CHECKOUT_PENDING"}"""
        val pending = json.decodeFromString<VerifyCheckoutSessionResponseDto>(pendingBody).toDomain()
        assertEquals(VerifyCheckoutResult.Pending(8001L, PurchaseStatus.CHECKOUT_PENDING), pending)

        val completedBody = """
            {"purchase":{"id":8001,"reservationId":5001,"userId":101,"eventId":12,"total":"5000.00","currency":"MXN",
              "paymentProvider":"stripe","paymentReference":"cs_test_123","status":"PAID","failedAttempts":0,
              "createdAt":"2026-10-26T15:45:10Z"},
             "ticketIssuance":"ISSUED",
             "ticketIds":["3f1c9a6e-6b2d-4c8e-9a51-2f0d7c1e4b10"]}
        """.trimIndent()
        val completed = json.decodeFromString<VerifyCheckoutSessionResponseDto>(completedBody).toDomain()
        assertEquals(8001L, (completed as VerifyCheckoutResult.Completed).result.purchase.id)
    }

    @Test
    fun `ticket with accessGate maps optional field`() {
        val body = """
            {"id":"8a7e2d10-1c4f-4b9a-b3e2-77c0d9f1a5e3","purchaseId":8001,"status":"VALID","usedAt":null,
             "qrImageUrl":"http://localhost:8080/api/v1/tickets/8a7e2d10-1c4f-4b9a-b3e2-77c0d9f1a5e3/qr",
             "signedToken":"eyJ.x.y","accessGate":"Puerta Norte",
             "event":{"id":12,"title":"Noche de Rock Nacional","startsAt":"2026-12-05T02:00:00Z",
                      "venueName":"Auditorio Telmex","city":"Zapopan","status":"PUBLISHED"},
             "zone":{"id":32,"name":"General","type":"GENERAL"},"seat":null,"issuedAt":"2026-10-26T15:45:12Z"}
        """.trimIndent()
        val ticket = json.decodeFromString<TicketDto>(body).toDomain()
        assertEquals("Puerta Norte", ticket.accessGate)
    }

    @Test
    fun `event sales response parses real contract fields and scales occupancy ratio`() {
        val body = """
            {"eventId":12,"currency":"MXN","purchases":42,"ticketsSold":115,
             "grossRevenue":"148500.00","capacity":200,"occupancyRate":0.575,
             "byZone":[{"zoneId":31,"name":"VIP","price":"2500.00","capacity":50,"sold":40,"reserved":2,"revenue":"100000.00"}],
             "byDay":[{"date":"2026-10-26","purchases":24,"revenue":"90000.00"}]}
        """.trimIndent()
        val sales = json.decodeFromString<EventSalesDto>(body).toDomain()
        assertEquals(42, sales.purchases)
        assertEquals(115, sales.ticketsSold)
        assertEquals(57.5, sales.occupancyRate, 0.001)
        assertEquals(BigDecimal("148500.00"), sales.grossRevenue)
        val zone = sales.byZone.single()
        assertEquals("VIP", zone.zoneName)
        assertEquals(40, zone.ticketsSold)
        assertEquals(80.0, zone.occupancyRate, 0.001)
        assertEquals(BigDecimal("100000.00"), zone.grossRevenue)
        val day = sales.byDay.single()
        assertEquals("2026-10-26", day.date)
        assertEquals(24, day.purchases)
        assertNull(day.ticketsSold)
        assertEquals(BigDecimal("90000.00"), day.grossRevenue)
    }

    @Test
    fun `event and user optional metadata from PR 19 map cleanly`() {
        val eventBody = """
            {"items":[{"id":1,"organizerId":3,"title":"El Rey León","description":"Musical.",
              "category":"THEATER","startsAt":"2026-12-11T02:00:00Z","doorsOpenAt":"2026-12-11T01:30:00Z",
              "endsAt":"2026-12-11T04:30:00Z","ageRestriction":"AGE_18_PLUS","lineup":null,
              "accessPolicy":"No cámaras","status":"PUBLISHED","posterUrl":null,
              "venue":{"id":1,"name":"Teatro Telcel","address":"Lago Zurich #245","city":"CDMX","state":"México","accessNotes":"Acceso Norte"},
              "createdAt":"2026-12-07T08:41:18Z","updatedAt":"2026-12-10T18:22:44Z"}],
             "page":1,"pageSize":20,"totalItems":1,"totalPages":1}
        """.trimIndent()
        val event = json.decodeFromString<PageDto<EventDto>>(eventBody).toDomain { it.toDomain() }.items.single()
        assertEquals(AgeRestriction.AGE_18_PLUS, event.ageRestriction)
        assertEquals("No cámaras", event.accessPolicy)
        assertEquals("Acceso Norte", event.venue.accessNotes)
    }
}
