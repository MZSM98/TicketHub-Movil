package com.tickethub.data

import com.tickethub.data.remote.dto.CheckoutSessionDto
import com.tickethub.data.remote.dto.EventAvailabilityDto
import com.tickethub.data.remote.dto.EventDto
import com.tickethub.data.remote.dto.EventSalesDto
import com.tickethub.data.remote.dto.PageDto
import com.tickethub.data.remote.dto.PurchaseDto
import com.tickethub.data.remote.dto.PurchaseResultDto
import com.tickethub.data.remote.dto.ReservationDto
import com.tickethub.data.remote.dto.ReservationItemInputDto
import com.tickethub.data.remote.dto.SeatMapDto
import com.tickethub.data.remote.dto.TicketDto
import com.tickethub.data.remote.dto.UserDto
import com.tickethub.data.remote.dto.ValidationResultDto
import com.tickethub.data.remote.dto.VerifyCheckoutSessionResponseDto
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.CheckoutSession
import com.tickethub.domain.model.DaySales
import com.tickethub.domain.model.Event
import com.tickethub.domain.model.EventAvailability
import com.tickethub.domain.model.EventSales
import com.tickethub.domain.model.Page
import com.tickethub.domain.model.Purchase
import com.tickethub.domain.model.PurchaseResult
import com.tickethub.domain.model.PurchaseStatus
import com.tickethub.domain.model.Reservation
import com.tickethub.domain.model.ReservationItem
import com.tickethub.domain.model.ReservationRequestItem
import com.tickethub.domain.model.Seat
import com.tickethub.domain.model.SeatMap
import com.tickethub.domain.model.SeatRow
import com.tickethub.domain.model.Ticket
import com.tickethub.domain.model.TicketValidation
import com.tickethub.domain.model.User
import com.tickethub.domain.model.Venue
import com.tickethub.domain.model.VerifyCheckoutResult
import com.tickethub.domain.model.ZoneAvailability
import com.tickethub.domain.model.ZoneSales
import java.math.BigDecimal
import java.time.Instant

/** Contract `Money`: a string like "1500.00". BigDecimal keeps the exact value and its two decimals. */
fun String.toMoney(): BigDecimal = BigDecimal(this)

/** Contract `date-time`: ISO-8601 in UTC, for example "2026-12-05T02:00:00Z". */
fun String.toInstant(): Instant = Instant.parse(this)

fun <T, R> PageDto<T>.toDomain(map: (T) -> R) = Page(items.map(map), page, pageSize, totalItems, totalPages)

fun UserDto.toDomain() = User(
    id = id,
    name = name,
    email = email,
    role = role,
    status = status,
    employerId = employerId,
    mustChangePassword = mustChangePassword,
    organizationName = organizationName,
    phone = phone,
    birthDate = birthDate,
    acceptedTermsAt = acceptedTermsAt?.let { runCatching { it.toInstant() }.getOrNull() },
)

fun EventDto.toDomain() = Event(
    id = id,
    title = title,
    description = description,
    category = category,
    startsAt = startsAt.toInstant(),
    status = status,
    posterUrl = posterUrl,
    venue = Venue(venue.id, venue.name, venue.address, venue.city, venue.state, venue.accessNotes),
    doorsOpenAt = doorsOpenAt?.let { runCatching { it.toInstant() }.getOrNull() },
    endsAt = endsAt?.let { runCatching { it.toInstant() }.getOrNull() },
    ageRestriction = ageRestriction,
    lineup = lineup,
    accessPolicy = accessPolicy,
)

fun EventAvailabilityDto.toDomain() = EventAvailability(
    eventId = eventId,
    soldOut = soldOut,
    zones = zones.map {
        ZoneAvailability(it.id, it.name, it.type, it.price.toMoney(), it.currency, it.capacity, it.available, it.soldOut)
    },
)

fun SeatMapDto.toDomain() = SeatMap(
    zoneId = zoneId,
    eventId = eventId,
    name = name,
    price = price.toMoney(),
    currency = currency,
    rows = rows.map { row -> SeatRow(row.rowLabel, row.seats.map { Seat(it.id, it.seatNumber, it.status) }) },
)

fun ReservationRequestItem.toDto() = when (this) {
    is ReservationRequestItem.NumberedSeat -> ReservationItemInputDto(seatId = seatId)
    is ReservationRequestItem.GeneralPlaces -> ReservationItemInputDto(zoneId = zoneId, quantity = quantity)
}

