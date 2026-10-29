package com.tickethub.data

import com.tickethub.data.local.EncryptedSessionStore
import com.tickethub.data.local.SecretCipher
import com.tickethub.data.remote.SessionStore
import com.tickethub.data.remote.TokenHolder
import com.tickethub.data.remote.Tokens
import com.tickethub.data.repository.RemoteAuthRepository
import com.tickethub.data.repository.RemoteTicketRepository
import com.tickethub.domain.model.Role
import com.tickethub.domain.repository.ROLE_NOT_SUPPORTED
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stand-in for the Keystore cipher: reversible, not readable as text, and rejects foreign data. */
private class FakeCipher : SecretCipher {
    var broken = false
    override fun encrypt(plain: ByteArray) = MAGIC + plain.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    override fun decrypt(encrypted: ByteArray): ByteArray {
        check(!broken) { "key invalidated" }
        check(encrypted.take(MAGIC.size) == MAGIC.toList()) { "bad data" }
        return encrypted.drop(MAGIC.size).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    }
    companion object { val MAGIC = byteArrayOf(7, 7) }
}

private class MemoryStore(var saved: Tokens? = null) : SessionStore {
    var saves = 0
    override fun load() = saved
    override fun save(tokens: Tokens?) {
        saves++
        saved = tokens
    }
}

class SessionPersistenceTest {
    private val dir = Files.createTempDirectory("session").toFile()
    private val file = File(dir, "session.bin")
    private val cipher = FakeCipher()
    private val store = EncryptedSessionStore(file, cipher)

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `saved session is read back and is not stored in plain text`() {
        store.save(Tokens("access-1", "refresh-1"))

        assertEquals(Tokens("access-1", "refresh-1"), EncryptedSessionStore(file, cipher).load())
        assertFalse(file.readBytes().decodeToString().contains("refresh-1"))
    }

    @Test
    fun `saving null deletes the file`() {
        store.save(Tokens("access-1", "refresh-1"))
        store.save(null)

        assertFalse(file.exists())
        assertNull(store.load())
    }

    @Test
    fun `failed save leaves no temp file and no older session`() {
        store.save(Tokens("access-1", "refresh-1"))
        File(file.path + ".tmp").mkdirs() // a directory in the way: writing the temp file fails

        store.save(Tokens("access-2", "refresh-2"))

        assertFalse(file.exists())
        assertFalse(File(file.path + ".tmp").exists())
    }

    @Test
    fun `rename failure deletes the temp file`() {
        file.mkdirs() // a non-empty directory in the way: the rename fails
        File(file, "x").writeText("x")

        store.save(Tokens("access-1", "refresh-1"))

        assertFalse(File(file.path + ".tmp").exists())
    }

    @Test
    fun `corrupt file clears the session`() {
        file.writeText("garbage")

        assertNull(store.load())
        assertFalse(file.exists())
    }

    @Test
    fun `cipher failure (for example an invalidated key) clears the session`() {
        store.save(Tokens("access-1", "refresh-1"))
        cipher.broken = true

        assertNull(store.load())
        assertFalse(file.exists())
    }

    @Test
    fun `holder starts from the saved session and saves every change`() {
        val memory = MemoryStore(Tokens("access-1", "refresh-1"))
        val holder = TokenHolder(memory, Runnable::run)
        assertEquals(Tokens("access-1", "refresh-1"), holder.tokens)

        holder.set(Tokens("access-2", "refresh-2"))
        assertEquals(Tokens("access-2", "refresh-2"), memory.saved)

        assertFalse(holder.compareAndSet(Tokens("x", "y"), null)) // not the current instance
        assertEquals(Tokens("access-2", "refresh-2"), memory.saved)

        holder.clear()
        assertNull(memory.saved)
    }

    @Test
    fun `saves run on the background executor in change order`() {
        val memory = MemoryStore()
        val queued = mutableListOf<Runnable>()
        val holder = TokenHolder(memory) { queued += it }

        holder.set(Tokens("access-1", "refresh-1"))
        holder.set(Tokens("access-2", "refresh-2"))
        holder.clear()
        assertEquals(0, memory.saves) // nothing written on the calling thread

        val seen = queued.map { it.run(); memory.saved }
        assertEquals(listOf(Tokens("access-1", "refresh-1"), Tokens("access-2", "refresh-2"), null), seen)
    }

    @Test
    fun `logout deletes the saved session`() = runBlocking {
        val memory = MemoryStore(Tokens("access-1", "refresh-1"))
        TestServer(memory).use { t ->
            t.server.enqueue(MockResponse(204))

            RemoteAuthRepository(t.client.create(), t.tokens, t.client.refresher).logout()

            assertNull(memory.saved)
            assertFalse(t.tokens.loggedIn.value)
        }
    }

    @Test
    fun `rejected refresh deletes the saved session`() = runBlocking {
        val memory = MemoryStore(Tokens("access-1", "refresh-1"))
        TestServer(memory).use { t ->
            t.server.enqueue(json(401, UNAUTHORIZED))
            t.server.enqueue(json(401, INVALID_REFRESH))

            assertTrue(t.tokens.loggedIn.value)
            expectApiException { RemoteTicketRepository(t.client.create()).myTickets() }

            assertNull(memory.saved)
            assertFalse(t.tokens.loggedIn.value) // the app goes back to login
        }
    }

    @Test
    fun `rotated pair is saved`() = runBlocking {
        val memory = MemoryStore(Tokens("access-1", "refresh-1"))
        TestServer(memory).use { t ->
            t.server.enqueue(json(401, UNAUTHORIZED))
            t.server.enqueue(json(200, tokenPairJson("access-2", "refresh-2")))
            t.server.enqueue(json(200, EMPTY_TICKET_PAGE))

            RemoteTicketRepository(t.client.create()).myTickets()

            assertEquals(Tokens("access-2", "refresh-2"), memory.saved)
        }
    }

    @Test
    fun `login saves the session and hasSession reports it`() = runBlocking {
        val memory = MemoryStore()
        TestServer(memory).use { t ->
            t.server.enqueue(json(200, loginJson("access-1", "refresh-1")))
            val auth = RemoteAuthRepository(t.client.create(), t.tokens, t.client.refresher)
            assertFalse(auth.hasSession())

            auth.login("ana.lopez@example.com", "S3gura!2026", ANY_ROLE)

            assertEquals(Tokens("access-1", "refresh-1"), memory.saved)
            assertTrue(auth.hasSession())
        }
    }

    @Test
    fun `organizer login saves nothing and revokes the server session`() = runBlocking {
        val memory = MemoryStore()
        TestServer(memory).use { t ->
            t.server.enqueue(json(200, loginJson("access-1", "refresh-1").replace("\"BUYER\"", "\"ORGANIZER\"")))
            t.server.enqueue(MockResponse(204))
            val auth = RemoteAuthRepository(t.client.create(), t.tokens, t.client.refresher)

            val e = expectApiException { auth.login("ana.lopez@example.com", "S3gura!2026", setOf(Role.BUYER, Role.STAFF)) }

            assertEquals(ROLE_NOT_SUPPORTED, e.code)
            assertNull(memory.saved)
            assertEquals(0, memory.saves)
            assertFalse(auth.hasSession())
            t.server.takeRequest()
            assertEquals("""{"refreshToken":"refresh-1"}""", t.server.takeRequest().body!!.utf8())
        }
    }
}
