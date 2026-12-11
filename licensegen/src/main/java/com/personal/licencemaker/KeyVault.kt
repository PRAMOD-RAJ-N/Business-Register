package com.personal.licencemaker

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.personal.license.KeyCrypto
import com.personal.license.License
import java.security.KeyStore
import java.security.PrivateKey
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Holds the seller's private key. The APK carries it only encrypted with the passphrase; after the
 * passphrase is typed once, the key is kept on this phone wrapped by the Android Keystore (hardware
 * backed where available), so copying the APK or its data to another phone gives nothing usable.
 */
class KeyVault(private val context: Context) {
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    /** The private key, or null when the passphrase has not been entered on this phone yet. */
    fun privateKey(): PrivateKey? = runCatching {
        val stored = prefs.getString(KEY_WRAPPED, null) ?: return null
        val all = Base64.getDecoder().decode(stored)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, all.copyOfRange(0, 12)))
        }
        License.privateKeyFrom(cipher.doFinal(all.copyOfRange(12, all.size)))
    }.getOrNull()

    /** Slow (key stretching): call off the main thread. False when the passphrase is wrong. */
    fun unlock(passphrase: String): Boolean {
        val pkcs8 = KeyCrypto.decrypt(context.getString(R.string.licence_private_key_enc), passphrase) ?: return false
        License.privateKeyFrom(pkcs8) // fails if the data is damaged
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, keystoreKey()) }
        val wrapped = cipher.iv + cipher.doFinal(pkcs8)
        prefs.edit().putString(KEY_WRAPPED, Base64.getEncoder().encodeToString(wrapped)).apply()
        return true
    }

    /** Removes the key from this phone (the passphrase is needed again). */
    fun forget() = prefs.edit().remove(KEY_WRAPPED).apply()

    private fun keystoreKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    private companion object {
        const val ALIAS = "licence-maker-vault"
        const val KEY_WRAPPED = "wrapped"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/** One code made by the seller, kept on this phone so it can be found and sent again. */
data class IssuedCode(val madeAt: Long, val customer: String, val deviceId: String, val lastDay: Long?, val code: String)

/** List of codes made, newest first. Stored as one line per code. */
class IssuedCodes(context: Context) {
    private val prefs = context.getSharedPreferences("issued", Context.MODE_PRIVATE)

    fun all(): List<IssuedCode> = prefs.getString(KEY, "").orEmpty().lines().filter { it.isNotBlank() }.mapNotNull { line ->
        val p = line.split('\t')
        if (p.size != 5) null
        else IssuedCode(p[0].toLong(), p[1], p[2], p[3].toLongOrNull(), p[4])
    }

    fun add(item: IssuedCode): List<IssuedCode> {
        val clean = item.copy(customer = item.customer.replace(Regex("[\\t\\n]"), " ").trim())
        val list = (listOf(clean) + all()).take(MAX)
        prefs.edit().putString(KEY, list.joinToString("\n") {
            listOf(it.madeAt, it.customer, it.deviceId, it.lastDay ?: "", it.code).joinToString("\t")
        }).apply()
        return list
    }

    private companion object {
        const val KEY = "list"
        const val MAX = 300
    }
}
