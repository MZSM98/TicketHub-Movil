package com.tickethub.data.remote

import okhttp3.Interceptor
import okhttp3.logging.HttpLoggingInterceptor

/**
 * Debug builds log every request and response body to Logcat, with the Authorization header
 * and password/token JSON fields masked.
 */
internal fun debugInterceptors(
    logger: HttpLoggingInterceptor.Logger = HttpLoggingInterceptor.Logger.DEFAULT,
): List<Interceptor> = listOf(
    HttpLoggingInterceptor { line -> logger.log(redactSecrets(line)) }.apply {
        redactHeader("Authorization")
        level = HttpLoggingInterceptor.Level.BODY
    },
)
