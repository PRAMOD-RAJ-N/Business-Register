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
        assertEquals(3, Retention.availableMonths(today, 3).size)
        assertEquals(LocalDate.of(2026, 10, 1), Retention.cutoffDate(today, 3))
        assertEquals(12, Retention.availableMonths(today, 12).size)
        assertEquals(YearMonth.of(2026, 1), Retention.availableMonths(today, 12).last())
        assertEquals(LocalDate.of(2025, 1, 1), Retention.cutoffDate(today, 24))
        assertTrue(Retention.isDateAllowed(LocalDate.of(2026, 1, 15), today, 12))
        assertFalse(Retention.isDateAllowed(LocalDate.of(2025, 12, 31), today, 12))
    }

    @Test
    fun atLeastTwoMonths_noUpperLimit() {
        assertEquals(2, Retention.clamp(1))
        assertEquals(2, Retention.clamp(-7))
        assertEquals(2, Retention.availableMonths(today, 1).size)
        assertEquals(LocalDate.of(2026, 11, 1), Retention.cutoffDate(today, 1))
        assertEquals(99, Retention.clamp(99))
        assertEquals(99, Retention.availableMonths(today, 99).size)
        assertEquals(LocalDate.of(2018, 10, 1), Retention.cutoffDate(today, 99))
    }

    @Test
    fun keepAll_nothingCutOff_anyPastDateAllowed() {
        assertEquals(Retention.KEEP_ALL, Retention.clamp(Retention.KEEP_ALL))
        assertEquals(Retention.EARLIEST, Retention.cutoffDate(today, Retention.KEEP_ALL))
        assertTrue(Retention.isDateAllowed(LocalDate.of(2015, 6, 1), today, Retention.KEEP_ALL))
        assertFalse(Retention.isDateAllowed(today.plusDays(1), today, Retention.KEEP_ALL))
        assertEquals("Keep all data", Retention.label(Retention.KEEP_ALL))
    }

    @Test
    fun keepAll_monthListGoesBackToOldestRecord_atLeastTwoMonths() {
        val all = Retention.KEEP_ALL
        // Nothing stored, or only this month: current + previous.
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11)), Retention.availableMonths(today, all, null))
        assertEquals(2, Retention.availableMonths(today, all, today).size)
        // Oldest record in March 2025: Dec 2026 back to Mar 2025 = 22 months.
        val months = Retention.availableMonths(today, all, LocalDate.of(2025, 3, 20))
        assertEquals(22, months.size)
        assertEquals(YearMonth.of(2026, 12), months.first())
        assertEquals(YearMonth.of(2025, 3), months.last())
    }
}
