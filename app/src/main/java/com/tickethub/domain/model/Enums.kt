package com.tickethub.domain.model

// Values mirror the enums in the OpenAPI contracts (tickethub-api/contracts).

enum class Role { BUYER, STAFF, ORGANIZER, ADMIN }

enum class UserStatus { ACTIVE, SUSPENDED }

enum class EventCategory { CONCERT, RECITAL, FESTIVAL, THEATER, SPORTS, OTHER }

enum class AgeRestriction { ALL_AGES, AGE_13_PLUS, AGE_16_PLUS, AGE_18_PLUS }

enum class EventStatus { DRAFT, PUBLISHED, CANCELLED }

enum class ZoneType { NUMBERED, GENERAL }

enum class SeatStatus { AVAILABLE, RESERVED, SOLD }

enum class ReservationStatus { ACTIVE, CONFIRMED, CANCELLED, EXPIRED }

enum class PurchaseStatus { CHECKOUT_PENDING, PAID, DECLINED }

enum class TicketIssuance { ISSUED, PENDING }

enum class TicketStatus { VALID, USED, CANCELLED }

/** Only currency in the contracts. */
enum class Currency { MXN }
