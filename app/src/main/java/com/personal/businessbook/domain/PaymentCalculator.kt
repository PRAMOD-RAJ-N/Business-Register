package com.personal.businessbook.domain

/**
 * Payments tab rules (separate from the daily match):
 *   per source (each UPI account, and Cash):  Remaining = Collected this month - Paid this month
 *   Collected = the source's daily amounts + other payments (Party amount, Scale coin…) that came through it.
 *   Paid = the payments list + Expense tab amounts paid from that source (Cash, or UPI from that account).
 *   Negative remaining is allowed.
 */
data class PaymentInput(
    /** null = Cash. */
    val accountId: Long?,
    val amount: Long,
)

data class SourceTotals(
    /** null = Cash. */
    val accountId: Long?,
    /** Daily amounts plus [fromOther]. */
    val collected: Long,
    val paid: Long,
    /** Part of [collected] from other payment types that came through this source. */
    val fromOther: Long = 0,
    /** Part of [paid] from the Expense tab (expenses paid from this source). */
    val paidExpenses: Long = 0,
) {
    val remaining: Long get() = collected - paid
}

data class PaymentTotals(val collected: Long, val paid: Long) {
    val remaining: Long get() = collected - paid
}

object PaymentCalculator {

    /**
     * One row per UPI account in [upiAccountIds] (in that order), then any other UPI account that has
     * payments or other payments this month, then Cash last.
     * [otherCollected] = other payment amounts per source (null = Cash).
     */
    fun bySource(
        upiAccountIds: List<Long>,
        upiCollected: Map<Long, Long>,
        cashCollected: Long,
        payments: List<PaymentInput>,
        otherCollected: Map<Long?, Long> = emptyMap(),
        /** Expense tab amounts paid this month per source (null = Cash); added to that source's Paid. */
        expensesPaid: Map<Long?, Long> = emptyMap(),
    ): List<SourceTotals> {
        val paid = payments.groupBy { it.accountId }.mapValues { (_, list) -> list.sumOf { it.amount } }
        val extraIds = (paid.keys + otherCollected.keys + expensesPaid.keys).filterNotNull().distinct().filter { it !in upiAccountIds }
        val upiRows = (upiAccountIds + extraIds).map { id ->
            val other = otherCollected[id] ?: 0L
            val exp = expensesPaid[id] ?: 0L
            SourceTotals(id, (upiCollected[id] ?: 0L) + other, (paid[id] ?: 0L) + exp, other, exp)
        }
        val cashOther = otherCollected[null] ?: 0L
        val cashExp = expensesPaid[null] ?: 0L
        return upiRows + SourceTotals(null, cashCollected + cashOther, (paid[null] ?: 0L) + cashExp, cashOther, cashExp)
    }

    fun total(rows: List<SourceTotals>): PaymentTotals =
        PaymentTotals(rows.sumOf { it.collected }, rows.sumOf { it.paid })
}
