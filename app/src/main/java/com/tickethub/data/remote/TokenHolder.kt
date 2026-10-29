package com.tickethub.data.remote

import java.util.concurrent.atomic.AtomicReference

/** Access + refresh token, always replaced together (refresh rotates both). */
data class Tokens(val accessToken: String, val refreshToken: String)

/** Session tokens kept in memory only; they are lost when the process dies (no persistence yet). */
class TokenHolder {
    private val current = AtomicReference<Tokens?>(null)

    val tokens: Tokens? get() = current.get()

    fun set(tokens: Tokens) = current.set(tokens)

    fun clear() = current.set(null)

    /**
     * Replaces the session only if it is still the same [expected] instance (identity, not equals),
     * so a slow refresh cannot bring back a session that was logged out or overwrite a new login.
     */
    fun compareAndSet(expected: Tokens, update: Tokens?): Boolean = current.compareAndSet(expected, update)
}
