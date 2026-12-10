package com.tickethub.data.repository

import com.tickethub.data.remote.RefreshResult
import com.tickethub.data.remote.TokenHolder
import com.tickethub.data.remote.TokenRefresher
import com.tickethub.data.remote.Tokens
import com.tickethub.data.remote.api.CatalogService
import com.tickethub.data.remote.api.IdentityService
import com.tickethub.data.remote.api.InventoryService
import com.tickethub.data.remote.api.PurchaseService
import com.tickethub.data.remote.api.TicketService
import com.tickethub.data.remote.apiCall
import com.tickethub.data.remote.toApiException
import com.tickethub.data.remote.dto.ChangePasswordRequestDto
import com.tickethub.data.remote.dto.CreateCheckoutSessionRequestDto
import com.tickethub.data.remote.dto.CreateReservationRequestDto
import com.tickethub.data.remote.dto.ForgotPasswordRequestDto
import com.tickethub.data.remote.dto.LoginRequestDto
import com.tickethub.data.remote.dto.RefreshTokenRequestDto
import com.tickethub.data.remote.dto.RegisterBuyerRequestDto
import com.tickethub.data.remote.dto.ResetPasswordRequestDto
import com.tickethub.data.remote.dto.ValidateTicketRequestDto
import com.tickethub.data.toDomain
import com.tickethub.data.toDto
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.EventFilter
import com.tickethub.domain.model.EventStatus
import com.tickethub.domain.model.ReservationRequestItem
import com.tickethub.domain.model.Role
import com.tickethub.domain.model.TicketStatus
import com.tickethub.domain.model.User
import com.tickethub.domain.model.requireValidPassword
import com.tickethub.domain.repository.AuthRepository
import com.tickethub.domain.repository.ROLE_NOT_SUPPORTED
import com.tickethub.domain.repository.EventRepository
import com.tickethub.domain.repository.PurchaseRepository
import com.tickethub.domain.repository.ReservationRepository
import com.tickethub.domain.repository.TicketRepository
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RemoteAuthRepository(
    private val api: IdentityService,
    private val tokens: TokenHolder,
    private val refresher: TokenRefresher,
    /** Outlives screens: the logout revocation must finish even if the caller's scope is cancelled. */
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val onClearLocalCache: () -> Unit = {},
) : AuthRepository {
    override suspend fun register(
        name: String,
        email: String,
        password: String,
        phone: String?,
        birthDate: String?,
        acceptedTerms: Boolean?,
    ): User {
        requireValidPassword(password, field = "password")
        return apiCall {
            api.register(RegisterBuyerRequestDto(name, email, password, phone, birthDate, acceptedTerms))
        }.toDomain()
    }

    override suspend fun login(email: String, password: String, allowedRoles: Set<Role>): User {
        val response = apiCall { api.login(LoginRequestDto(email, password)) }
        val user = response.user.toDomain()
        if (user.role !in allowedRoles) {
            // Checked before saving anything, so a crash here cannot leave this session on the device.
            revokeQuietly(response.refreshToken)
            throw ApiException(null, ROLE_NOT_SUPPORTED, "Esta aplicación es para compradores, personal y organizadores")
        }
        onClearLocalCache()
        tokens.set(Tokens(response.accessToken, response.refreshToken)) // saved on TokenHolder's background thread
        return user
    }

    override fun hasSession() = tokens.tokens != null

    override val isLoggedIn = tokens.loggedIn

    override suspend fun refresh() = refreshSession(stale = null)

    private suspend fun refreshSession(stale: Tokens?) {
        val result = apiCall { withContext(Dispatchers.IO) { refresher.refresh(stale) } }
        when (result) {
            is RefreshResult.Refreshed -> Unit
            is RefreshResult.Rejected -> throw result.response.toApiException()
            RefreshResult.NoSession -> throw noSession()
        }
    }

    override suspend fun logout() {
        onClearLocalCache()
        val refreshToken = tokens.tokens?.refreshToken ?: return
        // Local first: if the app dies during the request, the user is still logged out.
        tokens.clear()
        appScope.launch { revokeQuietly(refreshToken) }
    }

    /** POST /auth/logout; idempotent on the server, and a network or API error is ignored. */
    private suspend fun revokeQuietly(refreshToken: String) {
        try {
            apiCall { api.logout(RefreshTokenRequestDto(refreshToken)) }
        } catch (_: IOException) {
        } catch (_: ApiException) {
        }
    }

    override suspend fun me() = apiCall { api.me() }.toDomain()

    /**
     * The body carries this device's refresh token so the API keeps this session (me.js keeps that
     * token and revokes every other one). The interceptor does not retry this route: a refresh would
     * rotate that token and a retried body would carry the revoked one. Instead, on 401 UNAUTHORIZED
     * (expired access token) the session is refreshed here and the body is rebuilt with the new pair.
     * 401 INVALID_CREDENTIALS (wrong current password) is thrown as is, without a refresh.
     *
     * Known limit (accepted, no lock on purpose): the interceptor reads the session again when it
     * sends the PUT. If another request rotates the tokens between building the body and sending it,
     * the body may carry a refresh token that was just revoked. The API then keeps that dead token
     * and revokes the live one, so this device has to log in again. It needs the access token to
     * expire in that same instant, so it is very unlikely.
     */
    override suspend fun changePassword(currentPassword: String, newPassword: String) {
        requireValidPassword(newPassword, field = "newPassword")
        val sent = tokens.tokens ?: throw noSession()
        val error = changePasswordError(currentPassword, newPassword, sent.refreshToken) ?: return
        if (error.httpStatus != 401 || error.code != "UNAUTHORIZED") throw error

        refreshSession(stale = sent)
        val current = tokens.tokens ?: throw noSession()
        changePasswordError(currentPassword, newPassword, current.refreshToken)?.let { throw it }
    }

    /** Sends PUT /users/me/password; null on 204, else the API error. */
    private suspend fun changePasswordError(currentPassword: String, newPassword: String, refreshToken: String) =
        apiCall {
            val response = api.changePassword(ChangePasswordRequestDto(currentPassword, newPassword, refreshToken))
            if (response.isSuccessful) null else response.toApiException()
        }

    override suspend fun forgotPassword(email: String): String =
        apiCall { api.forgotPassword(ForgotPasswordRequestDto(email)) }.message

    override suspend fun resetPassword(email: String, token: String, newPassword: String) {
        requireValidPassword(newPassword, field = "newPassword")
        val error = apiCall {
            val response = api.resetPassword(ResetPasswordRequestDto(email, token, newPassword))
            if (response.isSuccessful) null else response.toApiException()
        }
        if (error != null) throw error
    }

    private fun noSession() =
        ApiException(null, "UNAUTHORIZED", "Sesión no válida o expirada, inicie sesión de nuevo")
}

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

    override suspend fun organizerEvents(status: EventStatus?, page: Int, pageSize: Int) =
        apiCall { catalog.organizerEvents(status, page, pageSize) }.toDomain { it.toDomain() }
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
    override suspend fun createCheckoutSession(reservationId: Long) =
        apiCall { api.createCheckoutSession(CreateCheckoutSessionRequestDto(reservationId)) }.toDomain()

    override suspend fun verifyCheckoutSession(sessionId: String) =
        apiCall { api.verifyCheckoutSession(sessionId) }.toDomain()

    override suspend fun myPurchases(page: Int, pageSize: Int) =
        apiCall { api.myPurchases(page, pageSize) }.toDomain { it.toDomain() }

    override suspend fun getPurchase(purchaseId: Long) = apiCall { api.getPurchase(purchaseId) }.toDomain()

    override suspend fun getEventSales(eventId: Long) = apiCall { api.getEventSales(eventId) }.toDomain()
}

class RemoteTicketRepository(private val api: TicketService) : TicketRepository {
    override suspend fun myTickets(status: TicketStatus?, eventId: Long?, page: Int, pageSize: Int) =
        apiCall { api.myTickets(status, eventId, page, pageSize) }.toDomain { it.toDomain() }

    override suspend fun getTicket(ticketId: String) = apiCall { api.getTicket(ticketId) }.toDomain()

    override suspend fun getTicketQr(ticketId: String): ByteArray =
        apiCall { withContext(Dispatchers.IO) { api.getTicketQr(ticketId).use { it.bytes() } } }

    override suspend fun validateTicket(eventId: Long, qrToken: String) =
        apiCall { api.validate(ValidateTicketRequestDto(eventId, qrToken)) }.toDomain()
}
