package com.personal.businessbook.domain

import java.time.LocalDate
import java.time.YearMonth

/** Only the current and the previous calendar month are kept. */
object Retention {

    fun availableMonths(today: LocalDate): List<YearMonth> {
        val current = YearMonth.from(today)
        return listOf(current, current.minusMonths(1))
    }

    /** Entries dated before this day are deleted. */
    fun cutoffDate(today: LocalDate): LocalDate = YearMonth.from(today).minusMonths(1).atDay(1)

    /** A date can be entered if it is inside the kept months and not in the future. */
    fun isDateAllowed(date: LocalDate, today: LocalDate): Boolean =
        !date.isBefore(cutoffDate(today)) && !date.isAfter(today)
}
