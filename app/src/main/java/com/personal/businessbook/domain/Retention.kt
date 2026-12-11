package com.personal.businessbook.domain

import java.time.LocalDate
import java.time.YearMonth

/**
 * How many calendar months each business keeps (set per business in Settings).
 * The count includes the current month: 2 = current + previous month. At least 2, no upper limit.
 * [KEEP_ALL] = never delete anything automatically.
 */
object Retention {
    const val DEFAULT_MONTHS = 2
    const val MIN_MONTHS = 2

    /** Stored value meaning "Keep all data". */
    const val KEEP_ALL = 0

    /** With Keep all, dates can be entered back to this day. */
    val EARLIEST: LocalDate = LocalDate.of(2000, 1, 1)

    fun isKeepAll(months: Int): Boolean = months == KEEP_ALL

    /** Keep all stays as is; any other value is at least [MIN_MONTHS]. */
    fun clamp(months: Int): Int = if (isKeepAll(months)) KEEP_ALL else months.coerceAtLeast(MIN_MONTHS)

    /**
     * Months to choose from, newest first: current month, previous month, …
     * With Keep all: back to the month of [oldest] (the oldest stored record), and at least 2 months.
     */
    fun availableMonths(today: LocalDate, keepMonths: Int = DEFAULT_MONTHS, oldest: LocalDate? = null): List<YearMonth> {
        val current = YearMonth.from(today)
        val count = if (isKeepAll(keepMonths)) {
            val from = oldest?.let(YearMonth::from)?.takeIf { it.isBefore(current) } ?: current
            maxOf(MIN_MONTHS, (current.year - from.year) * 12 + (current.monthValue - from.monthValue) + 1)
        } else {
            clamp(keepMonths)
        }
        return (0 until count).map { current.minusMonths(it.toLong()) }
    }

    /** Entries dated before this day are deleted ([EARLIEST] with Keep all, so nothing is). */
    fun cutoffDate(today: LocalDate, keepMonths: Int = DEFAULT_MONTHS): LocalDate =
        if (isKeepAll(keepMonths)) EARLIEST
        else YearMonth.from(today).minusMonths((clamp(keepMonths) - 1).toLong()).atDay(1)

    /** A date can be entered if it is inside the kept months and not in the future. */
    fun isDateAllowed(date: LocalDate, today: LocalDate, keepMonths: Int = DEFAULT_MONTHS): Boolean =
        !date.isBefore(cutoffDate(today, keepMonths)) && !date.isAfter(today)

    /** "2 months", "Keep all data". */
    fun label(months: Int): String = if (isKeepAll(months)) "Keep all data" else "$months months"
}
