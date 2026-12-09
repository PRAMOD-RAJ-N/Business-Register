package com.personal.businessbook.domain

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Rules for the business password. */
object PasswordRules {
    const val MIN_LENGTH = 6
    const val MAX_LENGTH = 64

    /** Returns an error message, or null if the new password and its confirmation are acceptable. */
    fun validateNew(password: String, confirm: String): String? = when {
        password.length < MIN_LENGTH -> "Use at least $MIN_LENGTH characters"
        password.length > MAX_LENGTH -> "Use at most $MAX_LENGTH characters"
        password.isBlank() -> "Password cannot be only spaces"
        password != confirm -> "Passwords do not match"
        else -> null
    }
}

/**
 * Wrong-attempt lockout: the first [FREE_ATTEMPTS] wrong tries are free; then wait 60 s,
 * and each further wrong try doubles the wait, up to 1 hour.
 */
object LockoutPolicy {
    const val FREE_ATTEMPTS = 5
    private const val FIRST_WAIT_SECONDS = 60L
    private const val MAX_WAIT_SECONDS = 3_600L

    fun waitSeconds(failedCount: Int): Long {
        if (failedCount < FREE_ATTEMPTS) return 0L
        val doublings = (failedCount - FREE_ATTEMPTS).coerceAtMost(20)
        return (FIRST_WAIT_SECONDS shl doublings).coerceAtMost(MAX_WAIT_SECONDS)
    }

    fun attemptsLeftBeforeWait(failedCount: Int): Int = (FREE_ATTEMPTS - failedCount).coerceAtLeast(0)
}

/** Salted PBKDF2 hashing. Only the hash is stored, never the password. */
object PasswordHasher {
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16

    /** Returns "iterations:salt:hash" (Base64). */
    fun hash(password: String, salt: ByteArray = newSalt(), iterations: Int = ITERATIONS): String {
        val key = derive(password, salt, iterations)
        val b64 = Base64.getEncoder()
        return "$iterations:${b64.encodeToString(salt)}:${b64.encodeToString(key)}"
    }

    fun verify(password: String, stored: String): Boolean {
        val parts = stored.split(":")
        if (parts.size != 3) return false
        val iterations = parts[0].toIntOrNull() ?: return false
        val b64 = Base64.getDecoder()
        val salt = runCatching { b64.decode(parts[1]) }.getOrNull() ?: return false
        val expected = runCatching { b64.decode(parts[2]) }.getOrNull() ?: return false
        return MessageDigest.isEqual(derive(password, salt, iterations), expected)
    }

    private fun newSalt() = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }

    private fun derive(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
