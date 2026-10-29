package com.tickethub.data.remote

import com.tickethub.data.remote.api.IdentityService
import com.tickethub.data.remote.dto.RefreshTokenRequestDto
import java.io.IOException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

sealed interface RefreshResult {
    data class Refreshed(val accessToken: String) : RefreshResult

    /** The API rejected the refresh; [response] holds its error body (401 INVALID_REFRESH_TOKEN, 403 ACCOUNT_SUSPENDED...). */
    data class Rejected(val response: retrofit2.Response<*>) : RefreshResult

    /** There is no session, or it was logged out or replaced by another login while the refresh ran. */
    data object NoSession : RefreshResult
}

/**
 * Runs `POST /auth/refresh`, one at a time. Blocking: call it from an OkHttp thread or Dispatchers.IO.
 *
 * [stale] is the session (the exact [Tokens] instance) whose access token just failed; null means
 * "refresh whatever session is current". If [stale] is no longer the current session:
 * - when this refresher itself rotated [stale] into the current one, the new token is reused and no
 *   second refresh is sent (the old refresh token is revoked after rotation);
 * - otherwise (logout, or a login of the same or another user) the result is [RefreshResult.NoSession],
 *   so a request from the old session is never resent with the new session's token.
 *
 * The new pair is stored, or the session cleared, only if the session is still the one the refresh
 * started with. If a logout or login won meanwhile, the pair just rotated is unused, so its refresh
 * token is revoked with `POST /auth/logout` (best effort, errors ignored).
 *
 * @throws IOException on a network error, or when a 2xx answer has no valid token pair
 *   (an IOException is what OkHttp interceptors may throw without crashing the call).
 */
class TokenRefresher(private val tokens: TokenHolder, private val identity: () -> IdentityService) {
    private val lock = ReentrantLock()

    /** Last rotation done here: [Pair.first] was replaced by [Pair.second]. Guarded by [lock]. */
    private var lastRotation: Pair<Tokens, Tokens>? = null

    fun refresh(stale: Tokens?): RefreshResult {
        var unusedRefreshToken: String? = null
        val result = lock.withLock { refreshLocked(stale) { unusedRefreshToken = it } }
        // Outside the lock: a slow revocation must not hold back other callers waiting to refresh.
        unusedRefreshToken?.let(::revokeQuietly)
        return result
    }

    /** Must hold [lock]. Reports a rotated pair that lost the race through [unused]. */
    private fun refreshLocked(stale: Tokens?, unused: (String) -> Unit): RefreshResult {
        val current = tokens.tokens ?: return RefreshResult.NoSession
        if (stale != null && stale !== current) {
            val rotation = lastRotation
            return if (rotation != null && rotation.first === stale && rotation.second === current) {
                RefreshResult.Refreshed(current.accessToken)
            } else {
                RefreshResult.NoSession
            }
        }
        val response = try {
            identity().refresh(RefreshTokenRequestDto(current.refreshToken)).execute()
        } catch (e: IllegalArgumentException) { // SerializationException: body is not a token pair
            throw IOException("Invalid /auth/refresh response", e)
        }
        if (response.isSuccessful) {
            val pair = response.body() ?: throw IOException("Empty /auth/refresh response")
            val next = Tokens(pair.accessToken, pair.refreshToken)
            if (!tokens.compareAndSet(current, next)) {
                unused(next.refreshToken)
                return RefreshResult.NoSession
            }
            lastRotation = current to next
            return RefreshResult.Refreshed(next.accessToken)
        }
        // 401: the refresh token is unknown, expired or revoked, so the session is over.
        // Other errors (403 suspended, 503...) are only passed on to the caller.
        if (response.code() == 401) tokens.compareAndSet(current, null)
        return RefreshResult.Rejected(response)
    }

    /** One `POST /auth/logout` attempt; the caller never sees its result (the API answers 204 even for unknown tokens). */
    private fun revokeQuietly(refreshToken: String) {
        try {
            identity().revoke(RefreshTokenRequestDto(refreshToken)).execute().errorBody()?.close()
        } catch (_: IOException) {
        } catch (_: RuntimeException) {
        }
    }
}
