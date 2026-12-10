package com.tickethub.data

import com.tickethub.data.remote.Tokens
import com.tickethub.data.repository.RemoteAuthRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
    fun `logout clears local ticket cache callback`() = runBlocking {
        var cleared = false
        val localAuth = RemoteAuthRepository(
            t.client.create(),
            t.tokens,
            t.client.refresher,
            onClearLocalCache = { cleared = true },
        )
        t.tokens.set(Tokens("access-1", "refresh-1"))
        t.server.enqueue(MockResponse(204))

        localAuth.logout()

        assertTrue(cleared)
        assertNull(t.tokens.tokens)
    }

    @Test
    fun `revocation finishes even when the caller's scope is cancelled`() = runBlocking {
        t.tokens.set(Tokens("access-1", "refresh-1"))
        t.server.enqueue(MockResponse.Builder().code(204).headersDelay(300, TimeUnit.MILLISECONDS).build())

        val app = SupervisorJob()
        val auth = RemoteAuthRepository(t.client.create(), t.tokens, t.client.refresher, CoroutineScope(app + Dispatchers.IO))
        val screen = launch(Dispatchers.Unconfined) {
            auth.logout()
            awaitCancellation()
        }
        screen.cancel() // the screen goes away right after tapping "Cerrar sesión"

        assertNull(t.tokens.tokens)
        val revocation = app.children.single() // runs in the app scope, not the screen's
        revocation.join()
        assertTrue(revocation.isCompleted && !revocation.isCancelled)
        val request = t.server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("/api/v1/auth/logout", request?.url?.encodedPath)
        assertTrue(screen.isCancelled)
    }
}
