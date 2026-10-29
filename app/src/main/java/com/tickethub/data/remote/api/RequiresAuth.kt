package com.tickethub.data.remote.api

/**
 * Marks a service method whose contract route needs `bearerAuth`. Only these requests get the
 * `Authorization` header and the refresh-on-401 retry. Routes with `security: []` (or where the
 * token is optional, like `GET /events/{eventId}`) are left without it.
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class RequiresAuth
