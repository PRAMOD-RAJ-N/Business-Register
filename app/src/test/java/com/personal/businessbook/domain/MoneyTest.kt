package com.personal.businessbook.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyTest {

    @Test
    fun indianGrouping() {
        assertEquals("0", Money.groupIndian("0"))
        assertEquals("999", Money.groupIndian("999"))
        assertEquals("1,000", Money.groupIndian("1000"))
        assertEquals("18,500", Money.groupIndian("18500"))
        assertEquals("1,23,456", Money.groupIndian("123456"))
        assertEquals("12,34,567", Money.groupIndian("1234567"))
        assertEquals("1,23,45,67,890", Money.groupIndian("1234567890"))
    }

    @Test
    fun formatWithSymbolAndSign() {
        assertEquals("₹4,85,200", Money.format(485_200))
        assertEquals("-₹1,225", Money.format(-1_225))
        assertEquals("₹0", Money.format(0))
        assertEquals("4,85,200", Money.format(485_200, symbol = false))
        assertEquals("+₹300", Money.formatSigned(300))
        assertEquals("-₹500", Money.formatSigned(-500))
        assertEquals("₹0", Money.formatSigned(0))
    }

    @Test
    fun sanitizeKeepsDigitsOnly() {
        assertEquals("", Money.sanitizeInput(""))
        assertEquals("1850", Money.sanitizeInput("1,850"))
        assertEquals("12", Money.sanitizeInput("-12.5".filter { it != '5' }))
        assertEquals("5", Money.sanitizeInput("005"))
        assertEquals("0", Money.sanitizeInput("000"))
        assertEquals("1234567890", Money.sanitizeInput("123456789012"))
    }

    @Test
    fun parseTreatsEmptyAsZero() {
        assertEquals(0L, Money.parse(""))
        assertEquals(0L, Money.parse("abc"))
        assertEquals(18_500L, Money.parse("18,500"))
    }
}
