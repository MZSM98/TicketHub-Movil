package com.tickethub.domain.model

/** identity.yaml RegisterBuyerRequest `name`: 1..120 characters after trimming. */
const val NAME_MAX_LENGTH = 120

/** identity.yaml `Email`: maxLength 255. */
const val EMAIL_MAX_LENGTH = 255

/** Same check as the API (services/common/src/http.js EMAIL_RE), applied to the trimmed value. */
private val EMAIL_REGEX = Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""")

fun isValidEmail(email: String): Boolean = email.length <= EMAIL_MAX_LENGTH && EMAIL_REGEX.matches(email)
