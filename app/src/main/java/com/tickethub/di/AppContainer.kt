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
import kotlinx.coroutines.CoroutineScope
import okhttp3.OkHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Manual dependency wiring, created once by TicketHubApplication. Screens only see the
 * domain interfaces exposed here. [sessionStore] keeps the session across restarts.
 */
class AppContainer(
    baseUrl: String,
    sessionStore: SessionStore? = null,
    private val onClearLocalCache: () -> Unit = {},
) {
    private val client = ApiClient(baseUrl, TokenHolder(sessionStore))

    /** Work that must outlive any screen (the logout revocation). Lives as long as the app process. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Plain client (no token) for the image loader: the poster route is public. */
    val publicHttpClient: OkHttpClient get() = client.publicHttp

    val authRepository: AuthRepository by lazy {
        RemoteAuthRepository(client.create(), client.tokens, client.refresher, appScope, onClearLocalCache)
    }
    val eventRepository: EventRepository by lazy { RemoteEventRepository(client.create(), client.create()) }
    val reservationRepository: ReservationRepository by lazy { RemoteReservationRepository(client.create()) }
    val purchaseRepository: PurchaseRepository by lazy { RemotePurchaseRepository(client.create()) }
    val ticketRepository: TicketRepository by lazy { RemoteTicketRepository(client.create()) }
}
