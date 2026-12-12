package com.personal.businessbook.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class PaymentCalculatorTest {

    @Test
    fun remainingPerSourceAndTotal() {
        val rows = PaymentCalculator.bySource(
            upiAccountIds = listOf(1L, 2L, 3L),
            upiCollected = mapOf(1L to 180_400L, 2L to 95_300L, 3L to 22_000L),
            cashCollected = 125_050L,
            payments = listOf(
                PaymentInput(1L, 50_000L),
                PaymentInput(1L, 5_000L),
                PaymentInput(null, 20_000L),
            ),
        )
        assertEquals(listOf(1L, 2L, 3L, null), rows.map { it.accountId })
        assertEquals(125_400L, rows[0].remaining)
        assertEquals(95_300L, rows[1].remaining)
        assertEquals(0L, rows[2].paid)
        assertEquals(105_050L, rows[3].remaining)

        val total = PaymentCalculator.total(rows)
        assertEquals(422_750L, total.collected)
        assertEquals(75_000L, total.paid)
        assertEquals(347_750L, total.remaining)
    }

    @Test
    fun overpaymentGivesNegativeRemaining() {
        val rows = PaymentCalculator.bySource(emptyList(), emptyMap(), 3_000L, listOf(PaymentInput(null, 5_000L)))
        assertEquals(-2_000L, rows.single().remaining)
    }

    @Test
    fun paymentFromUnlistedAccountStillCounted() {
        val rows = PaymentCalculator.bySource(listOf(1L), mapOf(1L to 100L), 0L, listOf(PaymentInput(9L, 40L)))
        assertEquals(listOf(1L, 9L, null), rows.map { it.accountId })
        assertEquals(-40L, rows[1].remaining)
    }

    @Test
    fun noPaymentsMeansRemainingEqualsCollected() {
        val rows = PaymentCalculator.bySource(listOf(1L), mapOf(1L to 500L), 200L, emptyList())
        assertEquals(PaymentTotals(700L, 0L), PaymentCalculator.total(rows))
    }

    @Test
    fun otherPaymentsAddToTheSourceTheyCameThrough() {
        val rows = PaymentCalculator.bySource(
            upiAccountIds = listOf(1L, 2L),
            upiCollected = mapOf(1L to 1_000L, 2L to 500L),
            cashCollected = 300L,
            payments = listOf(PaymentInput(1L, 200L)),
            otherCollected = mapOf(1L to 150L, null to 70L, 7L to 25L), // 7 = account turned off
        )
        assertEquals(listOf(1L, 2L, 7L, null), rows.map { it.accountId })
        assertEquals(SourceTotals(1L, 1_150L, 200L, 150L), rows[0])
        assertEquals(SourceTotals(2L, 500L, 0L, 0L), rows[1])
        assertEquals(SourceTotals(7L, 25L, 0L, 25L), rows[2])
        assertEquals(SourceTotals(null, 370L, 0L, 70L), rows[3])
        assertEquals(PaymentTotals(2_045L, 200L), PaymentCalculator.total(rows))
    }
}
