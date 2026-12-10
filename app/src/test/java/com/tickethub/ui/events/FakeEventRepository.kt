package com.tickethub.ui.events

import com.tickethub.domain.model.Event
import com.tickethub.domain.model.EventAvailability
import com.tickethub.domain.model.EventFilter
import com.tickethub.domain.model.EventStatus
import com.tickethub.domain.model.Page
import com.tickethub.domain.model.SeatMap
import com.tickethub.domain.repository.EventRepository

/** Answers from the lambdas below; each call is recorded. */
class FakeEventRepository : EventRepository {
    val filters = mutableListOf<EventFilter>()
    var list: suspend (EventFilter) -> Page<Event> = { page(emptyList()) }
    var event: suspend (Long) -> Event = { error("not set") }
    var availability: suspend (Long) -> EventAvailability = { error("not set") }

    override suspend fun listEvents(filter: EventFilter): Page<Event> = list(filter.also { filters += it })
    override suspend fun getEvent(eventId: Long) = event(eventId)
    override suspend fun getAvailability(eventId: Long) = availability(eventId)
    var seatMap: suspend (Long) -> SeatMap = { error("not set") }
    override suspend fun getSeatMap(zoneId: Long): SeatMap = seatMap(zoneId)
    override suspend fun staffEvents(): List<Event> = error("not used")
    override suspend fun organizerEvents(status: EventStatus?, page: Int, pageSize: Int): Page<Event> = error("not used")

    companion object {
        fun page(items: List<Event>, page: Int = 1, totalPages: Int = 1) =
            Page(items, page, pageSize = 20, totalItems = items.size, totalPages = totalPages)
    }
}
