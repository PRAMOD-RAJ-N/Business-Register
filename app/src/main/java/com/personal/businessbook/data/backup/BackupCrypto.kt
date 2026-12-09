package com.personal.businessbook.data.backup

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Error with a message that can be shown to the user as is. */
class BackupException(message: String) : Exception(message)

/**
 * Password encryption of backup files (pure JVM, no Android classes).
 *
 * File format: ASCII "BBK1" + 16-byte salt + 12-byte IV + AES-256-GCM ciphertext (with 128-bit tag).
 * Key = PBKDF2WithHmacSHA256(password, salt, iterations, 256 bits).
 */
object BackupCrypto {
    const val DEFAULT_ITERATIONS = 120_000
    const val WRONG_PASSWORD = "Wrong password, or this is not a Business Book backup."

    private val MAGIC = "BBK1".toByteArray(Charsets.US_ASCII)
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val HEADER = 4 + SALT_BYTES + IV_BYTES

    fun encrypt(plain: ByteArray, password: String, iterations: Int = DEFAULT_ITERATIONS): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        val encrypted = cipher.doFinal(plain)
        val out = ByteArray(HEADER + encrypted.size)
        System.arraycopy(MAGIC, 0, out, 0, MAGIC.size)
        System.arraycopy(salt, 0, out, MAGIC.size, SALT_BYTES)
        System.arraycopy(iv, 0, out, MAGIC.size + SALT_BYTES, IV_BYTES)
        System.arraycopy(encrypted, 0, out, HEADER, encrypted.size)
        return out
    }

    fun decrypt(data: ByteArray, password: String, iterations: Int = DEFAULT_ITERATIONS): ByteArray {
        if (data.size < HEADER + TAG_BITS / 8) throw BackupException(WRONG_PASSWORD)
        for (i in MAGIC.indices) if (data[i] != MAGIC[i]) throw BackupException(WRONG_PASSWORD)
        val salt = data.copyOfRange(MAGIC.size, MAGIC.size + SALT_BYTES)
        val iv = data.copyOfRange(MAGIC.size + SALT_BYTES, HEADER)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(data, HEADER, data.size - HEADER)
        } catch (e: GeneralSecurityException) { // includes AEADBadTagException
            throw BackupException(WRONG_PASSWORD)
        }
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        return try {
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            SecretKeySpec(key, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
