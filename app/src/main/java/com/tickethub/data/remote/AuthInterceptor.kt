package com.tickethub.data.remote

import com.tickethub.data.remote.api.RequiresAuth
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Invocation

/**
 * For requests to the API host whose service method has [RequiresAuth]:
 * adds `Authorization: Bearer <accessToken>`, and on a 401 (if [RequiresAuth.refreshOn401])
 * refreshes the session once and retries once. If the refresh is rejected, its error response
 * (for example 401 INVALID_REFRESH_TOKEN or 403 ACCOUNT_SUSPENDED) is returned to the caller
 * instead of the first 401.
 */
class AuthInterceptor(
    private val apiUrl: HttpUrl,
    private val tokens: TokenHolder,
    private val refresher: TokenRefresher,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val auth = requiresAuth(request)
        val session = tokens.tokens
        if (auth == null || session == null) return chain.proceed(request)

        val response = chain.proceed(request.withBearer(session.accessToken))
        if (response.code != 401 || !auth.refreshOn401) return response
        // Copy the small error body, then close the 401 before refreshing (closed even if refresh throws).
        val firstBody = try { response.peekBody(MAX_ERROR_BODY) } finally { response.close() }

        return when (val result = refresher.refresh(stale = session)) {
            is RefreshResult.Refreshed -> chain.proceed(request.withBearer(result.accessToken))
            is RefreshResult.Rejected -> result.response.raw().newBuilder()
                .request(request)
                .body(result.response.errorBody() ?: "".toResponseBody())
                .build()
            // Logged out (or another login) while refreshing: answer as the API did, without a retry.
            RefreshResult.NoSession -> response.newBuilder().body(firstBody).build()
        }
    }

    private fun requiresAuth(request: Request): RequiresAuth? {
        val url = request.url
        val sameHost = url.scheme == apiUrl.scheme && url.host == apiUrl.host && url.port == apiUrl.port
        if (!sameHost) return null
        return request.tag(Invocation::class.java)?.method()?.getAnnotation(RequiresAuth::class.java)
    }

    private fun Request.withBearer(token: String) = newBuilder().header("Authorization", "Bearer $token").build()

    private companion object {
        const val MAX_ERROR_BODY = 64L * 1024
    }
}
