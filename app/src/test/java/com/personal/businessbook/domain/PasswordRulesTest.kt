package com.personal.businessbook.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordRulesTest {

    @Test
    fun newPasswordValidation() {
        assertEquals("Use at least 6 characters", PasswordRules.validateNew("abc", "abc"))
        assertEquals("Passwords do not match", PasswordRules.validateNew("secret1", "secret2"))
        assertEquals("Password cannot be only spaces", PasswordRules.validateNew("       ", "       "))
        assertNull(PasswordRules.validateNew("Shop@2026", "Shop@2026"))
    }

    @Test
    fun lockoutStartsAt60SecondsAfterFiveWrongAndDoubles() {
        assertEquals(0L, LockoutPolicy.waitSeconds(4))
        assertEquals(60L, LockoutPolicy.waitSeconds(5))
        assertEquals(120L, LockoutPolicy.waitSeconds(6))
        assertEquals(240L, LockoutPolicy.waitSeconds(7))
        assertEquals(3_600L, LockoutPolicy.waitSeconds(50))
        assertEquals(2, LockoutPolicy.attemptsLeftBeforeWait(3))
        assertEquals(0, LockoutPolicy.attemptsLeftBeforeWait(9))
    }

    @Test
    fun hashVerifiesOnlyTheRightPassword() {
        val stored = PasswordHasher.hash("Shop@2026", iterations = 1_000)
        assertTrue(PasswordHasher.verify("Shop@2026", stored))
        assertFalse(PasswordHasher.verify("shop@2026", stored))
        assertFalse(PasswordHasher.verify("", stored))
        assertFalse(stored.contains("Shop@2026"))
    }

    @Test
    fun samePasswordGivesDifferentHashes() {
        assertNotEquals(PasswordHasher.hash("Shop@2026", iterations = 1_000), PasswordHasher.hash("Shop@2026", iterations = 1_000))
    }

    @Test
    fun corruptStoredValueNeverVerifies() {
        assertFalse(PasswordHasher.verify("x", "garbage"))
        assertFalse(PasswordHasher.verify("x", "1000:!!:!!"))
    }
}
