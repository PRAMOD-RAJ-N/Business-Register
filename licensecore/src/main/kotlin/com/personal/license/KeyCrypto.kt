package com.personal.license

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Protects the private key inside the Licence Maker APK with a passphrase, so a copied APK alone
 * cannot make codes. Format (Base64): salt(16) | iv(12) | AES-256-GCM(PKCS#8 private key).
 */
object KeyCrypto {
    private const val ITERATIONS = 150_000
    private const val SALT = 16
    private const val IV = 12

    fun encrypt(pkcs8: ByteArray, passphrase: String): String {
        val random = SecureRandom()
        val salt = ByteArray(SALT).also(random::nextBytes)
        val iv = ByteArray(IV).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key(passphrase, salt), GCMParameterSpec(128, iv))
        }
        return Base64.getEncoder().encodeToString(salt + iv + cipher.doFinal(pkcs8))
    }

    /** The PKCS#8 private key, or null when the passphrase is wrong. */
    fun decrypt(blob: String, passphrase: String): ByteArray? = runCatching {
        val all = Base64.getDecoder().decode(blob.trim())
        val salt = all.copyOfRange(0, SALT)
        val iv = all.copyOfRange(SALT, SALT + IV)
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key(passphrase, salt), GCMParameterSpec(128, iv))
            doFinal(all.copyOfRange(SALT + IV, all.size))
        }
    }.getOrNull()

    /** Spaces, dashes and letter case in the passphrase do not matter. */
    private fun key(passphrase: String, salt: ByteArray): SecretKeySpec {
        val clean = passphrase.uppercase().filter { it.isLetterOrDigit() }
        val spec = PBEKeySpec(clean.toCharArray(), salt, ITERATIONS, 256)
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    }
}
