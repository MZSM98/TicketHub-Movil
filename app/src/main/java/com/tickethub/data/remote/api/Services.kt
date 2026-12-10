package com.tickethub.data.remote.api

import com.tickethub.data.remote.dto.ChangePasswordRequestDto
import com.tickethub.data.remote.dto.CheckoutSessionDto
import com.tickethub.data.remote.dto.CreateCheckoutSessionRequestDto
import com.tickethub.data.remote.dto.CreateReservationRequestDto
import com.tickethub.data.remote.dto.EventAvailabilityDto
import com.tickethub.data.remote.dto.EventDto
import com.tickethub.data.remote.dto.EventSalesDto
import com.tickethub.data.remote.dto.ForgotPasswordRequestDto
import com.tickethub.data.remote.dto.ForgotPasswordResponseDto
import com.tickethub.data.remote.dto.LoginRequestDto
import com.tickethub.data.remote.dto.LoginResponseDto
import com.tickethub.data.remote.dto.PageDto
import com.tickethub.data.remote.dto.PurchaseDto
import com.tickethub.data.remote.dto.RefreshTokenRequestDto
import com.tickethub.data.remote.dto.RegisterBuyerRequestDto
import com.tickethub.data.remote.dto.ReservationDto
import com.tickethub.data.remote.dto.ResetPasswordRequestDto
import com.tickethub.data.remote.dto.SeatMapDto
import com.tickethub.data.remote.dto.TicketDto
import com.tickethub.data.remote.dto.TokenPairDto
import com.tickethub.data.remote.dto.UserDto
import com.tickethub.data.remote.dto.ValidateTicketRequestDto
import com.tickethub.data.remote.dto.ValidationResultDto
import com.tickethub.data.remote.dto.VerifyCheckoutSessionResponseDto
import com.tickethub.domain.model.EventCategory
import com.tickethub.domain.model.EventStatus
import com.tickethub.domain.model.TicketStatus
import okhttp3.ResponseBody
import retrofit2.Call
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

// Client routes of the API Gateway used by the app. Paths are relative to BuildConfig.BASE_URL
// (".../api/v1/"), so they must not start with "/". @RequiresAuth = the contract route needs bearerAuth.

/** identity.yaml */
interface IdentityService {
    @POST("auth/register")
    suspend fun register(@Body body: RegisterBuyerRequestDto): UserDto

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequestDto): LoginResponseDto

    /** Blocking [Call]: it runs inside the OkHttp interceptor that retries a 401 (see TokenRefresher). */
    @POST("auth/refresh")
    fun refresh(@Body body: RefreshTokenRequestDto): Call<TokenPairDto>

    /** 204 No Content. Public: the refresh token is the credential. */
    @POST("auth/logout")
    suspend fun logout(@Body body: RefreshTokenRequestDto): Response<Unit>

    /** Same route as [logout], blocking: TokenRefresher revokes an unused rotated token with it. */
    @POST("auth/logout")
    fun revoke(@Body body: RefreshTokenRequestDto): Call<Unit>

    @POST("auth/forgot-password")
    suspend fun forgotPassword(@Body body: ForgotPasswordRequestDto): ForgotPasswordResponseDto

    @POST("auth/reset-password")
    suspend fun resetPassword(@Body body: ResetPasswordRequestDto): Response<Unit>

    @RequiresAuth
    @GET("users/me")
    suspend fun me(): UserDto

    /**
     * 204 No Content. No automatic refresh on 401: the body carries this device's refresh token, which
     * a refresh would rotate, so RemoteAuthRepository.changePassword refreshes and rebuilds the body itself.
     */
    @RequiresAuth(refreshOn401 = false)
    @PUT("users/me/password")
    suspend fun changePassword(@Body body: ChangePasswordRequestDto): Response<Unit>
}

