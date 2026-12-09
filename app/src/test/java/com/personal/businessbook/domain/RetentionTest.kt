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

    @Test
    fun configurableMonths() {
        assertEquals(listOf(YearMonth.of(2026, 12)), Retention.availableMonths(today, 1))
        assertEquals(LocalDate.of(2026, 12, 1), Retention.cutoffDate(today, 1))
        assertEquals(12, Retention.availableMonths(today, 12).size)
        assertEquals(YearMonth.of(2026, 1), Retention.availableMonths(today, 12).last())
        assertEquals(LocalDate.of(2025, 1, 1), Retention.cutoffDate(today, 24))
        assertTrue(Retention.isDateAllowed(LocalDate.of(2026, 1, 15), today, 12))
        assertFalse(Retention.isDateAllowed(LocalDate.of(2025, 12, 31), today, 12))
    }

    @Test
    fun monthsAreClamped() {
        assertEquals(1, Retention.availableMonths(today, 0).size)
        assertEquals(24, Retention.availableMonths(today, 99).size)
    }
}
