package com.personal.businessbook.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ExpenseCalculatorTest {

    @Test
    fun sectionTotalsOtherAndMonthTotal() {
        val t = ExpenseCalculator.totals(
            listOf(
                ExpenseInput(1L, 800), ExpenseInput(1L, 700), ExpenseInput(1L, 800), // Vegetable x3
                ExpenseInput(2L, 1_100), // Gas
                ExpenseInput(null, 550), ExpenseInput(null, 14_500), // one-off
            )
        )
        assertEquals(2_300L, t.byHead[1L])
        assertEquals(1_100L, t.byHead[2L])
        assertEquals(null, t.byHead[3L])
        assertEquals(15_050L, t.otherTotal)
        assertEquals(18_450L, t.monthTotal)
    }

    @Test
    fun emptyMonth() {
        assertEquals(ExpenseTotals(emptyMap(), 0, 0), ExpenseCalculator.totals(emptyList()))
    }
}
