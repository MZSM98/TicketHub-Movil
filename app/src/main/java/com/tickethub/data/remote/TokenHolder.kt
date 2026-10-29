package com.tickethub.data.remote

import java.util.concurrent.atomic.AtomicReference

/** Access + refresh token, always replaced together (refresh rotates both). */
data class Tokens(val accessToken: String, val refreshToken: String)

/** Keeps the session across process restarts. Implementations never throw. */
interface SessionStore {
    /** The saved session, or null if there is none or it cannot be read. */
    fun load(): Tokens?

    /** Saves [tokens], or deletes the saved session when null. */
    fun save(tokens: Tokens?)
}

/**
 * The current session. It starts from [store] (if any) and every change is saved there, so
 * logout and a rejected refresh (both clear it) also delete the saved copy.
 */
class TokenHolder(private val store: SessionStore? = null) {
    private val current = AtomicReference<Tokens?>(store?.load())
    private val saveLock = Any()

    val tokens: Tokens? get() = current.get()

    fun set(tokens: Tokens) {
        current.set(tokens)
        persist()
    }

    fun clear() {
        current.set(null)
        persist()
    }

    /**
     * Replaces the session only if it is still the same [expected] instance (identity, not equals),
     * so a slow refresh cannot bring back a session that was logged out or overwrite a new login.
     */
    fun compareAndSet(expected: Tokens, update: Tokens?): Boolean =
        current.compareAndSet(expected, update).also { if (it) persist() }

    /** Saves whatever is current now, so concurrent changes cannot leave an older value saved last. */
    private fun persist() {
        val store = store ?: return
        synchronized(saveLock) { store.save(current.get()) }
    }
}
