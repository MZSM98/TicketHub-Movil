package com.tickethub.data

import com.tickethub.data.remote.Tokens
import com.tickethub.data.repository.RemoteAuthRepository
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** PUT /users/me/password keeps this device's session (me.js keeps the refresh token sent in the body). */
class ChangePasswordTest {
    private val t = TestServer()
    private val auth = RemoteAuthRepository(t.client.create(), t.tokens, t.client.refresher)
    private val requests = CopyOnWriteArrayList<RecordedRequest>()

    @After
    fun tearDown() = t.close()

    /** The PUT accepts only [validAccess]; a wrong current password gets 401 INVALID_CREDENTIALS. */
    private fun serve(validAccess: String, refreshAnswer: (RecordedRequest) -> MockResponse) {
        t.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                return when (request.url.encodedPath) {
                    "/api/v1/auth/refresh" -> refreshAnswer(request)
                    "/api/v1/users/me/password" -> when {
                        request.headers["Authorization"] != "Bearer $validAccess" -> json(401, UNAUTHORIZED)
                        request.body!!.utf8().contains("\"currentPassword\":\"wrong\"") -> json(401, INVALID_CREDENTIALS)
                        else -> MockResponse(204)
                    }
                    else -> json(404, """{"code":"NOT_FOUND","message":"Recurso no encontrado"}""")
                }
            }
        }
    }

    private fun rotatingRefresh(request: RecordedRequest): MockResponse =
        if (request.body!!.utf8().contains("\"refresh-1\"")) json(200, tokenPairJson("access-2", "refresh-2"))
        else json(401, INVALID_REFRESH)

    private fun RecordedRequest.summary() =
        "${url.encodedPath.removePrefix("/api/v1/")} ${headers["Authorization"]} ${body!!.utf8()}"

    @Test
    fun `expired access token refreshes first and resends the body with the new refresh token`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        serve(validAccess = "access-2", ::rotatingRefresh)

        auth.changePassword("Tmp-8f3K2q", "MiNueva!2026")

        assertEquals(Tokens("access-2", "refresh-2"), t.tokens.tokens) // this device keeps its session
        assertEquals(
            listOf(
                """users/me/password Bearer access-1 {"currentPassword":"Tmp-8f3K2q","newPassword":"MiNueva!2026","refreshToken":"refresh-1"}""",
                """auth/refresh null {"refreshToken":"refresh-1"}""",
                """users/me/password Bearer access-2 {"currentPassword":"Tmp-8f3K2q","newPassword":"MiNueva!2026","refreshToken":"refresh-2"}""",
            ),
            requests.map { it.summary() },
        )
    }

    @Test
    fun `wrong current password does not refresh`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        serve(validAccess = "access-1", ::rotatingRefresh)

        val e = expectApiException { auth.changePassword("wrong", "MiNueva!2026") }

        assertEquals(401, e.httpStatus)
        assertEquals("INVALID_CREDENTIALS", e.code)
        assertEquals(Tokens("access-1", "refresh-1"), t.tokens.tokens)
        assertEquals(1, requests.size)
    }

    @Test
    fun `wrong current password after a refresh is not sent a third time`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        serve(validAccess = "access-2", ::rotatingRefresh)

        val e = expectApiException { auth.changePassword("wrong", "MiNueva!2026") }

        assertEquals("INVALID_CREDENTIALS", e.code)
        assertEquals(Tokens("access-2", "refresh-2"), t.tokens.tokens)
        assertEquals(3, requests.size)
    }

    @Test
    fun `rejected refresh ends the session without resending the password`() = runBlocking {
        t.tokens.set(Tokens("access-1", "revoked"))
        serve(validAccess = "access-2", ::rotatingRefresh)

        val e = expectApiException { auth.changePassword("Tmp-8f3K2q", "MiNueva!2026") }

        assertEquals("INVALID_REFRESH_TOKEN", e.code)
        assertEquals(null, t.tokens.tokens)
        assertEquals(listOf("/api/v1/users/me/password", "/api/v1/auth/refresh"), requests.map { it.url.encodedPath })
    }
}
