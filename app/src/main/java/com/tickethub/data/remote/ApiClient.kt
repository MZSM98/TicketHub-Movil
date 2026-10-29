package com.tickethub.data.remote

import com.tickethub.data.remote.api.IdentityService
import com.tickethub.data.remote.dto.ErrorDto
import com.tickethub.domain.model.ApiException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** Builds the Retrofit services for one base URL, sharing one [TokenHolder]. */
class ApiClient(baseUrl: String, val tokens: TokenHolder) {
    val refresher = TokenRefresher(tokens) { create<IdentityService>() }

    /** No auth and no logging: for public resources such as event posters. Shares pools with the API client. */
    val publicHttp: OkHttpClient = OkHttpClient.Builder().build()

    private val okHttp = publicHttp.newBuilder()
        .addInterceptor(AuthInterceptor(baseUrl.toHttpUrl(), tokens, refresher))
        .apply { debugInterceptors().forEach(::addInterceptor) }
        .build()

    private val retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(okHttp)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    fun <T> create(service: Class<T>): T = retrofit.create(service)

    inline fun <reified T> create(): T = create(T::class.java)

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            // Leave null fields out of request bodies (reservation items have additionalProperties: false).
            explicitNulls = false
        }
    }
}

/**
 * Runs an API call and turns failures into [ApiException]:
 * an HTTP error with the common `{ code, message, details? }` body, or a body that does not match
 * the DTO (`INVALID_RESPONSE`). IOException (network) and CancellationException pass through.
 */
suspend fun <T> apiCall(block: suspend () -> T): T =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        throw e.toApiException()
    } catch (e: SerializationException) {
        throw ApiException(null, "INVALID_RESPONSE", "Respuesta inesperada del servidor", mapOf("cause" to e.message))
    }

fun retrofit2.Response<*>.toApiException(): ApiException = HttpException(this).toApiException()

fun HttpException.toApiException(): ApiException {
    val body = response()?.errorBody()?.string()
    val error = body?.let { runCatching { ApiClient.json.decodeFromString<ErrorDto>(it) }.getOrNull() }
    return ApiException(
        httpStatus = code(),
        code = error?.code ?: "HTTP_${code()}",
        message = error?.message ?: message(),
        details = error?.details?.toPlainMap(),
    )
}

/** JSON `details` to plain Kotlin values, so the domain layer does not depend on kotlinx.serialization. */
fun JsonObject.toPlainMap(): Map<String, Any?> = mapValues { (_, value) -> value.toPlain() }

private fun JsonElement.toPlain(): Any? = when (this) {
    is JsonNull -> null
    is JsonObject -> toPlainMap()
    is JsonArray -> map { it.toPlain() }
    is JsonPrimitive -> if (isString) content else booleanOrNull ?: longOrNull ?: doubleOrNull ?: content
}
