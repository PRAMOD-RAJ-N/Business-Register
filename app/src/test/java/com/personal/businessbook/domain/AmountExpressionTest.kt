package com.personal.businessbook.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmountExpressionTest {

    @Test
    fun evaluatesAdditionAndSubtraction() {
        assertEquals(4_500L, AmountExpression.evaluate("2000+3000-500"))
        assertEquals(11_000L, AmountExpression.evaluate("2000+3000+6000"))
        assertEquals(-5L, AmountExpression.evaluate("-5"))
        assertEquals(-5L, AmountExpression.evaluate("51519-51524"))
        assertEquals(18_500L, AmountExpression.evaluate("18500"))
        assertEquals(0L, AmountExpression.evaluate(""))
        assertEquals(0L, AmountExpression.evaluate("-"))
    }

    @Test
    fun trailingOperatorIgnoredWhileTyping() {
        assertEquals(2_000L, AmountExpression.evaluate("2000+"))
        assertEquals(2_000L, AmountExpression.evaluate("2000-"))
    }

    @Test
    fun sanitizeCleansInput() {
        assertEquals("2000+3000", AmountExpression.sanitize("2,000 + 3,000"))
        assertEquals("2000-500", AmountExpression.sanitize("2000+-500"))
        assertEquals("5", AmountExpression.sanitize("+5"))
        assertEquals("-5", AmountExpression.sanitize("−5"))
        assertEquals("5+7", AmountExpression.sanitize("05+07"))
        assertEquals("0", AmountExpression.sanitize("000"))
        assertEquals("1234567890", AmountExpression.sanitize("123456789012"))
    }

    @Test
    fun detectsExpressions() {
        assertTrue(AmountExpression.isExpression("2000+3000"))
        assertFalse(AmountExpression.isExpression("-5"))
        assertFalse(AmountExpression.isExpression("18500"))
    }
}
