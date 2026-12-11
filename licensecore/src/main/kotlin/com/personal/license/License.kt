package com.personal.license

import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Result of checking an activation code on a phone. */
sealed interface LicenseCheck {
    /** Code never entered. */
    data object Missing : LicenseCheck

    /** Not a code for this phone (typo, other phone's code, or made up). */
    data object Invalid : LicenseCheck

    /** [expiryDay] = last valid day (epoch day); null = lifetime. */
    data class Valid(val expiryDay: Long?) : LicenseCheck

    data class Expired(val expiryDay: Long) : LicenseCheck

    val isValid: Boolean get() = this is Valid
}

/**
 * Device-locked activation codes.
 *
 * Device ID: 10 characters shown as `ABCDE-FGHJK` = 9 characters from a hash of the phone's ID + 1 check character
 * (so a typing mistake is caught before a code is made).
 *
 * Activation code: one word of 111 characters = [version][last valid day][ECDSA P-256 signature of
 * "DailyNotes-licence-v1|deviceId|lastDay"]. Only the seller's private key can make one; the app holds
 * just the public key, so it can check codes but never create them.
 */
object License {
    private const val CONTEXT = "DailyNotes-licence-v1"
    private const val VERSION: Byte = 1
    private const val LIFETIME = 0
    private const val CODE_BYTES = 1 + 4 + 64
    private const val ID_HASH_CHARS = 9

    // ---------- Device ID ----------

    /** Device ID (10 chars, no dash) for a phone-specific value such as Android's ANDROID_ID. */
    fun deviceIdFor(phoneKey: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest("DailyNotes-device|$phoneKey".toByteArray())
        val body = Base32.encode(hash).take(ID_HASH_CHARS)
        return body + checkChar(body)
    }

    /** `ABCDEFGHJK` -> `ABCDE-FGHJK` for display. */
    fun formatDeviceId(id: String): String = if (id.length == 10) id.take(5) + "-" + id.drop(5) else id

    /**
     * Reads a Device ID typed or pasted by the seller, also from a whole shared message
     * ("Daily Notes activation request / Device ID: ABCDE-FGHJK"). Null if it is not a valid ID.
     */
    fun parseDeviceId(input: String): String? {
        val upper = input.uppercase()
        val afterLabel = upper.substringAfter("DEVICE ID", upper)
        val candidates = Regex("[0-9A-Z]{5}[\\s-]?[0-9A-Z]{5}").findAll(afterLabel).map { it.value }.toList() +
            listOf(afterLabel)
        return candidates.map(Base32::normalize).firstOrNull { it.length == 10 && it.last() == checkChar(it.take(ID_HASH_CHARS)) }
    }

    private fun checkChar(body: String): Char {
        var sum = 0
        body.forEachIndexed { i, c -> sum += (i + 1) * Base32.ALPHABET.indexOf(c) }
        return Base32.ALPHABET[sum % 32]
    }

    // ---------- Codes ----------

    /** Creates the activation code for [deviceId]. [lastDay] = last valid epoch day; null = lifetime. */
    fun createCode(deviceId: String, lastDay: Long?, privateKey: PrivateKey): String {
        val day = lastDay?.toInt() ?: LIFETIME
        val sig = Signature.getInstance("SHA256withECDSA").run {
            initSign(privateKey)
            update(message(deviceId, day))
            sign()
        }
        val bytes = ByteBuffer.allocate(CODE_BYTES).put(VERSION).putInt(day).put(derToRaw(sig)).array()
        return Base32.encode(bytes)
    }

    /**
     * Checks [code] (typed, pasted, or a whole pasted message containing it) for [deviceId] on [today].
     */
    fun check(code: String?, deviceId: String, publicKey: PublicKey, today: Long): LicenseCheck {
        if (code.isNullOrBlank()) return LicenseCheck.Missing
        val bytes = extractCode(code)?.let { Base32.decode(it, CODE_BYTES) } ?: return LicenseCheck.Invalid
        val buf = ByteBuffer.wrap(bytes)
        if (buf.get() != VERSION) return LicenseCheck.Invalid
        val day = buf.int
        val raw = ByteArray(64).also { buf.get(it) }
        val ok = runCatching {
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(publicKey)
                update(message(deviceId, day))
                verify(rawToDer(raw))
            }
        }.getOrDefault(false)
        return when {
            !ok -> LicenseCheck.Invalid
            day == LIFETIME -> LicenseCheck.Valid(null)
            today > day -> LicenseCheck.Expired(day.toLong())
            else -> LicenseCheck.Valid(day.toLong())
        }
    }

    /**
     * The code inside pasted text: the one long word of a shared message, or the whole text when it
     * holds only code characters (typed by hand, maybe with spaces or dashes).
     */
    fun extractCode(text: String): String? {
        text.split(Regex("\\s+"))
            .map { it.trim('.', ',', ':', ';', '"', '\'', '(', ')', '*') }
            .firstOrNull { w -> w.length >= 100 && w.all { it in '0'..'9' || it in 'A'..'Z' || it in 'a'..'z' } }
            ?.let { return it }
        return text.takeIf { t -> t.all { it.isLetterOrDigit() || it.isWhitespace() || it == '-' } }
            ?.let(Base32::normalize)?.takeIf { it.length >= 100 }
    }

    private fun message(deviceId: String, day: Int) = "$CONTEXT|$deviceId|$day".toByteArray()

    // ---------- Keys ----------

    fun publicKeyFrom(base64: String): PublicKey =
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(base64.trim())))

    fun privateKeyFrom(pkcs8: ByteArray): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8))

    // ---------- Signature format: DER (Java) <-> 64 raw bytes r||s (shorter code) ----------

    internal fun derToRaw(der: ByteArray): ByteArray {
        var i = 2 // SEQUENCE tag + length (P-256 signatures are always < 128 bytes)
        fun readInt(): ByteArray {
            check(der[i] == 0x02.toByte()) { "Bad signature" }
            val len = der[i + 1].toInt()
            val v = der.copyOfRange(i + 2, i + 2 + len)
            i += 2 + len
            return BigInteger(1, v).toByteArray().let { b -> b.takeLast(32).toByteArray().let { ByteArray(32 - it.size) + it } }
        }
        return readInt() + readInt()
    }

    internal fun rawToDer(raw: ByteArray): ByteArray {
        fun int(part: ByteArray): ByteArray {
            val v = BigInteger(1, part).toByteArray() // adds a leading 0 when the top bit is set
            return byteArrayOf(0x02, v.size.toByte()) + v
        }
        val body = int(raw.copyOfRange(0, 32)) + int(raw.copyOfRange(32, 64))
        return byteArrayOf(0x30, body.size.toByte()) + body
    }
}

/** Crockford Base32: no I, L, O, U, so codes are easy to read; O/I/L typed by mistake are accepted. */
object Base32 {
    const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    fun encode(bytes: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    /** Null if [text] has characters outside the alphabet or does not give exactly [size] bytes. */
    fun decode(text: String, size: Int): ByteArray? {
        val clean = normalize(text)
        if ((clean.length * 5) / 8 != size) return null
        val out = ByteArray(size)
        var buffer = 0
        var bits = 0
        var n = 0
        for (c in clean) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) return null
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                out[n++] = (buffer shr (bits - 8)).toByte()
                bits -= 8
            }
        }
        return out
    }

    /** Upper case, spaces/dashes removed, O->0 and I/L->1. */
    fun normalize(text: String): String =
        text.uppercase().filter { !it.isWhitespace() && it != '-' }
            .map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }.joinToString("")
}
