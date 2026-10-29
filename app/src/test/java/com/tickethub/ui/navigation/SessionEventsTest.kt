package com.tickethub.ui.navigation

import com.tickethub.ui.auth.FakeAuthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionEventsTest {
    private val auth = FakeAuthRepository()
    private var ended = 0

    private fun collecting(block: () -> Unit) = runBlocking {
        val job = launch(Dispatchers.Unconfined) { auth.sessionEnded().collect { ended++ } }
        block()
        job.cancel()
    }

    @Test
    fun `starting logged out does not count as an end, a later logout does`() = collecting {
        assertEquals(0, ended)
        auth.session = true
        assertEquals(0, ended)
        auth.session = false
        assertEquals(1, ended)
    }

    @Test
    fun `session that ends while logged in is reported once`() {
        auth.session = true
        collecting {
            auth.session = false
            auth.session = false
            assertEquals(1, ended)
        }
    }
}
