package com.personal.businessbook.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

class BackupCryptoTest {
    private val iterations = 1000
    private val data = "Business Book test data ₹ 1,00,000".toByteArray(Charsets.UTF_8) + ByteArray(5000) { it.toByte() }

    private fun assertRejected(block: () -> Unit) {
        try {
            block()
            fail("Expected BackupException")
        } catch (e: BackupException) {
            assertEquals(BackupCrypto.WRONG_PASSWORD, e.message)
        }
    }

    @Test
    fun roundTrip() {
        val encrypted = BackupCrypto.encrypt(data, "secret pass", iterations)
        assertArrayEquals(data, BackupCrypto.decrypt(encrypted, "secret pass", iterations))
    }

    @Test
    fun roundTripEmptyData() {
        val encrypted = BackupCrypto.encrypt(ByteArray(0), "pw", iterations)
        assertEquals(0, BackupCrypto.decrypt(encrypted, "pw", iterations).size)
    }

    @Test
    fun startsWithMagic() {
        val encrypted = BackupCrypto.encrypt(data, "pw", iterations)
        assertEquals("BBK1", String(encrypted.copyOfRange(0, 4), Charsets.US_ASCII))
    }

    @Test
    fun wrongPasswordThrows() {
        val encrypted = BackupCrypto.encrypt(data, "right", iterations)
        assertRejected { BackupCrypto.decrypt(encrypted, "wrong", iterations) }
    }

    @Test
    fun tamperedByteThrows() {
        val encrypted = BackupCrypto.encrypt(data, "pw", iterations)
        // Flip a ciphertext byte, a salt byte and an IV byte in turn.
        for (index in listOf(encrypted.size - 1, 40, 4, 20)) {
            val copy = encrypted.copyOf()
            copy[index] = (copy[index].toInt() xor 0x01).toByte()
            assertRejected { BackupCrypto.decrypt(copy, "pw", iterations) }
        }
    }

    @Test
    fun badMagicThrows() {
        val encrypted = BackupCrypto.encrypt(data, "pw", iterations)
        encrypted[0] = 'X'.code.toByte()
        assertRejected { BackupCrypto.decrypt(encrypted, "pw", iterations) }
    }

    @Test
    fun garbageAndShortInputThrow() {
        assertRejected { BackupCrypto.decrypt(ByteArray(0), "pw", iterations) }
        assertRejected { BackupCrypto.decrypt("BBK1".toByteArray(Charsets.US_ASCII), "pw", iterations) }
        assertRejected { BackupCrypto.decrypt(ByteArray(10) { 7 }, "pw", iterations) }
        assertRejected { BackupCrypto.decrypt(ByteArray(500) { (it * 31).toByte() }, "pw", iterations) }
        val headerOnly = "BBK1".toByteArray(Charsets.US_ASCII) + ByteArray(28 + 16)
        assertRejected { BackupCrypto.decrypt(headerOnly, "pw", iterations) }
    }

    @Test
    fun twoEncryptionsDiffer() {
        val a = BackupCrypto.encrypt(data, "pw", iterations)
        val b = BackupCrypto.encrypt(data, "pw", iterations)
        assertFalse(a.contentEquals(b))
        assertArrayEquals(BackupCrypto.decrypt(a, "pw", iterations), BackupCrypto.decrypt(b, "pw", iterations))
    }
}
