package com.tickethub.data

import com.tickethub.data.remote.ApiClient
import com.tickethub.data.remote.SessionStore
import com.tickethub.data.remote.TokenHolder
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Role
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import org.junit.Assert.fail

/** MockWebServer + ApiClient pointed at it, for tests that need real HTTP. */
class TestServer(store: SessionStore? = null) : AutoCloseable {
    val server = MockWebServer().apply { start() }
    val tokens = TokenHolder(store, saveExecutor = Runnable::run) // saves inline, so tests can check them
    val client = ApiClient(server.url("/api/v1/").toString(), tokens)

    override fun close() = server.close()
}

fun json(code: Int, body: String) = MockResponse(code, headersOf("Content-Type", "application/json"), body)

fun tokenPairJson(access: String, refresh: String) =
    """{"accessToken":"$access","tokenType":"Bearer","expiresIn":3600,"refreshToken":"$refresh","refreshExpiresIn":604800}"""

/** identity.yaml LoginResponse example with the given tokens. */
fun loginJson(access: String, refresh: String) =
    """{"accessToken":"$access","tokenType":"Bearer","expiresIn":3600,"refreshToken":"$refresh","refreshExpiresIn":604800,""" +
        """"user":{"id":101,"name":"Ana López","email":"ana.lopez@example.com","role":"BUYER","status":"ACTIVE",""" +
        """"organizationName":null,"employerId":null,"mustChangePassword":false,""" +
        """"createdAt":"2026-10-26T15:10:00Z","updatedAt":"2026-10-26T15:10:00Z"}}"""

val ANY_ROLE = Role.entries.toSet()

const val EMPTY_TICKET_PAGE = """{"items":[],"page":1,"pageSize":20,"totalItems":0,"totalPages":0}"""
const val UNAUTHORIZED = """{"code":"UNAUTHORIZED","message":"Sesión no válida o expirada, inicie sesión de nuevo"}"""
const val INVALID_REFRESH = """{"code":"INVALID_REFRESH_TOKEN","message":"Sesión expirada, inicie sesión de nuevo"}"""
const val INVALID_CREDENTIALS = """{"code":"INVALID_CREDENTIALS","message":"La contraseña actual no es correcta"}"""
const val SUSPENDED = """{"code":"ACCOUNT_SUSPENDED","message":"Su cuenta está suspendida, contacte al administrador"}"""

suspend fun expectApiException(block: suspend () -> Unit): ApiException {
    try {
        block()
    } catch (e: ApiException) {
        return e
    }
    fail("Expected ApiException")
    error("unreachable")
}
