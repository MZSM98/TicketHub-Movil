package com.tickethub.di

import com.tickethub.data.remote.ApiClient
import com.tickethub.data.remote.SessionStore
import com.tickethub.data.remote.TokenHolder
import com.tickethub.data.repository.RemoteAuthRepository
import com.tickethub.data.repository.RemoteEventRepository
import com.tickethub.data.repository.RemotePurchaseRepository
import com.tickethub.data.repository.RemoteReservationRepository
import com.tickethub.data.repository.RemoteTicketRepository
import com.tickethub.domain.repository.AuthRepository
import com.tickethub.domain.repository.EventRepository
import com.tickethub.domain.repository.PurchaseRepository
import com.tickethub.domain.repository.ReservationRepository
import com.tickethub.domain.repository.TicketRepository

/**
 * Manual dependency wiring, created once by TicketHubApplication. Screens only see the
 * domain interfaces exposed here. [sessionStore] keeps the session across restarts.
 */
class AppContainer(baseUrl: String, sessionStore: SessionStore? = null) {
    private val client = ApiClient(baseUrl, TokenHolder(sessionStore))

    val authRepository: AuthRepository by lazy { RemoteAuthRepository(client.create(), client.tokens, client.refresher) }
    val eventRepository: EventRepository by lazy { RemoteEventRepository(client.create(), client.create()) }
    val reservationRepository: ReservationRepository by lazy { RemoteReservationRepository(client.create()) }
    val purchaseRepository: PurchaseRepository by lazy { RemotePurchaseRepository(client.create()) }
    val ticketRepository: TicketRepository by lazy { RemoteTicketRepository(client.create()) }
}
