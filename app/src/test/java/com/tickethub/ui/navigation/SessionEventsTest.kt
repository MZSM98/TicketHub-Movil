package com.tickethub.ui.navigation

import com.tickethub.ui.auth.FakeAuthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionEventsTest {
    private val auth = FakeAuthRepository()
    private var onAuthScreen = false
    private var sentToLogin = 0

    private fun collecting(block: () -> Unit) = runBlocking {
        val job = launch(Dispatchers.Unconfined) { auth.loginNeeded { onAuthScreen }.collect { sentToLogin++ } }
        block()
        job.cancel()
    }

    @Test
    fun `restored on Inicio without a session goes to login at start`() = collecting {
        assertEquals(1, sentToLogin)
    }

    @Test
    fun `no session on the login screen stays there`() {
        onAuthScreen = true
        collecting { assertEquals(0, sentToLogin) }
    }

    @Test
    fun `session that ends later is reported once`() {
        auth.session = true
        collecting {
            assertEquals(0, sentToLogin)
            auth.session = false
            auth.session = false
            assertEquals(1, sentToLogin)
        }
    }
}
