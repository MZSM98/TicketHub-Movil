package com.tickethub.data

import com.tickethub.data.remote.debugInterceptors
import mockwebserver3.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugLoggingTest {
    @Test
    fun `debug log hides the bearer token and passwords`() {
        val lines = mutableListOf<String>()
        val client = OkHttpClient.Builder().apply { debugInterceptors { lines += it }.forEach(::addInterceptor) }.build()
        MockWebServer().use { server ->
            server.start()
            server.enqueue(json(200, tokenPairJson("secret-access", "secret-refresh")))

            client.newCall(
                Request.Builder()
                    .url(server.url("/api/v1/auth/login"))
                    .header("Authorization", "Bearer secret-access")
                    .post("""{"email":"ana@example.com","password":"S3gura!2026"}""".toRequestBody("application/json".toMediaType()))
                    .build(),
            ).execute().close()
        }

        val log = lines.joinToString("\n")
        assertTrue(log.contains("ana@example.com"))
        assertTrue(log.contains("Authorization: ██"))
        assertFalse(log.contains("S3gura!2026"))
        assertFalse(log.contains("secret-access"))
        assertFalse(log.contains("secret-refresh"))
    }
}