fun ReservationDto.toDomain() = Reservation(
    id = id,
    eventId = eventId,
    status = status,
    purchaseId = purchaseId,
    expiresAt = expiresAt.toInstant(),
    secondsRemaining = secondsRemaining,
    total = total.toMoney(),
    currency = currency,
    items = items.map {
        ReservationItem(it.zoneId, it.zoneName, it.seatId, it.rowLabel, it.seatNumber, it.quantity, it.unitPrice.toMoney())
    },
)

fun PurchaseDto.toDomain() =
    Purchase(id, reservationId, eventId, total.toMoney(), currency, status, failedAttempts, createdAt.toInstant())

fun PurchaseResultDto.toDomain() = PurchaseResult(
    purchase = purchase.toDomain(),
    ticketIssuance = ticketIssuance,
    ticketIds = ticketIds,
)

fun CheckoutSessionDto.toDomain() = CheckoutSession(
    purchaseId = purchaseId,
    reservationId = reservationId,
    checkoutSessionId = checkoutSessionId,
    checkoutUrl = checkoutUrl,
    expiresAt = expiresAt.toInstant(),
    total = total.toMoney(),
    currency = currency,
)

fun VerifyCheckoutSessionResponseDto.toDomain(): VerifyCheckoutResult = when {
    purchase != null && ticketIssuance != null -> VerifyCheckoutResult.Completed(
        PurchaseResult(
            purchase = purchase.toDomain(),
            ticketIssuance = ticketIssuance,
            ticketIds = ticketIds.orEmpty(),
        ),
    )
    status == PurchaseStatus.CHECKOUT_PENDING || purchase?.status == PurchaseStatus.CHECKOUT_PENDING ->
        VerifyCheckoutResult.Pending(purchaseId = purchaseId ?: purchase?.id, status = PurchaseStatus.CHECKOUT_PENDING)
    else -> throw ApiException(null, "INVALID_RESPONSE", "Respuesta inesperada del servidor")
}

fun TicketDto.toDomain() = Ticket(
    id = id,
    purchaseId = purchaseId,
    status = status,
    usedAt = usedAt?.toInstant(),
    signedToken = signedToken,
    accessGate = accessGate ?: zone.accessGate,
    eventId = event.id,
    eventTitle = event.title,
    eventStartsAt = event.startsAt.toInstant(),
    venueName = event.venueName,
    city = event.city,
    zoneName = zone.name,
    zoneType = zone.type,
    rowLabel = seat?.rowLabel,
    seatNumber = seat?.seatNumber,
    issuedAt = issuedAt.toInstant(),
)

fun ValidationResultDto.toDomain() = TicketValidation(
    message = message,
    ticketId = ticket.id,
    zoneName = ticket.zoneName,
    rowLabel = ticket.rowLabel,
    seatNumber = ticket.seatNumber,
    usedAt = ticket.usedAt.toInstant(),
)

fun EventSalesDto.toDomain() = EventSales(
    eventId = eventId,
    currency = currency,
    purchases = purchases,
    ticketsSold = ticketsSold,
    capacity = capacity,
    occupancyRate = when {
        occupancyRate <= 1.0 -> occupancyRate * 100.0
        else -> occupancyRate
    },
    grossRevenue = grossRevenue.toMoney(),
    byZone = byZone.map { z ->
        val resolvedSold = z.sold ?: z.ticketsSold ?: 0
        val rate = when {
            z.occupancyRate != null -> if (z.occupancyRate <= 1.0) z.occupancyRate * 100.0 else z.occupancyRate
            z.capacity > 0 -> resolvedSold * 100.0 / z.capacity
            else -> 0.0
        }
        ZoneSales(
            zoneId = z.zoneId,
            zoneName = z.name ?: z.zoneName.orEmpty(),
            capacity = z.capacity,
            ticketsSold = resolvedSold,
            occupancyRate = rate,
            grossRevenue = (z.revenue ?: z.grossRevenue ?: "0.00").toMoney(),
        )
    },
    byDay = byDay.map { d ->
        DaySales(
            date = d.date,
            purchases = d.purchases,
            ticketsSold = d.ticketsSold,
            grossRevenue = (d.revenue ?: d.grossRevenue ?: "0.00").toMoney(),
        )
    },
)
