package com.personal.businessbook.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorTest {

    private fun day(
        business: Long, expense: Long, cash: Long,
        upi: Map<Long, Long> = emptyMap(), other: Map<Long, Long> = emptyMap(),
    ) = DayInput(business, expense, cash, upi, other)

    @Test
    fun balanceIsBusinessMinusExpenses() {
        assertEquals(16_400L, Calculator.balance(18_500, 2_100))
    }

    @Test
    fun matchedDayHasZeroDifference() {
        val r = Calculator.day(day(18_500, 2_100, cash = 7_200, upi = mapOf(1L to 6_000L, 2L to 3_200L)))
        assertEquals(16_400L, r.balance)
        assertEquals(9_200L, r.upiTotal)
        assertEquals(16_400L, r.received)
        assertEquals(0L, r.difference)
        assertTrue(r.isMatched)
    }

    @Test
    fun shortDayHasNegativeDifference() {
        val r = Calculator.day(day(21_000, 3_000, cash = 6_500, upi = mapOf(1L to 11_000L)))
        assertEquals(18_000L, r.balance)
        assertEquals(17_500L, r.received)
        assertEquals(-500L, r.difference)
        assertFalse(r.isMatched)
    }

    @Test
    fun excessDayHasPositiveDifference() {
        val r = Calculator.day(day(10_000, 0, cash = 10_300))
        assertEquals(300L, r.difference)
    }

    @Test
    fun otherPaymentTypesNeverAffectTheMatch() {
        val without = Calculator.day(day(10_000, 1_000, cash = 9_000))
        val with = Calculator.day(day(10_000, 1_000, cash = 9_000, other = mapOf(7L to 5_000L, 8L to 200L)))
        assertEquals(without.difference, with.difference)
        assertEquals(without.received, with.received)
        assertEquals(5_200L, with.otherTotal)
    }

    @Test
    fun emptyDayIsAllZero() {
        val r = Calculator.day(day(0, 0, 0))
        assertEquals(0L, r.balance)
        assertEquals(0L, r.difference)
    }

    @Test
    fun expensesLargerThanBusinessGiveNegativeBalance() {
        val r = Calculator.day(day(1_000, 1_500, cash = 0))
        assertEquals(-500L, r.balance)
        assertEquals(500L, r.difference)
    }

    @Test
    fun monthTotalsAddUpEveryColumnIncludingDifference() {
        val days = listOf(
            day(18_500, 2_100, 7_200, upi = mapOf(1L to 6_000L, 2L to 3_200L), other = mapOf(9L to 200L)),
            day(21_000, 3_000, 6_500, upi = mapOf(1L to 9_000L, 2L to 2_000L), other = mapOf(8L to 5_000L)),
            day(15_200, 1_000, 5_200, upi = mapOf(1L to 5_000L, 2L to 4_000L)),
        )
        val m = Calculator.month(days)
        assertEquals(3, m.dayCount)
        assertEquals(54_700L, m.business)
        assertEquals(6_100L, m.expense)
        assertEquals(48_600L, m.balance)
        assertEquals(18_900L, m.cash)
        assertEquals(29_200L, m.upiTotal)
        assertEquals(48_100L, m.received)
        assertEquals(-500L, m.difference)
        assertEquals(1, m.mismatchDays)
        assertEquals(mapOf(1L to 20_000L, 2L to 9_200L), m.upiByAccount)
        assertEquals(mapOf(9L to 200L, 8L to 5_000L), m.otherByAccount)
        assertEquals(5_200L, m.otherTotal)
    }

    @Test
    fun shortAndExcessDaysOffsetInMonthlyDifference() {
        val m = Calculator.month(listOf(day(1_000, 0, 775), day(1_000, 0, 1_225)))
        assertEquals(0L, m.difference)
        assertEquals(2, m.mismatchDays)
    }

    @Test
    fun emptyMonthIsEmpty() {
        assertEquals(MonthResult.EMPTY, Calculator.month(emptyList()))
    }

    @Test
    fun cashAutoFillsAsBalanceMinusAllUpi() {
        // Business 70,000 - Expenses 20,000 = 50,000; UPI 5k + 5k + 5k = 15,000; Cash = 35,000
        assertEquals(35_000L, Calculator.expectedCash(70_000, 20_000, upiTotal = 15_000))
        assertEquals(35_000L, Calculator.autoCash(70_000, 20_000, upiTotal = 15_000))
        val r = Calculator.day(day(70_000, 20_000, cash = 35_000, upi = mapOf(1L to 5_000L, 2L to 5_000L, 3L to 5_000L)))
        assertEquals(0L, r.difference)
    }

    @Test
    fun onlineMoreThanBalanceGivesNegativeCashAndStillMatches() {
        // Balance 51,519 - Online 51,524 = Cash -5
        assertEquals(-5L, Calculator.expectedCash(51_519, 0, upiTotal = 51_524))
        assertEquals(-5L, Calculator.autoCash(51_519, 0, upiTotal = 51_524))
        val r = Calculator.day(day(51_519, 0, cash = -5, upi = mapOf(1L to 51_524L)))
        assertEquals(0L, r.difference)
        // Negative cash counts in the month total
        val m = Calculator.month(listOf(day(51_519, 0, -5, upi = mapOf(1L to 51_524L)), day(1_000, 0, 1_000)))
        assertEquals(995L, m.cash)
    }

    @Test
    fun correctedCashShowsDifference() {
        // Auto says 35,000 but only 34,500 counted -> Short -500
        val r = Calculator.day(day(70_000, 20_000, cash = 34_500, upi = mapOf(1L to 15_000L)))
        assertEquals(-500L, r.difference)
    }
}
