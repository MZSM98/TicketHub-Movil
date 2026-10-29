package com.tickethub.data.local

import com.tickethub.data.remote.SessionStore
import com.tickethub.data.remote.Tokens
import java.io.File
import java.io.FileOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Encrypts and decrypts small secrets. Throws on any failure (missing key, tampered data...). */
interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(encrypted: ByteArray): ByteArray
}

/**
 * Saves the token pair in [file] (app-private storage), encrypted with [cipher].
 * Anything that cannot be read or written (corrupt file, lost or invalidated key) deletes the
 * file, so the user simply logs in again.
 */
class EncryptedSessionStore(private val file: File, private val cipher: SecretCipher) : SessionStore {
    @Serializable
    private data class Saved(val accessToken: String, val refreshToken: String)

    override fun load(): Tokens? {
        if (!file.exists()) return null
        return try {
            val saved = Json.decodeFromString<Saved>(cipher.decrypt(file.readBytes()).decodeToString())
            Tokens(saved.accessToken, saved.refreshToken)
        } catch (_: Exception) {
            file.delete()
            null
        }
    }

    override fun save(tokens: Tokens?) {
        if (tokens == null) {
            file.delete()
            return
        }
        val tmp = File(file.path + ".tmp")
        try {
            val plain = Json.encodeToString(Saved(tokens.accessToken, tokens.refreshToken)).encodeToByteArray()
            FileOutputStream(tmp).use { out ->
                out.write(cipher.encrypt(plain))
                out.fd.sync() // on disk before the rename makes it the saved session
            }
            if (!tmp.renameTo(file)) error("rename failed")
        } catch (_: Exception) {
            tmp.delete()
            file.delete() // never leave an older session behind; the in-memory one keeps working
        }
    }
}
