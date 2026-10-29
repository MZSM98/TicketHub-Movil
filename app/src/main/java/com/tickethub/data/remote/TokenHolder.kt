package com.tickethub.data.remote

import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
 *
 * Saves run on [saveExecutor] (one background thread by default, so they keep their order and
 * never block the caller, which may be the main thread).
 */
class TokenHolder(
    private val store: SessionStore? = null,
    private val saveExecutor: Executor = Executors.newSingleThreadExecutor { Thread(it, "session-store").apply { isDaemon = true } },
) {
    private val current = AtomicReference<Tokens?>(store?.load())
    private val saveLock = Any()
    private val loggedInState = MutableStateFlow(current.get() != null)

    val tokens: Tokens? get() = current.get()

    /** False once the session is cleared: logout, or the server rejected the refresh. */
    val loggedIn: StateFlow<Boolean> = loggedInState.asStateFlow()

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

    /** Publishes and queues a save of whatever is current now; the lock keeps both in change order. */
    private fun persist() {
        synchronized(saveLock) {
            val snapshot = current.get()
            loggedInState.value = snapshot != null
            val store = store ?: return
            saveExecutor.execute { store.save(snapshot) }
        }
    }
}
