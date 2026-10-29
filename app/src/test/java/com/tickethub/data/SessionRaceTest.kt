package com.tickethub.data

import com.tickethub.data.remote.ApiClient
import com.tickethub.data.remote.Tokens
import com.tickethub.data.remote.dto.RefreshTokenRequestDto
import com.tickethub.data.repository.RemoteAuthRepository
import com.tickethub.data.repository.RemoteTicketRepository
import com.tickethub.domain.model.ApiException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A logout or login that happens while a request or its refresh is in flight wins over them. */
class SessionRaceTest {
    private val t = TestServer()
    private val tickets = RemoteTicketRepository(t.client.create())
    /** Runs the logout revocation; [revokedTokens] waits for it, since logout no longer does. */
    private val appJob = SupervisorJob()
    private val auth = RemoteAuthRepository(t.client.create(), t.tokens, t.client.refresher, CoroutineScope(appJob + Dispatchers.IO))
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private val refreshArrived = CountDownLatch(1)
    private val releaseRefresh = CountDownLatch(1)
    private var logoutAnswer = MockResponse(204)
    private val logoutArrived = CountDownLatch(1)

    @After
    fun tearDown() = t.close()

    /** auth/refresh waits for [releaseRefresh], then answers [refreshAnswer]. tickets/me always says 401. */
    private fun serve(refreshAnswer: MockResponse) {
        t.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                return when (request.url.encodedPath) {
                    "/api/v1/auth/refresh" -> {
                        refreshArrived.countDown()
                        releaseRefresh.await(5, TimeUnit.SECONDS)
                        refreshAnswer
                    }
                    "/api/v1/auth/logout" -> {
                        logoutArrived.countDown()
                        logoutAnswer
                    }
                    "/api/v1/auth/login" -> json(200, loginJson("access-new", "refresh-new"))
                    "/api/v1/tickets/me" -> json(401, UNAUTHORIZED)
                    else -> json(404, """{"code":"NOT_FOUND","message":"Recurso no encontrado"}""")
                }
            }
        }
    }

    /** Starts tickets/me (401 -> refresh), runs [meanwhile] while the refresh is held, then lets it finish. */
    private fun raceWithRefresh(meanwhile: suspend () -> Unit): ApiException = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        val call = async(Dispatchers.IO) { expectApiException { tickets.myTickets() } }
        withContext(Dispatchers.IO) { assertTrue(refreshArrived.await(5, TimeUnit.SECONDS)) }

        meanwhile()
        releaseRefresh.countDown()

        val e = call.await()
        assertEquals(1, requests.count { it.url.encodedPath == "/api/v1/tickets/me" }) // no retry under the new state
        e
    }

    @Test
    fun `logout during a refresh is not undone by it`() {
        serve(json(200, tokenPairJson("access-2", "refresh-2")))

        val e = raceWithRefresh { auth.logout() }

        assertEquals("UNAUTHORIZED", e.code)
        assertNull(t.tokens.tokens)
        // The user's own logout and the revocation of the pair the refresh rotated meanwhile. The
        // logout revocation runs in the app scope, so the two may reach the server in either order.
        assertEquals(listOf("refresh-1", "refresh-2"), revokedTokens().sorted())
    }

    @Test
    fun `login during a refresh is not overwritten by it`() {
        serve(json(200, tokenPairJson("access-2", "refresh-2")))

        val e = raceWithRefresh { auth.login("ana.lopez@example.com", "S3gura!2026", ANY_ROLE) }

        assertEquals("UNAUTHORIZED", e.code)
        assertEquals(Tokens("access-new", "refresh-new"), t.tokens.tokens)
        assertEquals(listOf("refresh-2"), revokedTokens()) // the unused rotated token, not the new session
    }

    @Test
    fun `failed revocation of the rotated token does not affect the caller or the new session`() {
        serve(json(200, tokenPairJson("access-2", "refresh-2")))
        logoutAnswer = json(503, """{"code":"SERVICE_UNAVAILABLE","message":"Servicio temporalmente inactivo"}""")

        val e = raceWithRefresh { auth.login("ana.lopez@example.com", "S3gura!2026", ANY_ROLE) }

        assertEquals("UNAUTHORIZED", e.code) // same answer as when the revocation succeeds
        assertEquals(Tokens("access-new", "refresh-new"), t.tokens.tokens)
        assertEquals(listOf("refresh-2"), revokedTokens()) // tried once, no loop
    }

    @Test
    fun `slow revocation does not hold back a waiting refresh`() = runBlocking {
        serve(json(200, tokenPairJson("access-2", "refresh-2")))
        logoutAnswer = MockResponse.Builder().code(204).headersDelay(3, TimeUnit.SECONDS).build()
        t.tokens.set(Tokens("access-1", "refresh-1"))
        val call = async(Dispatchers.IO) { expectApiException { tickets.myTickets() } }
        withContext(Dispatchers.IO) { assertTrue(refreshArrived.await(5, TimeUnit.SECONDS)) }
        auth.login("ana.lopez@example.com", "S3gura!2026", ANY_ROLE)
        releaseRefresh.countDown()
        withContext(Dispatchers.IO) { assertTrue(logoutArrived.await(5, TimeUnit.SECONDS)) } // revocation in flight

        val start = System.nanoTime()
        auth.refresh() // needs the refresher lock
        val millis = (System.nanoTime() - start) / 1_000_000

        assertTrue("refresh waited $millis ms", millis < 1500)
        assertEquals("UNAUTHORIZED", call.await().code)
    }

    @Test
    fun `rejected refresh does not clear a login made meanwhile`() {
        serve(json(401, INVALID_REFRESH))

        val e = raceWithRefresh { auth.login("ana.lopez@example.com", "S3gura!2026", ANY_ROLE) }

        assertEquals("INVALID_REFRESH_TOKEN", e.code)
        assertEquals(Tokens("access-new", "refresh-new"), t.tokens.tokens)
        assertEquals(emptyList<String>(), revokedTokens()) // nothing was rotated
    }

    @Test
    fun `401 from a logged out session is not resent with the next user's token`() = runBlocking {
        val firstArrived = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        t.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                return when (request.url.encodedPath) {
                    "/api/v1/auth/logout" -> MockResponse(204)
                    "/api/v1/auth/login" -> json(200, loginJson("access-new", "refresh-new"))
                    "/api/v1/tickets/me" -> if (request.headers["Authorization"] == "Bearer access-new") {
                        json(200, EMPTY_TICKET_PAGE)
                    } else {
                        firstArrived.countDown()
                        releaseFirst.await(5, TimeUnit.SECONDS)
                        json(401, UNAUTHORIZED)
                    }
                    else -> json(200, tokenPairJson("access-2", "refresh-2"))
                }
            }
        }
        t.tokens.set(Tokens("access-1", "refresh-1"))
        val call = async(Dispatchers.IO) { expectApiException { tickets.myTickets() } }
        withContext(Dispatchers.IO) { assertTrue(firstArrived.await(5, TimeUnit.SECONDS)) }

        auth.logout()
        auth.login("ana.lopez@example.com", "S3gura!2026", ANY_ROLE)
        releaseFirst.countDown()

        assertEquals("UNAUTHORIZED", call.await().code)
        assertEquals(listOf("Bearer access-1"), requests.filter { it.url.encodedPath == "/api/v1/tickets/me" }.map { it.headers["Authorization"] })
        assertEquals(0, requests.count { it.url.encodedPath == "/api/v1/auth/refresh" })
        assertEquals(Tokens("access-new", "refresh-new"), t.tokens.tokens)
    }

    private fun revokedTokens(): List<String> {
        runBlocking { appJob.children.toList().forEach { it.join() } }
        return revokedRequests()
    }

    private fun revokedRequests() = requests.filter { it.url.encodedPath == "/api/v1/auth/logout" }
        .map { ApiClient.json.decodeFromString<RefreshTokenRequestDto>(it.body!!.utf8()).refreshToken }
}
