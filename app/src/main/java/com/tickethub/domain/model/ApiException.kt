package com.tickethub.domain.model

/**
 * Error with the common API body `{ code, message, details? }`.
 * Branch on [code] (for example `SEAT_UNAVAILABLE`), never on [message]; [message] is
 * Spanish text ready to show in the UI.
 *
 * @property httpStatus HTTP status of the API answer, or null when the app raised the error
 *   itself (invalid response body, no session, password checked before sending).
 * @property details `details` as plain Kotlin values: Map, List, String, Long, Double, Boolean or null.
 */
class ApiException(
    val httpStatus: Int?,
    val code: String,
    override val message: String,
    val details: Map<String, Any?>? = null,
) : Exception(message)
