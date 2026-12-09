package com.personal.businessbook.domain

/**
 * Expense Register rules (independent of everything else):
 *   section total = sum of that expense name's payments in the month
 *   other total   = sum of one-off expenses
 *   month total   = all sections + other
 */
data class ExpenseInput(
    /** null = one-off "Other expense". */
    val headId: Long?,
    val amount: Long,
)

data class ExpenseTotals(
    val byHead: Map<Long, Long>,
    val otherTotal: Long,
    val monthTotal: Long,
)

object ExpenseCalculator {
    fun totals(items: List<ExpenseInput>): ExpenseTotals {
        val byHead = LinkedHashMap<Long, Long>()
        var other = 0L
        items.forEach { e ->
            if (e.headId == null) other += e.amount
            else byHead[e.headId] = (byHead[e.headId] ?: 0L) + e.amount
        }
        return ExpenseTotals(byHead, other, byHead.values.sum() + other)
    }
}
