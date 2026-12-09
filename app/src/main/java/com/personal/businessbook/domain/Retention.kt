package com.personal.businessbook.domain

import java.time.LocalDate
import java.time.YearMonth

/**
 * How many calendar months each business keeps (set per business in Settings, 1–24).
 * The count includes the current month: 2 = current + previous month.
 */
object Retention {
    const val DEFAULT_MONTHS = 2
    const val MIN_MONTHS = 1
    const val MAX_MONTHS = 24

    fun clamp(months: Int): Int = months.coerceIn(MIN_MONTHS, MAX_MONTHS)

    /** Newest first: current month, previous month, … */
    fun availableMonths(today: LocalDate, keepMonths: Int = DEFAULT_MONTHS): List<YearMonth> {
        val current = YearMonth.from(today)
        return (0 until clamp(keepMonths)).map { current.minusMonths(it.toLong()) }
    }

    /** Entries dated before this day are deleted. */
    fun cutoffDate(today: LocalDate, keepMonths: Int = DEFAULT_MONTHS): LocalDate =
        YearMonth.from(today).minusMonths((clamp(keepMonths) - 1).toLong()).atDay(1)

    /** A date can be entered if it is inside the kept months and not in the future. */
    fun isDateAllowed(date: LocalDate, today: LocalDate, keepMonths: Int = DEFAULT_MONTHS): Boolean =
        !date.isBefore(cutoffDate(today, keepMonths)) && !date.isAfter(today)
}
