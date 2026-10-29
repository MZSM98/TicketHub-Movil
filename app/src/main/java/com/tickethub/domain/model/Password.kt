package com.tickethub.domain.model

/** identity.yaml `Password`: at least 8 characters and at most 72 bytes in UTF-8 (bcrypt limit). */
const val PASSWORD_MIN_LENGTH = 8
const val PASSWORD_MAX_BYTES = 72

/** Same values as the API `issue` field in a VALIDATION_ERROR. */
enum class PasswordIssue(val apiIssue: String) {
    TOO_SHORT("too_short"),
    TOO_LONG("too_long"),
}

/**
 * Returns what is wrong with a new password, or null if the API will accept it.
 * The maximum is in bytes: "á" or "ñ" take 2 bytes each, so they allow fewer than 72 characters.
 */
fun validatePassword(password: String): PasswordIssue? = when {
    password.length < PASSWORD_MIN_LENGTH -> PasswordIssue.TOO_SHORT
    password.toByteArray(Charsets.UTF_8).size > PASSWORD_MAX_BYTES -> PasswordIssue.TOO_LONG
    else -> null
}

/**
 * Throws the same VALIDATION_ERROR the API would answer, before sending the request.
 * [field] is the request field name, for example `password` or `newPassword`.
 */
fun requireValidPassword(password: String, field: String) {
    val issue = validatePassword(password) ?: return
    val message = when (issue) {
        PasswordIssue.TOO_SHORT -> "La contraseña debe tener al menos $PASSWORD_MIN_LENGTH caracteres"
        PasswordIssue.TOO_LONG -> "La contraseña es demasiado larga"
    }
    throw ApiException(
        httpStatus = null,
        code = "VALIDATION_ERROR",
        message = message,
        details = mapOf("fields" to listOf(mapOf("field" to field, "issue" to issue.apiIssue))),
    )
}