/** catalog.yaml */
interface CatalogService {
    /** Dates are ISO-8601 UTC strings, for example "2026-11-01T00:00:00Z". */
    @GET("events")
    suspend fun listEvents(
        @Query("q") q: String? = null,
        @Query("category") category: EventCategory? = null,
        @Query("city") city: String? = null,
        @Query("venueId") venueId: Long? = null,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
        @Query("page") page: Int? = null,
        @Query("pageSize") pageSize: Int? = null,
    ): PageDto<EventDto>

    /** Token optional in the contract; only the owner organizer or an ADMIN gains from it, so the app sends none. */
    @GET("events/{eventId}")
    suspend fun getEvent(@Path("eventId") eventId: Long): EventDto

    /** STAFF only. A plain array, not a page. */
    @RequiresAuth
    @GET("staff/events")
    suspend fun staffEvents(): List<EventDto>

    /** ORGANIZER only. */
    @RequiresAuth
    @GET("organizer/events")
    suspend fun organizerEvents(
        @Query("status") status: EventStatus? = null,
        @Query("page") page: Int? = null,
        @Query("pageSize") pageSize: Int? = null,
    ): PageDto<EventDto>
}

/** inventory.yaml */
interface InventoryService {
    @GET("events/{eventId}/availability")
    suspend fun getAvailability(@Path("eventId") eventId: Long): EventAvailabilityDto

    @GET("zones/{zoneId}/seats")
    suspend fun getSeatMap(@Path("zoneId") zoneId: Long): SeatMapDto

    @RequiresAuth
    @POST("reservations")
    suspend fun createReservation(@Body body: CreateReservationRequestDto): ReservationDto

    @RequiresAuth
    @GET("reservations/active")
    suspend fun getActiveReservation(): ReservationDto

    @RequiresAuth
    @GET("reservations/{reservationId}")
    suspend fun getReservation(@Path("reservationId") reservationId: Long): ReservationDto

    @RequiresAuth
    @POST("reservations/{reservationId}/cancel")
    suspend fun cancelReservation(@Path("reservationId") reservationId: Long): ReservationDto
}

/** purchase.yaml */
interface PurchaseService {
    @RequiresAuth
    @POST("purchases/checkout-session")
    suspend fun createCheckoutSession(@Body body: CreateCheckoutSessionRequestDto): CheckoutSessionDto

    @RequiresAuth
    @POST("purchases/checkout-session/{sessionId}/verify")
    suspend fun verifyCheckoutSession(@Path("sessionId") sessionId: String): VerifyCheckoutSessionResponseDto

    @RequiresAuth
    @GET("purchases/me")
    suspend fun myPurchases(
        @Query("page") page: Int? = null,
        @Query("pageSize") pageSize: Int? = null,
    ): PageDto<PurchaseDto>

    @RequiresAuth
    @GET("purchases/{purchaseId}")
    suspend fun getPurchase(@Path("purchaseId") purchaseId: Long): PurchaseDto

    /** ORGANIZER only. */
    @RequiresAuth
    @GET("events/{eventId}/sales")
    suspend fun getEventSales(@Path("eventId") eventId: Long): EventSalesDto
}

/** ticket.yaml */
interface TicketService {
    @RequiresAuth
    @GET("tickets/me")
    suspend fun myTickets(
        @Query("status") status: TicketStatus? = null,
        @Query("eventId") eventId: Long? = null,
        @Query("page") page: Int? = null,
        @Query("pageSize") pageSize: Int? = null,
    ): PageDto<TicketDto>

    @RequiresAuth
    @GET("tickets/{ticketId}")
    suspend fun getTicket(@Path("ticketId") ticketId: String): TicketDto

    @RequiresAuth
    @GET("tickets/{ticketId}/qr")
    suspend fun getTicketQr(@Path("ticketId") ticketId: String): ResponseBody

    /** STAFF only. */
    @RequiresAuth
    @POST("tickets/validate")
    suspend fun validate(@Body body: ValidateTicketRequestDto): ValidationResultDto
}
