package com.tickethub.data

import com.tickethub.data.remote.Tokens
import com.tickethub.data.repository.RemoteAuthRepository
import com.tickethub.data.repository.RemoteEventRepository
import com.tickethub.data.repository.RemoteTicketRepository
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthRefreshTest {
    private val t = TestServer()
    private val tickets = RemoteTicketRepository(t.client.create())
    private val auth = RemoteAuthRepository(t.client.create(), t.tokens, t.client.refresher)
    private val refreshCalls = AtomicInteger()
    private val requests = CopyOnWriteArrayList<RecordedRequest>()

    @After
    fun tearDown() = t.close()

    /** tickets/me accepts only [validAccess]; auth/refresh answers [refreshAnswer]. */
    private fun serve(validAccess: String, refreshAnswer: (RecordedRequest) -> MockResponse) {
        t.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                return when (request.url.encodedPath) {
                    "/api/v1/auth/refresh" -> {
                        refreshCalls.incrementAndGet()
                        refreshAnswer(request)
                    }
                    "/api/v1/tickets/me" ->
                        if (request.headers["Authorization"] == "Bearer $validAccess") json(200, EMPTY_TICKET_PAGE)
                        else json(401, UNAUTHORIZED)
                    "/api/v1/events" -> json(200, """{"items":[],"page":1,"pageSize":20,"totalItems":0,"totalPages":0}""")
                    else -> json(404, """{"code":"NOT_FOUND","message":"Recurso no encontrado"}""")
                }
            }
        }
    }

    private fun rotatingRefresh(request: RecordedRequest): MockResponse =
        if (request.body!!.utf8().contains("\"refresh-1\"")) json(200, tokenPairJson("access-2", "refresh-2"))
        else json(401, INVALID_REFRESH) // a rotated (revoked) refresh token

    @Test
    fun `401 refreshes once, stores the rotated pair and retries with the new token`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        serve(validAccess = "access-2", ::rotatingRefresh)

        tickets.myTickets()

        assertEquals(Tokens("access-2", "refresh-2"), t.tokens.tokens)
        assertEquals(1, refreshCalls.get())
        assertEquals(listOf("Bearer access-1", null, "Bearer access-2"), requests.map { it.headers["Authorization"] })
    }

    @Test
    fun `concurrent 401s share a single refresh`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        serve(validAccess = "access-2") { request ->
            Thread.sleep(300) // keep the lock busy while the other calls get their 401
            rotatingRefresh(request)
        }

        (1..5).map { async(Dispatchers.IO) { tickets.myTickets() } }.awaitAll()

        assertEquals(1, refreshCalls.get())
        assertEquals(Tokens("access-2", "refresh-2"), t.tokens.tokens)
    }

    @Test
    fun `rejected refresh clears the session and does not loop`() = runBlocking {
        t.tokens.set(Tokens("access-1", "revoked"))
        serve(validAccess = "access-2", ::rotatingRefresh)

        val e = expectApiException { tickets.myTickets() }

        assertEquals(401, e.httpStatus)
        assertEquals("INVALID_REFRESH_TOKEN", e.code)
        assertNull(t.tokens.tokens)
        assertEquals(2, requests.size) // tickets/me + auth/refresh, no retry
    }

    @Test
    fun `second 401 after a refresh is returned, not retried again`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        serve(validAccess = "never", ::rotatingRefresh)

        val e = expectApiException { tickets.myTickets() }

        assertEquals("UNAUTHORIZED", e.code)
        assertEquals(1, refreshCalls.get())
        assertEquals(3, requests.size)
    }

    @Test
    fun `suspended account 403 from refresh is passed on`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        serve(validAccess = "access-2") { json(403, SUSPENDED) }

        val e = expectApiException { tickets.myTickets() }

        assertEquals(403, e.httpStatus)
        assertEquals("ACCOUNT_SUSPENDED", e.code)
    }

    @Test
    fun `bearer only on routes that require auth`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        serve(validAccess = "access-1", ::rotatingRefresh)

        RemoteEventRepository(t.client.create(), t.client.create()).listEvents()
        tickets.myTickets()

        assertNull(t.server.takeRequest(1, TimeUnit.SECONDS)!!.headers["Authorization"])
        assertEquals("Bearer access-1", t.server.takeRequest(1, TimeUnit.SECONDS)!!.headers["Authorization"])
    }

    @Test
    fun `explicit refresh rotates both tokens`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        serve(validAccess = "access-2", ::rotatingRefresh)

        auth.refresh()

        assertEquals(Tokens("access-2", "refresh-2"), t.tokens.tokens)
    }

    @Test
    fun `explicit refresh without a session is an ApiException`() = runBlocking {
        val e = expectApiException { auth.refresh() }

        assertEquals("UNAUTHORIZED", e.code)
        assertNull(e.httpStatus)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `malformed 200 from refresh fails the call with IOException and keeps the session`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        serve(validAccess = "access-2") { json(200, """{"accessToken":42}""") }

        val e = try {
            tickets.myTickets()
            null
        } catch (e: IOException) {
            e
        }

        assertTrue(e?.message, e?.message == "Invalid /auth/refresh response")
        assertEquals(Tokens("access-1", "refresh-1"), t.tokens.tokens)
        assertEquals(2, requests.size)
    }
}
