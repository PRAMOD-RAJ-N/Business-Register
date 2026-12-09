package com.personal.businessbook.domain

/**
 * Payments tab rules (separate from the daily match):
 *   per source (each UPI account, and Cash):  Remaining = Collected this month - Paid this month
 *   Collected comes from daily entries; Paid from the payments list. Negative remaining is allowed.
 */
data class PaymentInput(
    /** null = Cash. */
    val accountId: Long?,
    val amount: Long,
)

data class SourceTotals(
    /** null = Cash. */
    val accountId: Long?,
    val collected: Long,
    val paid: Long,
) {
    val remaining: Long get() = collected - paid
}

data class PaymentTotals(val collected: Long, val paid: Long) {
    val remaining: Long get() = collected - paid
}

object PaymentCalculator {

    /**
     * One row per UPI account in [upiAccountIds] (in that order), then any other UPI account that has
     * payments this month, then Cash last.
     */
    fun bySource(
        upiAccountIds: List<Long>,
        upiCollected: Map<Long, Long>,
        cashCollected: Long,
        payments: List<PaymentInput>,
    ): List<SourceTotals> {
        val paid = payments.groupBy { it.accountId }.mapValues { (_, list) -> list.sumOf { it.amount } }
        val extraIds = paid.keys.filterNotNull().filter { it !in upiAccountIds }
        val upiRows = (upiAccountIds + extraIds).map { id ->
            SourceTotals(id, upiCollected[id] ?: 0L, paid[id] ?: 0L)
        }
        return upiRows + SourceTotals(null, cashCollected, paid[null] ?: 0L)
    }

    fun total(rows: List<SourceTotals>): PaymentTotals =
        PaymentTotals(rows.sumOf { it.collected }, rows.sumOf { it.paid })
}
