package com.personal.businessbook.domain

/**
 * All business rules in one place.
 *
 *   Balance    = Business - Expenses
 *   Received   = sum(UPI accounts) + Cash
 *   Difference = Received - Balance      (0 = matched, negative = short, positive = excess)
 *   Other payment types (Party amount, Scale coin, ...) are recorded and totalled
 *   separately and never affect Balance, Received or Difference.
 */
data class DayInput(
    val business: Long,
    val expense: Long,
    val cash: Long,
    /** accountId -> amount for UPI accounts. */
    val upi: Map<Long, Long>,
    /** accountId -> amount for other payment types. */
    val other: Map<Long, Long>,
)

data class DayResult(
    val balance: Long,
    val upiTotal: Long,
    val received: Long,
    val difference: Long,
    val otherTotal: Long,
) {
    val isMatched: Boolean get() = difference == 0L
}

data class MonthResult(
    val dayCount: Int,
    val business: Long,
    val expense: Long,
    val balance: Long,
    val cash: Long,
    val upiTotal: Long,
    val received: Long,
    val difference: Long,
    val otherTotal: Long,
    val upiByAccount: Map<Long, Long>,
    val otherByAccount: Map<Long, Long>,
    val mismatchDays: Int,
) {
    companion object {
        val EMPTY = MonthResult(0, 0, 0, 0, 0, 0, 0, 0, 0, emptyMap(), emptyMap(), 0)
    }
}

object Calculator {

    fun balance(business: Long, expense: Long): Long = business - expense

    /** Cash that should be in hand: Balance - all UPI. Negative when UPI is more than Balance. */
    fun expectedCash(business: Long, expense: Long, upiTotal: Long): Long = balance(business, expense) - upiTotal

    /** Value auto-filled into the Cash field: exactly Balance − Online, negative allowed (like a calculator). */
    fun autoCash(business: Long, expense: Long, upiTotal: Long): Long = expectedCash(business, expense, upiTotal)

    fun day(input: DayInput): DayResult {
        val balance = balance(input.business, input.expense)
        val upiTotal = input.upi.values.sum()
        val received = upiTotal + input.cash
        return DayResult(
            balance = balance,
            upiTotal = upiTotal,
            received = received,
            difference = received - balance,
            otherTotal = input.other.values.sum(),
        )
    }

    fun month(days: List<DayInput>): MonthResult {
        if (days.isEmpty()) return MonthResult.EMPTY
        val results = days.map(::day)
        return MonthResult(
            dayCount = days.size,
            business = days.sumOf { it.business },
            expense = days.sumOf { it.expense },
            balance = results.sumOf { it.balance },
            cash = days.sumOf { it.cash },
            upiTotal = results.sumOf { it.upiTotal },
            received = results.sumOf { it.received },
            difference = results.sumOf { it.difference },
            otherTotal = results.sumOf { it.otherTotal },
            upiByAccount = sumByKey(days.map { it.upi }),
            otherByAccount = sumByKey(days.map { it.other }),
            mismatchDays = results.count { !it.isMatched },
        )
    }

    private fun sumByKey(maps: List<Map<Long, Long>>): Map<Long, Long> {
        val out = LinkedHashMap<Long, Long>()
        maps.forEach { m -> m.forEach { (k, v) -> out[k] = (out[k] ?: 0L) + v } }
        return out
    }
}
