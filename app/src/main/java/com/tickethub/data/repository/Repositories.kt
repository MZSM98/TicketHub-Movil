package com.tickethub.data.repository

import com.tickethub.data.remote.api.CatalogService
import com.tickethub.data.remote.api.InventoryService
import com.tickethub.data.remote.api.PurchaseService
import com.tickethub.data.remote.api.TicketService
import com.tickethub.data.remote.apiCall
import com.tickethub.data.remote.dto.CreateReservationRequestDto
import com.tickethub.data.remote.dto.ProcessPurchaseRequestDto
import com.tickethub.data.remote.dto.ValidateTicketRequestDto
import com.tickethub.data.toDomain
import com.tickethub.data.toDto
import com.tickethub.domain.model.EventFilter
import com.tickethub.domain.model.ReservationRequestItem
import com.tickethub.domain.model.TicketStatus
import com.tickethub.domain.repository.EventRepository
import com.tickethub.domain.repository.PurchaseRepository
import com.tickethub.domain.repository.ReservationRepository
import com.tickethub.domain.repository.TicketRepository

class RemoteEventRepository(
    private val catalog: CatalogService,
    private val inventory: InventoryService,
) : EventRepository {
    override suspend fun listEvents(filter: EventFilter) = apiCall {
        with(filter) {
            catalog.listEvents(q, category, city, venueId, from?.toString(), to?.toString(), page, pageSize)
        }
    }.toDomain { it.toDomain() }

    override suspend fun getEvent(eventId: Long) = apiCall { catalog.getEvent(eventId) }.toDomain()

    override suspend fun getAvailability(eventId: Long) = apiCall { inventory.getAvailability(eventId) }.toDomain()

    override suspend fun getSeatMap(zoneId: Long) = apiCall { inventory.getSeatMap(zoneId) }.toDomain()

    override suspend fun staffEvents() = apiCall { catalog.staffEvents() }.map { it.toDomain() }
}

class RemoteReservationRepository(private val api: InventoryService) : ReservationRepository {
    override suspend fun createReservation(eventId: Long, items: List<ReservationRequestItem>) =
        apiCall { api.createReservation(CreateReservationRequestDto(eventId, items.map { it.toDto() })) }.toDomain()

    override suspend fun getActiveReservation() = apiCall { api.getActiveReservation() }.toDomain()

    override suspend fun getReservation(reservationId: Long) = apiCall { api.getReservation(reservationId) }.toDomain()

    override suspend fun cancelReservation(reservationId: Long) =
        apiCall { api.cancelReservation(reservationId) }.toDomain()
}

class RemotePurchaseRepository(private val api: PurchaseService) : PurchaseRepository {
    override suspend fun purchase(reservationId: Long, paymentMethodToken: String) =
        apiCall { api.purchase(ProcessPurchaseRequestDto(reservationId, paymentMethodToken)) }.toDomain()

    override suspend fun myPurchases(page: Int, pageSize: Int) =
        apiCall { api.myPurchases(page, pageSize) }.toDomain { it.toDomain() }
}

class RemoteTicketRepository(private val api: TicketService) : TicketRepository {
    override suspend fun myTickets(status: TicketStatus?, eventId: Long?, page: Int, pageSize: Int) =
        apiCall { api.myTickets(status, eventId, page, pageSize) }.toDomain { it.toDomain() }

    override suspend fun getTicket(ticketId: String) = apiCall { api.getTicket(ticketId) }.toDomain()

    override suspend fun validateTicket(eventId: Long, qrToken: String) =
        apiCall { api.validate(ValidateTicketRequestDto(eventId, qrToken)) }.toDomain()
}
