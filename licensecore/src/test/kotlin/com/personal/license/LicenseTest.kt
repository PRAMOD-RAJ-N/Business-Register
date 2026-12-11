package com.personal.license

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class LicenseTest {
    private fun newPair() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    private val keys = newPair()
    private val phoneA = License.deviceIdFor("android-id-aaaa")
    private val phoneB = License.deviceIdFor("android-id-bbbb")
    private val today = 20_000L

    @Test
    fun deviceId_isStable_tenChars_andDiffersPerPhone() {
        assertEquals(phoneA, License.deviceIdFor("android-id-aaaa"))
        assertEquals(10, phoneA.length)
        assertNotEquals(phoneA, phoneB)
        assertTrue(phoneA.all { it in Base32.ALPHABET })
    }

    @Test
    fun parseDeviceId_acceptsFormatted_sharedMessage_lowercase_andRejectsTypos() {
        val shown = License.formatDeviceId(phoneA)
        assertEquals(phoneA, License.parseDeviceId(shown))
        assertEquals(phoneA, License.parseDeviceId(shown.lowercase()))
        assertEquals(phoneA, License.parseDeviceId("Daily Notes activation request\nDevice ID: $shown"))
        assertEquals(phoneA, License.parseDeviceId(phoneA.take(5) + " " + phoneA.drop(5)))
        // One wrong character is caught by the check character.
        val typo = phoneA.replaceRange(2, 3, if (phoneA[2] == 'A') "B" else "A")
        assertNull(License.parseDeviceId(typo))
        assertNull(License.parseDeviceId("hello"))
    }

    @Test
    fun lifetimeCode_validOnlyOnItsPhone() {
        val code = License.createCode(phoneA, null, keys.private)
        assertEquals(111, code.length)
        assertEquals(LicenseCheck.Valid(null), License.check(code, phoneA, keys.public, today))
        assertEquals(LicenseCheck.Invalid, License.check(code, phoneB, keys.public, today))
    }

    @Test
    fun timedCode_validUntilLastDay_thenExpired() {
        val code = License.createCode(phoneA, today + 30, keys.private)
        assertEquals(LicenseCheck.Valid(today + 30), License.check(code, phoneA, keys.public, today))
        assertEquals(LicenseCheck.Valid(today + 30), License.check(code, phoneA, keys.public, today + 30))
        assertEquals(LicenseCheck.Expired(today + 30), License.check(code, phoneA, keys.public, today + 31))
    }

    @Test
    fun anyEndDate_upToHundredYears_roundTrips() {
        listOf(today, today + 1, today + 547, today + 36_525).forEach { last ->
            val code = License.createCode(phoneA, last, keys.private)
            assertEquals(LicenseCheck.Valid(last), License.check(code, phoneA, keys.public, today))
            assertEquals(LicenseCheck.Expired(last), License.check(code, phoneA, keys.public, last + 1))
        }
    }

    @Test
    fun codeFromAnotherKey_orTampered_isInvalid() {
        val other = License.createCode(phoneA, null, newPair().private)
        assertEquals(LicenseCheck.Invalid, License.check(other, phoneA, keys.public, today))

        // Changing the validity part (try to turn 30 days into lifetime) breaks the signature.
        val code = License.createCode(phoneA, today + 30, keys.private)
        val tampered = code.replaceRange(3, 4, if (code[3] == '0') "1" else "0")
        assertEquals(LicenseCheck.Invalid, License.check(tampered, phoneA, keys.public, today))
        assertEquals(LicenseCheck.Invalid, License.check(code.dropLast(1), phoneA, keys.public, today))
        assertEquals(LicenseCheck.Invalid, License.check("not a code", phoneA, keys.public, today))
        assertEquals(LicenseCheck.Missing, License.check("  ", phoneA, keys.public, today))
    }

    @Test
    fun codeIsFoundInsideASharedMessage_andWhenTypedWithSpaces() {
        val code = License.createCode(phoneA, today + 365, keys.private)
        val message = "Daily Notes activation code\nValid till 10 Dec 2027\n\n$code\n\nOpen Daily Notes and paste it."
        assertEquals(LicenseCheck.Valid(today + 365), License.check(message, phoneA, keys.public, today))
        val typed = code.lowercase().chunked(5).joinToString(" ")
        assertEquals(LicenseCheck.Valid(today + 365), License.check(typed, phoneA, keys.public, today))
    }

    @Test
    fun manySignatures_roundTripThroughRawFormat() {
        // DER <-> raw conversion must hold for r/s with and without a leading zero byte.
        repeat(200) { i ->
            val id = License.deviceIdFor("phone-$i")
            val code = License.createCode(id, null, keys.private)
            assertEquals(LicenseCheck.Valid(null), License.check(code, id, keys.public, today))
        }
    }

    @Test
    fun publicKey_survivesBase64() {
        val restored = License.publicKeyFrom(Base64.getEncoder().encodeToString(keys.public.encoded))
        val code = License.createCode(phoneA, null, keys.private)
        assertEquals(LicenseCheck.Valid(null), License.check(code, phoneA, restored, today))
    }

    @Test
    fun privateKey_encryptedWithPassphrase() {
        val blob = KeyCrypto.encrypt(keys.private.encoded, "ABCD-EFGH-JKMN-PQRS")
        assertArrayEquals(keys.private.encoded, KeyCrypto.decrypt(blob, "abcd efgh jkmn pqrs"))
        assertNull(KeyCrypto.decrypt(blob, "ABCD-EFGH-JKMN-PQRT"))
        val restored = License.privateKeyFrom(KeyCrypto.decrypt(blob, "ABCDEFGHJKMNPQRS")!!)
        val code = License.createCode(phoneA, null, restored)
        assertEquals(LicenseCheck.Valid(null), License.check(code, phoneA, keys.public, today))
    }
}
