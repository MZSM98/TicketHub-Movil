package com.tickethub.data.remote

private val SECRET_JSON_FIELD = Regex(
    """("[A-Za-z]*(?:password|Password|token|Token)"\s*:\s*)"(?:[^"\\]|\\.)*"""",
)

/**
 * Masks JSON string fields whose name ends in "password" or "token" (password, currentPassword,
 * newPassword, accessToken, refreshToken, qrToken, signedToken...) in an HTTP log line.
 */
fun redactSecrets(logLine: String): String = SECRET_JSON_FIELD.replace(logLine) { "${it.groupValues[1]}\"██\"" }
