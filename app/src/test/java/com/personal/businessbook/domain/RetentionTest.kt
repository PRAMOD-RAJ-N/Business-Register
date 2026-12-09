package com.personal.businessbook.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class RetentionTest {

    private val today = LocalDate.of(2026, 12, 9)

    @Test
    fun keepsCurrentAndPreviousMonth() {
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11)), Retention.availableMonths(today))
        assertEquals(LocalDate.of(2026, 11, 1), Retention.cutoffDate(today))
    }

    @Test
    fun yearBoundary() {
        val jan = LocalDate.of(2027, 1, 3)
        assertEquals(LocalDate.of(2026, 12, 1), Retention.cutoffDate(jan))
    }

    @Test
    fun dateRules() {
        assertTrue(Retention.isDateAllowed(today, today))
        assertTrue(Retention.isDateAllowed(LocalDate.of(2026, 11, 1), today))
        assertFalse(Retention.isDateAllowed(LocalDate.of(2026, 10, 31), today))
        assertFalse(Retention.isDateAllowed(today.plusDays(1), today))
    }
}
