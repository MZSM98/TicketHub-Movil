package com.tickethub.data.remote.api

/**
 * Marks a service method whose contract route needs `bearerAuth`. Only these requests get the
 * `Authorization` header. Routes with `security: []` (or where the token is optional, like
 * `GET /events/{eventId}`) are left without it.
 *
 * @property refreshOn401 when true, a 401 refreshes the session and the same request is sent again.
 *   Set it to false when the request body depends on the session (the caller then handles the 401).
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class RequiresAuth(val refreshOn401: Boolean = true)
