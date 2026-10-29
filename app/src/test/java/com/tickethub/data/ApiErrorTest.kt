package com.tickethub.data

import com.tickethub.data.remote.ApiClient
import com.tickethub.data.remote.apiCall
import com.tickethub.data.remote.dto.ErrorDto
import com.tickethub.data.repository.RemoteEventRepository
import com.tickethub.domain.model.ApiException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class ApiErrorTest {
    @Test
    fun `error body without details`() {
        val error = ApiClient.json.decodeFromString<ErrorDto>(
            """{"code":"INVALID_CREDENTIALS","message":"Credenciales inválidas"}""",
        )

        assertEquals("INVALID_CREDENTIALS", error.code)
        assertNull(error.details)
    }

    @Test
    fun `seat unavailable 409 becomes ApiException with plain details`() {
        val body = """{"code":"SEAT_UNAVAILABLE","message":"Asiento ya no disponible","details":{"unavailableSeatIds":[9004]}}"""

        val e = httpError(409, body)

        assertEquals(409, e.httpStatus)
        assertEquals("SEAT_UNAVAILABLE", e.code)
        assertEquals("Asiento ya no disponible", e.message)
        assertEquals(mapOf("unavailableSeatIds" to listOf(9004L)), e.details)
    }

    @Test
    fun `payment declined 402 exposes attempts remaining`() {
        val body = """{"code":"PAYMENT_DECLINED","message":"Pago declinado","details":{"attemptsRemaining":2,"providerDeclineCode":"card_declined"}}"""

        val e = httpError(402, body)

        assertEquals(2L, e.details!!["attemptsRemaining"])
        assertEquals("card_declined", e.details["providerDeclineCode"])
    }

    @Test
    fun `validation error details keep nested lists and maps`() {
        val body = """{"code":"VALIDATION_ERROR","message":"Por favor llene todos los campos requeridos","details":{"fields":[{"field":"title","issue":"required"}]}}"""

        val e = httpError(400, body)

        assertEquals(listOf(mapOf("field" to "title", "issue" to "required")), e.details!!["fields"])
    }

    @Test
    fun `non json error body falls back to the http status`() {
        val e = httpError(502, "<html>Bad Gateway</html>")

        assertEquals("HTTP_502", e.code)
    }

    @Test
    fun `200 body that does not match the contract becomes INVALID_RESPONSE`() = runBlocking {
        TestServer().use { t ->
            t.server.enqueue(json(200, """{"items":"not a list","page":1}"""))

            val e = expectApiException { RemoteEventRepository(t.client.create(), t.client.create()).listEvents() }

            assertEquals("INVALID_RESPONSE", e.code)
            assertNull(e.httpStatus)
        }
    }

    private fun httpError(status: Int, body: String): ApiException = runBlocking {
        expectApiException {
            apiCall<Unit> {
                throw HttpException(Response.error<Unit>(status, body.toResponseBody("application/json".toMediaType())))
            }
        }
    }
}
