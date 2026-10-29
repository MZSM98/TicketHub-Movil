package com.tickethub.data

import com.tickethub.data.remote.Tokens
import com.tickethub.data.repository.RemoteAuthRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogoutTest {
    private val t = TestServer()
    private val auth = RemoteAuthRepository(t.client.create(), t.tokens, t.client.refresher)

    @After
    fun tearDown() = t.close()

    @Test
    fun `logout sends the refresh token and clears the session`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        t.server.enqueue(MockResponse(204))

        auth.logout()

        assertNull(t.tokens.tokens)
        assertEquals("""{"refreshToken":"refresh-1"}""", t.server.takeRequest().body!!.utf8())
    }

    @Test
    fun `logout clears the session when the server fails`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        t.server.enqueue(json(503, """{"code":"SERVICE_UNAVAILABLE","message":"Servicio temporalmente inactivo"}"""))

        auth.logout()

        assertNull(t.tokens.tokens)
    }

    @Test
    fun `logout clears the session when the network is down`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        t.server.close()

        auth.logout()

        assertNull(t.tokens.tokens)
    }

    @Test
    fun `cancelled logout still clears the session and stays cancelled`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        t.server.enqueue(MockResponse.Builder().code(204).headersDelay(5, TimeUnit.SECONDS).build())
        var thrown: Throwable? = null

        val job = launch(Dispatchers.IO) {
            try {
                auth.logout()
            } catch (e: Throwable) {
                thrown = e
                throw e
            }
        }
        delay(300)
        job.cancel()
        job.join()

        assertTrue(job.isCancelled)
        assertTrue(thrown is CancellationException)
        assertNull(t.tokens.tokens)
    }
}
