package com.tickethub.data

import com.tickethub.data.remote.ApiClient
import com.tickethub.domain.model.ApiException
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import org.junit.Assert.fail

/** MockWebServer + ApiClient pointed at it, for tests that need real HTTP. */
class TestServer : AutoCloseable {
    val server = MockWebServer().apply { start() }
    val client = ApiClient(server.url("/api/v1/").toString())

    override fun close() = server.close()
}

fun json(code: Int, body: String) = MockResponse(code, headersOf("Content-Type", "application/json"), body)

suspend fun expectApiException(block: suspend () -> Unit): ApiException {
    try {
        block()
    } catch (e: ApiException) {
        return e
    }
    fail("Expected ApiException")
    error("unreachable")
}
